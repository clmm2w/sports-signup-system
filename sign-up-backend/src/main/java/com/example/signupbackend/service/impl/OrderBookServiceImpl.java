package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.OrderBookService;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.utils.IdCardUtils;
import com.example.signupbackend.service.impl.TaekwondoOrderBookRules.ProjectKind;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.BreakType;
import org.apache.poi.xwpf.usermodel.TableWidthType;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFFooter;
import org.apache.poi.xwpf.usermodel.XWPFHeader;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblBorders;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTrPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STBorder;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STFldCharType;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STMerge;

@Service
public class OrderBookServiceImpl implements OrderBookService {
    private static final String FORMAT_DOCX = "docx";
    private static final String FORMAT_PDF = "pdf";
    private static final DateTimeFormatter CHINESE_DATE = DateTimeFormatter.ofPattern("M月d日");

    @Autowired
    private EventService eventService;

    @Autowired
    private SignupService signupService;

    @Autowired
    private ContestMapper contestMapper;

    @Value("${app.order-book.cache-ttl-seconds:600}")
    private long cacheTtlSeconds;

    @Value("${app.order-book.cache-max-entries:4}")
    private int cacheMaxEntries;

    @Value("${app.order-book.cache-max-bytes:33554432}")
    private long cacheMaxBytes;

    private volatile BaseFont chineseBaseFont;
    private final Map<OrderBookCacheKey, CachedOrderBook> orderBookCache =
            new LinkedHashMap<>(8, 0.75f, true);
    private final ConcurrentHashMap<OrderBookCacheKey, Object> generationLocks = new ConcurrentHashMap<>();
    private long cachedOrderBookBytes;

    @Override
    public ExportFile generateOrderBook(Long eventId, String format) {
        Event event = eventService.findById(eventId);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }

        String normalizedFormat = normalizeFormat(format);
        boolean taekwondo = isTaekwondoEvent(event.getId());
        OrderBookData data = buildOrderBookData(event, taekwondo);
        if (data.teams.isEmpty()) {
            throw new IllegalArgumentException("该赛事暂无审核通过的报名信息");
        }

        OrderBookCacheKey cacheKey = new OrderBookCacheKey(
                eventId,
                normalizedFormat,
                fingerprint(data)
        );
        ExportFile cached = findCached(cacheKey);
        if (cached != null) {
            return cached;
        }

        Object generationLock = generationLocks.computeIfAbsent(cacheKey, ignored -> new Object());
        try {
            synchronized (generationLock) {
                cached = findCached(cacheKey);
                if (cached != null) {
                    return cached;
                }
                ExportFile generated = generateExportFile(event, normalizedFormat, taekwondo, data);
                cache(cacheKey, generated);
                return generated;
            }
        } finally {
            generationLocks.remove(cacheKey, generationLock);
        }
    }

    private ExportFile generateExportFile(
            Event event,
            String normalizedFormat,
            boolean taekwondo,
            OrderBookData data
    ) {
        byte[] content = FORMAT_PDF.equals(normalizedFormat)
                ? (taekwondo ? generateTaekwondoPdf(data) : generatePdf(data))
                : (taekwondo ? generateTaekwondoDocx(data) : generateDocx(data));
        String extension = FORMAT_PDF.equals(normalizedFormat) ? ".pdf" : ".docx";
        String contentType = FORMAT_PDF.equals(normalizedFormat)
                ? "application/pdf"
                : "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        return new ExportFile(content, safeFileName(event.getName()) + "_秩序册" + extension, contentType);
    }

    private synchronized ExportFile findCached(OrderBookCacheKey key) {
        CachedOrderBook cached = orderBookCache.get(key);
        if (cached == null) {
            return null;
        }
        long ttlMillis = Math.max(0, cacheTtlSeconds) * 1000;
        if (ttlMillis == 0 || System.currentTimeMillis() - cached.createdAt() > ttlMillis) {
            removeCached(key, cached);
            return null;
        }
        return cached.file();
    }

    private synchronized void cache(OrderBookCacheKey key, ExportFile file) {
        if (file == null || file.content() == null || cacheMaxEntries < 1 || cacheMaxBytes < 1
                || file.content().length > cacheMaxBytes) {
            return;
        }
        CachedOrderBook previous = orderBookCache.remove(key);
        if (previous != null) {
            cachedOrderBookBytes -= previous.file().content().length;
        }
        orderBookCache.put(key, new CachedOrderBook(file, System.currentTimeMillis()));
        cachedOrderBookBytes += file.content().length;
        while (orderBookCache.size() > cacheMaxEntries || cachedOrderBookBytes > cacheMaxBytes) {
            Map.Entry<OrderBookCacheKey, CachedOrderBook> eldest = orderBookCache.entrySet().iterator().next();
            removeCached(eldest.getKey(), eldest.getValue());
        }
    }

    private void removeCached(OrderBookCacheKey key, CachedOrderBook cached) {
        if (orderBookCache.remove(key, cached)) {
            cachedOrderBookBytes -= cached.file().content().length;
        }
    }

    private String fingerprint(OrderBookData data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateDigest(digest,
                    data.event.getId(),
                    data.event.getName(),
                    data.event.getDate(),
                    data.event.getLocation(),
                    data.event.getGameStart(),
                    data.event.getGameEnd());
            data.teams.forEach((teamKey, team) -> {
                updateDigest(digest, teamKey, team.unitName);
                team.leaders.values().forEach(value -> updateDigest(digest, value));
                team.coaches.values().forEach(value -> updateDigest(digest, value));
                team.staff.values().forEach(value -> updateDigest(digest, value));
                team.athletes.forEach((athleteKey, athlete) -> {
                    updateDigest(digest,
                            athleteKey,
                            athlete.athleteId,
                            athlete.name,
                            athlete.gender,
                            athlete.birthdate,
                            athlete.idCard,
                            athlete.phone);
                    athlete.projects.forEach(value -> updateDigest(digest, value));
                    athlete.taekwondoItems.forEach((kind, values) -> {
                        updateDigest(digest, kind);
                        values.forEach(value -> updateDigest(digest, value));
                    });
                });
            });
            data.configuredProjectKinds.forEach(kind -> updateDigest(digest, kind));
            data.groupEntries.forEach((type, entries) -> {
                updateDigest(digest, type);
                entries.forEach(entry -> {
                    updateDigest(digest,
                            entry.signupType(),
                            entry.projectKind(),
                            entry.projectCode(),
                            entry.contestName(),
                            entry.groupName(),
                            entry.level(),
                            entry.participantName(),
                            entry.participantNumber(),
                            entry.unitName(),
                            entry.registrationKey());
                    entry.members().forEach(member -> updateDigest(digest, member));
                });
            });
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256", e);
        }
    }

    private void updateDigest(MessageDigest digest, Object... values) {
        for (Object value : values) {
            digest.update(Objects.toString(value, "").getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
        }
    }

    private OrderBookData buildOrderBookData(Event event, boolean taekwondoOnly) {
        List<SignupFullInfoVO> approvedSignups = signupService.getFullInfosByEventId(event.getId()).stream()
                .filter(signup -> "approved".equals(signup.getStatus()))
                .collect(Collectors.toList());

        OrderBookData data = new OrderBookData(event);
        if (taekwondoOnly) {
            contestMapper.findByEventId(event.getId()).stream()
                    .map(contest -> TaekwondoOrderBookRules.resolveProjectKind(
                            contest.getProjectCode(), contest.getName(), ""
                    ))
                    .filter(Objects::nonNull)
                    .forEach(data.configuredProjectKinds::add);
        }
        for (SignupFullInfoVO signup : approvedSignups) {
            List<SignupFullInfoVO.AthleteInfoVO> eligibleAthletes = safeList(signup.getAthletes()).stream()
                    .filter(athlete -> !taekwondoOnly || isTaekwondoProject(
                            athlete.getProjectCode(), athlete.getContestName(), athlete.getSignupType()
                    ))
                    .collect(Collectors.toList());
            if (eligibleAthletes.isEmpty()) {
                continue;
            }

            String unitName = defaultText(signup.getUnitName(), "未知单位");
            Map<Integer, List<SignupFullInfoVO.AthleteInfoVO>> athletesByDelegation = eligibleAthletes.stream()
                    .collect(Collectors.groupingBy(
                            athlete -> signup.isDelegationEnabled() && athlete.getDelegationNo() != null
                                    ? athlete.getDelegationNo()
                                    : 1,
                            java.util.TreeMap::new,
                            Collectors.toList()
                    ));
            int firstDelegationNo = athletesByDelegation.keySet().stream().findFirst().orElse(1);

            for (Map.Entry<Integer, List<SignupFullInfoVO.AthleteInfoVO>> delegationEntry : athletesByDelegation.entrySet()) {
                int delegationNo = delegationEntry.getKey();
                String teamKey = signup.isDelegationEnabled()
                        ? signup.getId() + "|" + delegationNo
                        : unitName;
                TeamData team = data.teams.computeIfAbsent(teamKey, ignored -> new TeamData(unitName));

                if (!signup.isDelegationEnabled() || delegationNo == firstDelegationNo) {
                    addPeople(team.leaders, signup.getLeaders());
                    addPeople(team.coaches, signup.getHeadCoaches());
                    addPeople(team.staff, signup.getStaff());
                }

                for (SignupFullInfoVO.AthleteInfoVO athlete : delegationEntry.getValue()) {
                String signupType = normalizeSignupType(athlete.getSignupType());
                List<MemberLine> members = normalizeMembers(athlete);
                String projectText = buildProjectText(signupType, athlete);
                ProjectKind projectKind = TaekwondoOrderBookRules.resolveProjectKind(
                        athlete.getProjectCode(), athlete.getContestName(), signupType
                );
                if (taekwondoOnly && projectKind == null) {
                    continue;
                }
                if (projectKind != null) {
                    data.configuredProjectKinds.add(projectKind);
                }

                for (MemberLine member : members) {
                    AthleteLine athleteLine = team.athletes.computeIfAbsent(member.key(), key ->
                            new AthleteLine(member.athleteId, member.name, member.gender, member.birthdate, member.idCard, member.phone));
                    athleteLine.projects.add(projectText);
                    if (projectKind != null) {
                        athleteLine.addTaekwondoProject(
                                projectKind,
                                signupType,
                                defaultText(athlete.getGroupName(), ""),
                                defaultText(athlete.getLevel(), "")
                        );
                    }
                }

                GroupEntry entry = new GroupEntry(
                        signupType,
                        projectKind,
                        athlete.getProjectCode(),
                        defaultText(athlete.getContestName(), "未知项目"),
                        defaultText(athlete.getGroupName(), "未知组别"),
                        defaultText(athlete.getLevel(), "无级别"),
                        defaultText(athlete.getParticipantName(), defaultParticipantName(signupType, members)),
                        defaultText(athlete.getParticipantNumber(), athlete.getAthleteNumber()),
                        members,
                        unitName,
                        registrationKey(signup, athlete, members)
                );
                data.groupEntries.computeIfAbsent(signupType, key -> new ArrayList<>()).add(entry);
                }
            }
        }

        sortData(data);
        return data;
    }

    private void sortData(OrderBookData data) {
        data.teams.values().forEach(team -> team.athletes.values().forEach(athlete -> {
            List<String> sorted = athlete.projects.stream().filter(s -> !s.isBlank()).distinct().sorted().collect(Collectors.toList());
            athlete.projects.clear();
            athlete.projects.addAll(sorted);
        }));

        data.groupEntries.replaceAll((type, entries) -> {
            Map<String, GroupEntry> unique = new LinkedHashMap<>();
            for (GroupEntry entry : entries) {
                unique.putIfAbsent(entry.dedupeKey(), entry);
            }
            List<GroupEntry> sorted = new ArrayList<>(unique.values());
            sorted.sort(Comparator
                    .comparing((GroupEntry entry) -> entry.projectKind() == null
                            ? Integer.MAX_VALUE
                            : entry.projectKind().code())
                    .thenComparing(GroupEntry::groupName, TaekwondoOrderBookRules::naturalCompare)
                    .thenComparing(GroupEntry::level, TaekwondoOrderBookRules::naturalCompare)
                    .thenComparing(GroupEntry::displayName, TaekwondoOrderBookRules::naturalCompare));
            return sorted;
        });
    }

    private byte[] generateTaekwondoDocx(OrderBookData data) {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            configureTaekwondoDocxPage(document);
            addTaekwondoDocxHeaderFooter(document, data);
            List<TaekwondoRosterColumn> rosterColumns = buildTaekwondoRosterColumns(data);
            addTaekwondoDocxRepresentativeList(document, data, rosterColumns);
            addTaekwondoDocxGroupSections(document, buildTaekwondoSections(data));
            addTaekwondoDocxHeading(document, "各代表队人员统计表");
            addTaekwondoDocxTeamStats(document, data.teams.values());
            document.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("生成跆拳道Word秩序册失败", e);
        }
    }

    private void addTaekwondoDocxRepresentativeList(
            XWPFDocument document,
            OrderBookData data,
            List<TaekwondoRosterColumn> columns
    ) {
        addTaekwondoDocxHeading(document, "各代表队名单");
        int teamIndex = 1;
        for (TeamData team : data.teams.values()) {
            XWPFTable table = document.createTable(1, columns.size());
            table.setWidthType(TableWidthType.PCT);
            table.setWidth("100%");

            XWPFTableRow titleRow = table.getRow(0);
            ensureDocxCells(titleRow, columns.size());
            mergeDocxRowCells(titleRow, 0, columns.size() - 1);
            String title = "（" + teamIndex++ + "）" + team.unitName + "（" + team.totalCount() + "人）";
            setTaekwondoDocxCellText(titleRow.getCell(0), title, true, 8, false);
            titleRow.setRepeatHeader(true);
            setDocxRowCantSplit(titleRow);

            XWPFTableRow headerRow = table.createRow();
            ensureDocxCells(headerRow, columns.size());
            for (int i = 0; i < columns.size(); i++) {
                setTaekwondoDocxCellText(headerRow.getCell(i), columns.get(i).header(), true, 7, true);
            }
            headerRow.setRepeatHeader(true);
            setDocxRowCantSplit(headerRow);

            for (String[] values : buildTaekwondoRosterRows(team, columns)) {
                addTaekwondoDocxRow(table, values, false, 6);
            }
            addTaekwondoDocxSpacer(document, 2);
        }
    }

    private void addTaekwondoDocxGroupSections(
            XWPFDocument document,
            List<TaekwondoSectionData> sections
    ) {
        for (TaekwondoSectionData section : sections) {
            addTaekwondoDocxHeading(document, section.title());
            XWPFTable table = document.createTable(1, 8);
            table.setWidthType(TableWidthType.PCT);
            table.setWidth("100%");
            XWPFTableRow headerRow = table.getRow(0);
            String countHeader = section.blocks().get(0).kind().teamCount() ? "队数" : "人数";
            String[] headers = {"级别", countHeader, "姓名", "单位", "姓名", "单位", "姓名", "单位"};
            for (int i = 0; i < headers.length; i++) {
                setTaekwondoDocxCellText(headerRow.getCell(i), headers[i], true, 9, true);
            }
            headerRow.setRepeatHeader(true);
            setDocxRowCantSplit(headerRow);

            for (TaekwondoGroupBlock block : section.blocks()) {
                List<TaekwondoDisplayRow> displayRows = buildTaekwondoDisplayRows(block.entries());
                for (int rowIndex = 0; rowIndex < displayRows.size(); rowIndex++) {
                    TaekwondoDisplayRow displayRow = displayRows.get(rowIndex);
                    String[] values = new String[8];
                    values[0] = rowIndex == 0 ? block.label() : "";
                    values[1] = rowIndex == 0
                            ? block.entries().size() + (block.kind().teamCount() ? "队" : "人")
                            : "";
                    for (int i = 0; i < displayRow.entries().size(); i++) {
                        GroupEntry entry = displayRow.entries().get(i);
                        values[2 + i * 2] = entry.taekwondoParticipantDisplay();
                        values[3 + i * 2] = entry.unitName();
                    }
                    addTaekwondoDocxRow(table, values, false, 8);
                }
            }
            addTaekwondoDocxSpacer(document, 3);
        }
    }

    private void addTaekwondoDocxTeamStats(XWPFDocument document, Collection<TeamData> teams) {
        XWPFTable table = document.createTable(1, 7);
        table.setWidthType(TableWidthType.PCT);
        table.setWidth("100%");
        String[] headers = {"序", "单位", "领队", "教练", "工作人员", "队员", "总计"};
        XWPFTableRow headerRow = table.getRow(0);
        for (int i = 0; i < headers.length; i++) {
            setTaekwondoDocxCellText(headerRow.getCell(i), headers[i], true, 9, true);
        }
        headerRow.setRepeatHeader(true);
        setDocxRowCantSplit(headerRow);
        int index = 1;
        int leaderTotal = 0;
        int coachTotal = 0;
        int staffTotal = 0;
        int athleteTotal = 0;
        for (TeamData team : teams) {
            leaderTotal += team.leaders.size();
            coachTotal += team.coaches.size();
            staffTotal += team.staff.size();
            athleteTotal += team.athletes.size();
            addTaekwondoDocxRow(table, new String[]{
                    String.valueOf(index++),
                    team.unitName,
                    blankZero(team.leaders.size()),
                    blankZero(team.coaches.size()),
                    blankZero(team.staff.size()),
                    blankZero(team.athletes.size()),
                    String.valueOf(team.totalCount())
            }, false, 8);
        }
        addTaekwondoDocxRow(table, new String[]{
                "总计", "", blankZero(leaderTotal), blankZero(coachTotal), blankZero(staffTotal),
                blankZero(athleteTotal), String.valueOf(leaderTotal + coachTotal + staffTotal + athleteTotal)
        }, true, 8);
    }

    private byte[] generateTaekwondoPdf(OrderBookData data) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 36, 36, 82, 48);
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPageEvent(new TaekwondoPdfPageEvent(data, resolveChineseBaseFont()));
            document.open();
            List<TaekwondoRosterColumn> rosterColumns = buildTaekwondoRosterColumns(data);
            addTaekwondoPdfRepresentativeList(document, data, rosterColumns);
            addTaekwondoPdfGroupSections(document, writer, buildTaekwondoSections(data));
            ensureTaekwondoPdfSectionSpace(document, writer);
            addTaekwondoPdfTitle(document, "各代表队人员统计表");
            addTaekwondoPdfTeamStats(document, data.teams.values());
            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("生成跆拳道PDF秩序册失败", e);
        }
    }

    private void addTaekwondoPdfRepresentativeList(
            Document document,
            OrderBookData data,
            List<TaekwondoRosterColumn> columns
    ) throws DocumentException, IOException {
        float[] widths = taekwondoRosterPdfWidths(columns);
        addTaekwondoPdfTitle(document, "各代表队名单");
        int teamIndex = 1;
        for (TeamData team : data.teams.values()) {
            PdfPTable table = new PdfPTable(widths);
            table.setWidthPercentage(100);
            table.setSplitRows(false);
            table.setSplitLate(false);
            table.setSpacingAfter(3);

            String title = "（" + teamIndex++ + "）" + team.unitName + "（" + team.totalCount() + "人）";
            PdfPCell section = createTaekwondoPdfCell(title, 8, Font.BOLD);
            section.setColspan(columns.size());
            section.setHorizontalAlignment(Element.ALIGN_LEFT);
            section.setBackgroundColor(new java.awt.Color(242, 242, 242));
            table.addCell(section);
            for (TaekwondoRosterColumn column : columns) {
                PdfPCell cell = createTaekwondoPdfCell(column.header(), 7, Font.BOLD);
                cell.setBackgroundColor(new java.awt.Color(230, 230, 230));
                table.addCell(cell);
            }
            table.setHeaderRows(2);
            for (String[] row : buildTaekwondoRosterRows(team, columns)) {
                for (String value : row) {
                    table.addCell(createTaekwondoPdfCell(value, 6, Font.NORMAL));
                }
            }
            document.add(table);
        }
    }

    private void addTaekwondoPdfGroupSections(
            Document document,
            PdfWriter writer,
            List<TaekwondoSectionData> sections
    ) throws DocumentException, IOException {
        for (TaekwondoSectionData section : sections) {
            ensureTaekwondoPdfSectionSpace(document, writer);
            addTaekwondoPdfTitle(document, section.title());
            PdfPTable table = new PdfPTable(new float[]{1.5f, 0.55f, 0.9f, 1.55f, 0.9f, 1.55f, 0.9f, 1.55f});
            table.setWidthPercentage(100);
            table.setSplitRows(false);
            table.setSplitLate(false);
            table.setSpacingAfter(4);
            String countHeader = section.blocks().get(0).kind().teamCount() ? "队数" : "人数";
            addTaekwondoPdfHeaderRow(
                    table,
                    new String[]{"级别", countHeader, "姓名", "单位", "姓名", "单位", "姓名", "单位"}
            );
            table.setHeaderRows(1);

            for (TaekwondoGroupBlock block : section.blocks()) {
                List<TaekwondoDisplayRow> displayRows = buildTaekwondoDisplayRows(block.entries());
                for (int rowIndex = 0; rowIndex < displayRows.size(); rowIndex++) {
                    TaekwondoDisplayRow displayRow = displayRows.get(rowIndex);
                    addTaekwondoPdfCell(table, rowIndex == 0 ? block.label() : "", 8, Font.NORMAL);
                    addTaekwondoPdfCell(
                            table,
                            rowIndex == 0
                                    ? block.entries().size() + (block.kind().teamCount() ? "队" : "人")
                                    : "",
                            8,
                            Font.NORMAL
                    );
                    for (int i = 0; i < 3; i++) {
                        if (i < displayRow.entries().size()) {
                            GroupEntry entry = displayRow.entries().get(i);
                            addTaekwondoPdfCell(table, entry.taekwondoParticipantDisplay(), 8, Font.NORMAL);
                            addTaekwondoPdfCell(table, entry.unitName(), 8, Font.NORMAL);
                        } else {
                            addTaekwondoPdfCell(table, "", 8, Font.NORMAL);
                            addTaekwondoPdfCell(table, "", 8, Font.NORMAL);
                        }
                    }
                }
            }
            document.add(table);
        }
    }

    private void ensureTaekwondoPdfSectionSpace(Document document, PdfWriter writer) {
        float available = writer.getVerticalPosition(true) - document.bottom();
        if (available < 72f) {
            document.newPage();
        }
    }

    private void addTaekwondoPdfTeamStats(Document document, Collection<TeamData> teams) throws DocumentException, IOException {
        PdfPTable table = new PdfPTable(new float[]{0.65f, 3.0f, 0.8f, 0.8f, 1.0f, 1.0f, 0.8f});
        table.setWidthPercentage(100);
        table.setSpacingBefore(4);
        addTaekwondoPdfHeaderRow(table, new String[]{"序", "单位", "领队", "教练", "工作人员", "队员", "总计"});
        table.setHeaderRows(1);
        int index = 1;
        int leaderTotal = 0;
        int coachTotal = 0;
        int staffTotal = 0;
        int athleteTotal = 0;
        for (TeamData team : teams) {
            leaderTotal += team.leaders.size();
            coachTotal += team.coaches.size();
            staffTotal += team.staff.size();
            athleteTotal += team.athletes.size();
            addTaekwondoPdfRow(table, new String[]{
                    String.valueOf(index++),
                    team.unitName,
                    blankZero(team.leaders.size()),
                    blankZero(team.coaches.size()),
                    blankZero(team.staff.size()),
                    blankZero(team.athletes.size()),
                    String.valueOf(team.totalCount())
            });
        }
        addTaekwondoPdfRow(table, new String[]{"总计", "", blankZero(leaderTotal), blankZero(coachTotal), blankZero(staffTotal), blankZero(athleteTotal), String.valueOf(leaderTotal + coachTotal + staffTotal + athleteTotal)}, true);
        document.add(table);
    }

    private void addTaekwondoDocxHeaderFooter(XWPFDocument document, OrderBookData data) {
        XWPFHeader header = document.createHeader(HeaderFooterType.DEFAULT);
        XWPFTable table = header.createTable(2, 2);
        table.setWidthType(TableWidthType.PCT);
        table.setWidth("100%");
        XWPFTableRow eventRow = table.getRow(0);
        mergeDocxRowCells(eventRow, 0, 1);
        setTaekwondoDocxCellText(eventRow.getCell(0), defaultText(data.event.getName(), ""), false, 8, false);
        eventRow.getCell(0).getParagraphs().get(0).setAlignment(ParagraphAlignment.LEFT);
        XWPFTableRow metadataRow = table.getRow(1);
        setTaekwondoDocxCellText(metadataRow.getCell(0), formatEventDateRange(data.event), false, 8, false);
        setTaekwondoDocxCellText(metadataRow.getCell(1), defaultText(data.event.getLocation(), ""), false, 8, false);
        metadataRow.getCell(0).getParagraphs().get(0).setAlignment(ParagraphAlignment.LEFT);
        metadataRow.getCell(1).getParagraphs().get(0).setAlignment(ParagraphAlignment.RIGHT);

        CTTblPr tableProperties = table.getCTTbl().getTblPr();
        CTTblBorders borders = tableProperties.isSetTblBorders()
                ? tableProperties.getTblBorders()
                : tableProperties.addNewTblBorders();
        borders.addNewTop().setVal(STBorder.NIL);
        borders.addNewLeft().setVal(STBorder.NIL);
        borders.addNewRight().setVal(STBorder.NIL);
        borders.addNewInsideH().setVal(STBorder.NIL);
        borders.addNewInsideV().setVal(STBorder.NIL);
        borders.addNewBottom().setVal(STBorder.SINGLE);

        XWPFFooter footer = document.createFooter(HeaderFooterType.DEFAULT);
        XWPFParagraph paragraph = footer.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun prefix = paragraph.createRun();
        setTaekwondoDocxFont(prefix);
        prefix.setFontSize(10);
        prefix.setText("- ");
        addDocxPageNumberField(paragraph);
        XWPFRun suffix = paragraph.createRun();
        setTaekwondoDocxFont(suffix);
        suffix.setFontSize(10);
        suffix.setText(" -");
    }

    private void configureTaekwondoDocxPage(XWPFDocument document) {
        CTSectPr section = document.getDocument().getBody().isSetSectPr()
                ? document.getDocument().getBody().getSectPr()
                : document.getDocument().getBody().addNewSectPr();
        CTPageSz pageSize = section.isSetPgSz() ? section.getPgSz() : section.addNewPgSz();
        pageSize.setW(BigInteger.valueOf(11906));
        pageSize.setH(BigInteger.valueOf(16838));
        CTPageMar margins = section.isSetPgMar() ? section.getPgMar() : section.addNewPgMar();
        margins.setLeft(BigInteger.valueOf(720));
        margins.setRight(BigInteger.valueOf(720));
        margins.setTop(BigInteger.valueOf(1640));
        margins.setBottom(BigInteger.valueOf(960));
        margins.setHeader(BigInteger.valueOf(480));
        margins.setFooter(BigInteger.valueOf(420));
    }

    private void addDocxPageNumberField(XWPFParagraph paragraph) {
        XWPFRun begin = paragraph.createRun();
        begin.getCTR().addNewFldChar().setFldCharType(STFldCharType.BEGIN);
        XWPFRun instr = paragraph.createRun();
        instr.getCTR().addNewInstrText().setStringValue("PAGE");
        XWPFRun separate = paragraph.createRun();
        separate.getCTR().addNewFldChar().setFldCharType(STFldCharType.SEPARATE);
        XWPFRun current = paragraph.createRun();
        setTaekwondoDocxFont(current);
        current.setFontSize(10);
        current.setText("1");
        XWPFRun end = paragraph.createRun();
        end.getCTR().addNewFldChar().setFldCharType(STFldCharType.END);
    }

    private void addDocxRow(XWPFTable table, String[] values, boolean bold) {
        XWPFTableRow row = table.createRow();
        ensureDocxCells(row, values.length);
        for (int i = 0; i < values.length; i++) {
            setDocxCellText(row.getCell(i), values[i], bold);
        }
    }

    private void addTaekwondoDocxRow(XWPFTable table, String[] values, boolean bold, int fontSize) {
        XWPFTableRow row = table.createRow();
        ensureDocxCells(row, values.length);
        for (int i = 0; i < values.length; i++) {
            setTaekwondoDocxCellText(row.getCell(i), values[i], bold, fontSize, false);
        }
        setDocxRowCantSplit(row);
    }

    private void setTaekwondoDocxCellText(
            XWPFTableCell cell,
            String text,
            boolean bold,
            int fontSize,
            boolean shaded
    ) {
        while (!cell.getParagraphs().isEmpty()) {
            cell.removeParagraph(0);
        }
        XWPFParagraph paragraph = cell.addParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        paragraph.setSpacingBefore(0);
        paragraph.setSpacingAfter(0);
        XWPFRun run = paragraph.createRun();
        setTaekwondoDocxFont(run);
        run.setFontSize(fontSize);
        run.setBold(bold);
        String[] lines = defaultText(text, "").split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                run.addBreak();
            }
            run.setText(lines[i]);
        }
        cell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        if (shaded) {
            CTTcPr properties = cell.getCTTc().isSetTcPr()
                    ? cell.getCTTc().getTcPr()
                    : cell.getCTTc().addNewTcPr();
            properties.addNewShd().setFill("E6E6E6");
        }
    }

    private void setDocxRowCantSplit(XWPFTableRow row) {
        CTTrPr properties = row.getCtRow().isSetTrPr()
                ? row.getCtRow().getTrPr()
                : row.getCtRow().addNewTrPr();
        if (properties.sizeOfCantSplitArray() == 0) {
            properties.addNewCantSplit();
        }
    }

    private void addTaekwondoDocxSpacer(XWPFDocument document, int points) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setSpacingBefore(0);
        paragraph.setSpacingAfter(points);
    }

    private void addTaekwondoDocxHeading(XWPFDocument document, String text) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        paragraph.setSpacingBefore(0);
        paragraph.setSpacingAfter(6);
        paragraph.setKeepNext(true);
        XWPFRun run = paragraph.createRun();
        setTaekwondoDocxFont(run);
        run.setFontSize(16);
        run.setBold(true);
        run.setText(text);
    }

    private void setTaekwondoDocxFont(XWPFRun run) {
        run.setFontFamily("PingFang SC");
        run.setFontFamily("PingFang SC", XWPFRun.FontCharRange.eastAsia);
    }

    private void ensureDocxCells(XWPFTableRow row, int count) {
        while (row.getTableCells().size() < count) {
            row.addNewTableCell();
        }
    }

    private void mergeDocxRowCells(XWPFTableRow row, int from, int to) {
        for (int i = from; i <= to; i++) {
            XWPFTableCell cell = row.getCell(i);
            CTTcPr tcPr = cell.getCTTc().isSetTcPr() ? cell.getCTTc().getTcPr() : cell.getCTTc().addNewTcPr();
            tcPr.addNewHMerge().setVal(i == from ? STMerge.RESTART : STMerge.CONTINUE);
        }
    }

    private void addTaekwondoPdfHeaderRow(PdfPTable table, String[] headers) throws IOException {
        for (String header : headers) {
            addTaekwondoPdfCell(table, header, 9, Font.BOLD);
        }
    }

    private void addTaekwondoPdfRow(PdfPTable table, String[] values) throws IOException {
        addTaekwondoPdfRow(table, values, false);
    }

    private void addTaekwondoPdfRow(PdfPTable table, String[] values, boolean bold) throws IOException {
        for (String value : values) {
            addTaekwondoPdfCell(table, value, 9, bold ? Font.BOLD : Font.NORMAL);
        }
    }

    private void addTaekwondoPdfCell(PdfPTable table, String value, float size, int style) throws IOException {
        table.addCell(createTaekwondoPdfCell(value, size, style));
    }

    private PdfPCell createTaekwondoPdfCell(String value, float size, int style) throws IOException {
        Font font = pdfFont(size, style);
        PdfPCell cell = new PdfPCell(new Phrase(defaultText(value, ""), font));
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(2.4f);
        cell.setMinimumHeight(15f);
        return cell;
    }

    private void addTaekwondoPdfTitle(Document document, String title) throws DocumentException, IOException {
        Paragraph paragraph = new Paragraph(title, pdfFont(17, Font.BOLD));
        paragraph.setAlignment(Element.ALIGN_CENTER);
        paragraph.setSpacingBefore(6);
        paragraph.setSpacingAfter(8);
        document.add(paragraph);
    }

    private List<TaekwondoRosterColumn> buildTaekwondoRosterColumns(OrderBookData data) {
        Set<ProjectKind> kinds = data.configuredProjectKinds;
        List<TaekwondoRosterColumn> columns = new ArrayList<>(List.of(
                TaekwondoRosterColumn.INDEX,
                TaekwondoRosterColumn.ROLE,
                TaekwondoRosterColumn.NAME,
                TaekwondoRosterColumn.GENDER,
                TaekwondoRosterColumn.BIRTH_MONTH
        ));
        if (kinds.contains(ProjectKind.INDIVIDUAL_KYORUGI) || kinds.contains(ProjectKind.TEAM_KYORUGI)) {
            columns.add(TaekwondoRosterColumn.KYORUGI_CLASS);
            columns.add(TaekwondoRosterColumn.KYORUGI_GROUP);
        }
        if (kinds.contains(ProjectKind.POOMSAE_PK) || kinds.contains(ProjectKind.INDIVIDUAL_POOMSAE)) {
            columns.add(TaekwondoRosterColumn.POOMSAE_GROUP);
        }
        if (kinds.contains(ProjectKind.INDIVIDUAL_KYORUGI) || kinds.contains(ProjectKind.TEAM_KYORUGI)) {
            columns.add(TaekwondoRosterColumn.KYORUGI_LEVEL);
        }
        if (kinds.contains(ProjectKind.POOMSAE_PK) || kinds.contains(ProjectKind.INDIVIDUAL_POOMSAE)) {
            columns.add(TaekwondoRosterColumn.POOMSAE_LEVEL);
        }
        if (kinds.contains(ProjectKind.MIXED_POOMSAE)) {
            columns.add(TaekwondoRosterColumn.MIXED);
        }
        if (kinds.contains(ProjectKind.TEAM_POOMSAE)) {
            columns.add(TaekwondoRosterColumn.TEAM_POOMSAE);
        }
        if (kinds.contains(ProjectKind.BREAKING)) {
            columns.add(TaekwondoRosterColumn.BREAKING);
        }
        if (kinds.contains(ProjectKind.FITNESS)) {
            columns.add(TaekwondoRosterColumn.FITNESS);
        }
        if (kinds.contains(ProjectKind.DANCE)) {
            columns.add(TaekwondoRosterColumn.DANCE);
        }
        if (kinds.contains(ProjectKind.ELECTRONIC_SPEED)) {
            columns.add(TaekwondoRosterColumn.ELECTRONIC_SPEED);
        }
        return columns;
    }

    private List<String[]> buildTaekwondoRosterRows(
            TeamData team,
            List<TaekwondoRosterColumn> columns
    ) {
        List<String[]> rows = new ArrayList<>();
        int index = 1;
        index = addTaekwondoRosterPeople(rows, columns, index, "领队", team.leaders.values());
        index = addTaekwondoRosterPeople(rows, columns, index, "教练", team.coaches.values());
        index = addTaekwondoRosterPeople(rows, columns, index, "工作人员", team.staff.values());
        for (AthleteLine athlete : team.athletes.values()) {
            String[] values = new String[columns.size()];
            for (int i = 0; i < columns.size(); i++) {
                values[i] = taekwondoRosterCell(columns.get(i), index, "运动员", null, athlete);
            }
            rows.add(values);
            index++;
        }
        return rows;
    }

    private int addTaekwondoRosterPeople(
            List<String[]> rows,
            List<TaekwondoRosterColumn> columns,
            int index,
            String role,
            Collection<PersonLine> people
    ) {
        for (PersonLine person : people) {
            String[] values = new String[columns.size()];
            for (int i = 0; i < columns.size(); i++) {
                values[i] = taekwondoRosterCell(columns.get(i), index, role, person, null);
            }
            rows.add(values);
            index++;
        }
        return index;
    }

    private String taekwondoRosterCell(
            TaekwondoRosterColumn column,
            int index,
            String role,
            PersonLine person,
            AthleteLine athlete
    ) {
        return switch (column) {
            case INDEX -> String.valueOf(index);
            case ROLE -> role;
            case NAME -> person == null ? athlete.name : person.name();
            case GENDER -> person == null
                    ? defaultText(athlete.gender, "")
                    : IdCardUtils.gender(person.idCard());
            case BIRTH_MONTH -> person == null
                    ? formatBirthdate(athlete.birthdate, athlete.idCard)
                    : formatBirthdate(null, person.idCard());
            case KYORUGI_CLASS -> athlete == null ? "" : athlete.kyorugiClassifications();
            case KYORUGI_GROUP -> athlete == null ? "" : athlete.groupItems(
                    ProjectKind.INDIVIDUAL_KYORUGI, ProjectKind.TEAM_KYORUGI
            );
            case POOMSAE_GROUP -> athlete == null ? "" : athlete.groupItems(
                    ProjectKind.POOMSAE_PK, ProjectKind.INDIVIDUAL_POOMSAE
            );
            case KYORUGI_LEVEL -> athlete == null ? "" : athlete.levelItems(
                    ProjectKind.INDIVIDUAL_KYORUGI, ProjectKind.TEAM_KYORUGI
            );
            case POOMSAE_LEVEL -> athlete == null ? "" : athlete.levelItems(
                    ProjectKind.POOMSAE_PK, ProjectKind.INDIVIDUAL_POOMSAE
            );
            case MIXED -> athlete == null ? "" : athlete.combinedItems(ProjectKind.MIXED_POOMSAE);
            case TEAM_POOMSAE -> athlete == null ? "" : athlete.combinedItems(ProjectKind.TEAM_POOMSAE);
            case BREAKING -> athlete == null ? "" : athlete.combinedItems(ProjectKind.BREAKING);
            case FITNESS -> athlete == null ? "" : athlete.combinedItems(ProjectKind.FITNESS);
            case DANCE -> athlete == null ? "" : athlete.combinedItems(ProjectKind.DANCE);
            case ELECTRONIC_SPEED -> athlete == null ? "" : athlete.combinedItems(ProjectKind.ELECTRONIC_SPEED);
        };
    }

    private float[] taekwondoRosterPdfWidths(List<TaekwondoRosterColumn> columns) {
        float[] widths = new float[columns.size()];
        for (int i = 0; i < columns.size(); i++) {
            widths[i] = columns.get(i).width();
        }
        return widths;
    }

    private List<TaekwondoSectionData> buildTaekwondoSections(OrderBookData data) {
        List<GroupEntry> allEntries = data.groupEntries.values().stream()
                .flatMap(Collection::stream)
                .filter(entry -> entry.projectKind() != null)
                .collect(Collectors.toList());
        List<TaekwondoSectionData> result = new ArrayList<>();
        for (TaekwondoSectionDefinition definition : taekwondoSectionDefinitions()) {
            List<TaekwondoGroupBlock> blocks = new ArrayList<>();
            for (ProjectKind kind : definition.kinds()) {
                Map<String, List<GroupEntry>> grouped = new LinkedHashMap<>();
                for (GroupEntry entry : allEntries) {
                    if (entry.projectKind() != kind) {
                        continue;
                    }
                    String gender = firstMemberGender(entry);
                    String group = TaekwondoOrderBookRules.normalizeGroup(entry.groupName());
                    String level = TaekwondoOrderBookRules.normalizeLevel(kind, entry.level());
                    String key = kind + "|" + TaekwondoOrderBookRules.normalizeGender(gender)
                            + "|" + group + "|" + level;
                    grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry);
                }
                List<TaekwondoGroupBlock> kindBlocks = new ArrayList<>();
                for (List<GroupEntry> entries : grouped.values()) {
                    entries.sort(Comparator
                            .comparing(GroupEntry::unitName, TaekwondoOrderBookRules::naturalCompare)
                            .thenComparing(GroupEntry::taekwondoParticipantDisplay, TaekwondoOrderBookRules::naturalCompare));
                    GroupEntry first = entries.get(0);
                    String gender = firstMemberGender(first);
                    String label = TaekwondoOrderBookRules.buildGroupLabel(
                            kind, gender, first.groupName(), first.level()
                    );
                    kindBlocks.add(new TaekwondoGroupBlock(kind, label, List.copyOf(entries)));
                }
                kindBlocks.sort((left, right) -> TaekwondoOrderBookRules.groupComparator(kind).compare(
                        left.sortValue(), right.sortValue()
                ));
                blocks.addAll(kindBlocks);
            }
            if (!blocks.isEmpty()) {
                result.add(new TaekwondoSectionData(definition.title(), List.copyOf(blocks)));
            }
        }
        return result;
    }

    private List<TaekwondoSectionDefinition> taekwondoSectionDefinitions() {
        return List.of(
                new TaekwondoSectionDefinition("竞技分组表", List.of(ProjectKind.INDIVIDUAL_KYORUGI)),
                new TaekwondoSectionDefinition("团体竞技分组表", List.of(ProjectKind.TEAM_KYORUGI)),
                new TaekwondoSectionDefinition("品势PK分组表", List.of(ProjectKind.POOMSAE_PK)),
                new TaekwondoSectionDefinition("个品分组表", List.of(ProjectKind.INDIVIDUAL_POOMSAE)),
                new TaekwondoSectionDefinition(
                        "混双、团品分组表",
                        List.of(ProjectKind.MIXED_POOMSAE, ProjectKind.TEAM_POOMSAE)
                ),
                new TaekwondoSectionDefinition("击破分组表", List.of(ProjectKind.BREAKING)),
                new TaekwondoSectionDefinition("电子竞速分组表", List.of(ProjectKind.ELECTRONIC_SPEED)),
                new TaekwondoSectionDefinition("幼儿体适能分组表", List.of(ProjectKind.FITNESS)),
                new TaekwondoSectionDefinition("跆拳道舞分组表", List.of(ProjectKind.DANCE))
        );
    }

    private List<TaekwondoDisplayRow> buildTaekwondoDisplayRows(List<GroupEntry> entries) {
        List<TaekwondoDisplayRow> rows = new ArrayList<>();
        for (int i = 0; i < entries.size(); i += 3) {
            rows.add(new TaekwondoDisplayRow(List.copyOf(
                    entries.subList(i, Math.min(entries.size(), i + 3))
            )));
        }
        return rows;
    }

    private String firstMemberGender(GroupEntry entry) {
        return entry.members().stream()
                .map(MemberLine::gender)
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .orElse("");
    }

    private String formatBirthdate(LocalDate birthdate, String idCard) {
        LocalDate resolved = birthdate == null ? IdCardUtils.birthdate(idCard) : birthdate;
        return resolved == null ? "" : resolved.format(DateTimeFormatter.ofPattern("yyyy-MM"));
    }

    private String blankZero(int value) {
        return value == 0 ? "" : String.valueOf(value);
    }

    private boolean isTaekwondoEvent(Long eventId) {
        return contestMapper.findByEventId(eventId).stream()
                .anyMatch(contest -> isTaekwondoContest(contest));
    }

    private boolean isTaekwondoContest(Contest contest) {
        return contest != null && isTaekwondoProject(contest.getProjectCode(), contest.getName(), "");
    }

    private boolean isTaekwondoProject(Integer projectCode, String contestName, String signupType) {
        return TaekwondoOrderBookRules.isSupported(projectCode, contestName, signupType);
    }

    private String formatEventDateRange(Event event) {
        LocalDate start = event.getGameStart() == null ? event.getDate() : event.getGameStart().toLocalDate();
        LocalDate end = event.getGameEnd() == null ? start : event.getGameEnd().toLocalDate();
        if (start == null) {
            return "";
        }
        if (end == null || start.equals(end)) {
            return start.format(CHINESE_DATE);
        }
        if (start.getMonthValue() == end.getMonthValue()) {
            return start.format(CHINESE_DATE) + "-" + end.getDayOfMonth() + "日";
        }
        return start.format(CHINESE_DATE) + "-" + end.format(CHINESE_DATE);
    }

    private byte[] generateDocx(OrderBookData data) {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            addDocxTitle(document, data.event.getName());
            addDocxRepresentativeList(document, data.teams.values());
            addDocxGroupTables(document, data.groupEntries);
            addDocxTeamStats(document, data.teams.values());
            document.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("生成Word秩序册失败", e);
        }
    }

    private void addDocxRepresentativeList(XWPFDocument document, Collection<TeamData> teams) {
        addDocxHeading(document, "代表队名单");
        XWPFTable table = createDocxTable(document, new String[]{"序", "单位", "职务", "姓名", "参赛项目"});
        for (TeamData team : teams) {
            addDocxSectionRow(table, team.unitName + "代表队（" + team.totalCount() + "人）", 5);
            int index = 1;
            index = addDocxPeopleRows(table, index, team.unitName, "领队", team.leaders.values());
            index = addDocxPeopleRows(table, index, team.unitName, "主教练", team.coaches.values());
            index = addDocxPeopleRows(table, index, team.unitName, "工作人员", team.staff.values());
            for (AthleteLine athlete : team.athletes.values()) {
                addDocxRow(table, new String[]{
                        String.valueOf(index++),
                        team.unitName,
                        "队员",
                        athlete.name,
                        joinProjects(athlete.projects)
                });
            }
        }
    }

    private void addDocxGroupTables(XWPFDocument document, Map<String, List<GroupEntry>> entriesByType) {
        for (String type : List.of("individual", "team", "mixed")) {
            List<GroupEntry> entries = entriesByType.get(type);
            if (entries == null || entries.isEmpty()) {
                continue;
            }
            addDocxPageBreak(document);
            addDocxHeading(document, getSignupTypeLabel(type) + "竞技分组表");
            XWPFTable table = createDocxTable(document, new String[]{"竞赛项目", "组别", "级别", type.equals("individual") ? "人数" : "队数", "参赛人/队伍", "成员", "单位"});
            for (GroupedEntries group : groupEntries(entries)) {
                List<GroupEntry> groupRows = group.entries();
                for (int i = 0; i < groupRows.size(); i++) {
                    GroupEntry entry = groupRows.get(i);
                    addDocxRow(table, new String[]{
                            i == 0 ? group.contestName() : "",
                            i == 0 ? group.groupName() : "",
                            i == 0 ? group.level() : "",
                            i == 0 ? String.valueOf(groupRows.size()) : "",
                            entry.displayName(),
                            entry.memberNames(),
                            entry.unitName()
                    });
                }
            }
        }
    }

    private void addDocxTeamStats(XWPFDocument document, Collection<TeamData> teams) {
        addDocxPageBreak(document);
        addDocxHeading(document, "各代表队统计表");
        XWPFTable table = createDocxTable(document, new String[]{"序", "单位", "领队", "教练", "工作人员", "运动员", "总计"});
        int index = 1;
        int leaderTotal = 0;
        int coachTotal = 0;
        int staffTotal = 0;
        int athleteTotal = 0;
        for (TeamData team : teams) {
            leaderTotal += team.leaders.size();
            coachTotal += team.coaches.size();
            staffTotal += team.staff.size();
            athleteTotal += team.athletes.size();
            addDocxRow(table, new String[]{
                    String.valueOf(index++),
                    team.unitName,
                    String.valueOf(team.leaders.size()),
                    String.valueOf(team.coaches.size()),
                    String.valueOf(team.staff.size()),
                    String.valueOf(team.athletes.size()),
                    String.valueOf(team.totalCount())
            });
        }
        addDocxRow(table, new String[]{"总计", "", String.valueOf(leaderTotal), String.valueOf(coachTotal), String.valueOf(staffTotal), String.valueOf(athleteTotal), String.valueOf(leaderTotal + coachTotal + staffTotal + athleteTotal)});
    }

    private byte[] generatePdf(OrderBookData data) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 36, 36, 36, 36);
            PdfWriter.getInstance(document, out);
            document.open();
            addPdfTitle(document, data.event.getName());
            addPdfRepresentativeList(document, data.teams.values());
            addPdfGroupTables(document, data.groupEntries);
            addPdfTeamStats(document, data.teams.values());
            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("生成PDF秩序册失败", e);
        }
    }

    private void addPdfRepresentativeList(Document document, Collection<TeamData> teams) throws DocumentException, IOException {
        addPdfHeading(document, "代表队名单");
        PdfPTable table = createPdfTable(new float[]{0.8f, 2.4f, 1.3f, 2.4f, 4.6f}, new String[]{"序", "单位", "职务", "姓名", "参赛项目"});
        for (TeamData team : teams) {
            addPdfSectionRow(table, team.unitName + "代表队（" + team.totalCount() + "人）", 5);
            int index = 1;
            index = addPdfPeopleRows(table, index, team.unitName, "领队", team.leaders.values());
            index = addPdfPeopleRows(table, index, team.unitName, "主教练", team.coaches.values());
            index = addPdfPeopleRows(table, index, team.unitName, "工作人员", team.staff.values());
            for (AthleteLine athlete : team.athletes.values()) {
                addPdfRow(table, new String[]{String.valueOf(index++), team.unitName, "队员", athlete.name, joinProjects(athlete.projects)});
            }
        }
        document.add(table);
    }

    private void addPdfGroupTables(Document document, Map<String, List<GroupEntry>> entriesByType) throws DocumentException, IOException {
        for (String type : List.of("individual", "team", "mixed")) {
            List<GroupEntry> entries = entriesByType.get(type);
            if (entries == null || entries.isEmpty()) {
                continue;
            }
            document.newPage();
            addPdfHeading(document, getSignupTypeLabel(type) + "竞技分组表");
            PdfPTable table = createPdfTable(new float[]{1.8f, 1.5f, 1.4f, 0.8f, 2.3f, 3.0f, 2.0f}, new String[]{"竞赛项目", "组别", "级别", type.equals("individual") ? "人数" : "队数", "参赛人/队伍", "成员", "单位"});
            for (GroupedEntries group : groupEntries(entries)) {
                List<GroupEntry> groupRows = group.entries();
                for (int i = 0; i < groupRows.size(); i++) {
                    GroupEntry entry = groupRows.get(i);
                    addPdfRow(table, new String[]{
                            i == 0 ? group.contestName() : "",
                            i == 0 ? group.groupName() : "",
                            i == 0 ? group.level() : "",
                            i == 0 ? String.valueOf(groupRows.size()) : "",
                            entry.displayName(),
                            entry.memberNames(),
                            entry.unitName()
                    });
                }
            }
            document.add(table);
        }
    }

    private void addPdfTeamStats(Document document, Collection<TeamData> teams) throws DocumentException, IOException {
        document.newPage();
        addPdfHeading(document, "各代表队统计表");
        PdfPTable table = createPdfTable(new float[]{0.8f, 3.0f, 1.0f, 1.0f, 1.2f, 1.2f, 1.0f}, new String[]{"序", "单位", "领队", "教练", "工作人员", "运动员", "总计"});
        int index = 1;
        int leaderTotal = 0;
        int coachTotal = 0;
        int staffTotal = 0;
        int athleteTotal = 0;
        for (TeamData team : teams) {
            leaderTotal += team.leaders.size();
            coachTotal += team.coaches.size();
            staffTotal += team.staff.size();
            athleteTotal += team.athletes.size();
            addPdfRow(table, new String[]{
                    String.valueOf(index++),
                    team.unitName,
                    String.valueOf(team.leaders.size()),
                    String.valueOf(team.coaches.size()),
                    String.valueOf(team.staff.size()),
                    String.valueOf(team.athletes.size()),
                    String.valueOf(team.totalCount())
            });
        }
        addPdfRow(table, new String[]{"总计", "", String.valueOf(leaderTotal), String.valueOf(coachTotal), String.valueOf(staffTotal), String.valueOf(athleteTotal), String.valueOf(leaderTotal + coachTotal + staffTotal + athleteTotal)});
        document.add(table);
    }

    private XWPFTable createDocxTable(XWPFDocument document, String[] headers) {
        XWPFTable table = document.createTable(1, headers.length);
        table.setWidthType(TableWidthType.PCT);
        table.setWidth("100%");
        XWPFTableRow headerRow = table.getRow(0);
        for (int i = 0; i < headers.length; i++) {
            setDocxCellText(headerRow.getCell(i), headers[i], true);
        }
        return table;
    }

    private void addDocxRow(XWPFTable table, String[] values) {
        XWPFTableRow row = table.createRow();
        for (int i = 0; i < values.length; i++) {
            setDocxCellText(row.getCell(i), values[i], false);
        }
    }

    private void addDocxSectionRow(XWPFTable table, String text, int columnCount) {
        XWPFTableRow row = table.createRow();
        setDocxCellText(row.getCell(0), text, true);
        for (int i = 1; i < columnCount; i++) {
            setDocxCellText(row.getCell(i), "", false);
        }
    }

    private int addDocxPeopleRows(XWPFTable table, int index, String unitName, String role, Collection<PersonLine> people) {
        if (people.isEmpty()) {
            return index;
        }
        addDocxRow(table, new String[]{
                String.valueOf(index++),
                unitName,
                role,
                people.stream().map(PersonLine::name).filter(s -> !s.isBlank()).collect(Collectors.joining("、")),
                ""
        });
        return index;
    }

    private void setDocxCellText(XWPFTableCell cell, String text, boolean bold) {
        cell.removeParagraph(0);
        XWPFParagraph paragraph = cell.addParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun run = paragraph.createRun();
        run.setFontFamily("宋体");
        run.setFontSize(10);
        run.setBold(bold);
        String[] lines = defaultText(text, "").split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                run.addBreak();
            }
            run.setText(lines[i]);
        }
    }

    private void addDocxTitle(XWPFDocument document, String text) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun run = paragraph.createRun();
        run.setFontFamily("宋体");
        run.setFontSize(18);
        run.setBold(true);
        run.setText(text);
    }

    private void addDocxHeading(XWPFDocument document, String text) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun run = paragraph.createRun();
        run.setFontFamily("宋体");
        run.setFontSize(16);
        run.setBold(true);
        run.setText(text);
    }

    private void addDocxSmallText(XWPFDocument document, String text) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun run = paragraph.createRun();
        run.setFontFamily("宋体");
        run.setFontSize(10);
        run.setText(text);
    }

    private void addDocxPageBreak(XWPFDocument document) {
        XWPFParagraph paragraph = document.createParagraph();
        XWPFRun run = paragraph.createRun();
        run.addBreak(BreakType.PAGE);
    }

    private PdfPTable createPdfTable(float[] widths, String[] headers) throws DocumentException, IOException {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setSpacingAfter(14);
        for (String header : headers) {
            PdfPCell cell = createPdfCell(header, true);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            table.addCell(cell);
        }
        return table;
    }

    private void addPdfRow(PdfPTable table, String[] values) throws IOException {
        for (String value : values) {
            table.addCell(createPdfCell(value, false));
        }
    }

    private void addPdfSectionRow(PdfPTable table, String text, int colspan) throws IOException {
        PdfPCell cell = createPdfCell(text, true);
        cell.setColspan(colspan);
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        table.addCell(cell);
    }

    private int addPdfPeopleRows(PdfPTable table, int index, String unitName, String role, Collection<PersonLine> people) throws IOException {
        if (people.isEmpty()) {
            return index;
        }
        addPdfRow(table, new String[]{
                String.valueOf(index++),
                unitName,
                role,
                people.stream().map(PersonLine::name).filter(s -> !s.isBlank()).collect(Collectors.joining("、")),
                ""
        });
        return index;
    }

    private PdfPCell createPdfCell(String text, boolean bold) throws IOException {
        Font font = pdfFont(9, bold ? Font.BOLD : Font.NORMAL);
        PdfPCell cell = new PdfPCell(new Phrase(defaultText(text, ""), font));
        cell.setPadding(5);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    private void addPdfTitle(Document document, String text) throws DocumentException, IOException {
        Paragraph paragraph = new Paragraph(text, pdfFont(18, Font.BOLD));
        paragraph.setAlignment(Element.ALIGN_CENTER);
        paragraph.setSpacingAfter(8);
        document.add(paragraph);
    }

    private void addPdfHeading(Document document, String text) throws DocumentException, IOException {
        Paragraph paragraph = new Paragraph(text, pdfFont(15, Font.BOLD));
        paragraph.setAlignment(Element.ALIGN_CENTER);
        paragraph.setSpacingBefore(12);
        paragraph.setSpacingAfter(8);
        document.add(paragraph);
    }

    private void addPdfSmallText(Document document, String text) throws DocumentException, IOException {
        Paragraph paragraph = new Paragraph(text, pdfFont(9, Font.NORMAL));
        paragraph.setAlignment(Element.ALIGN_CENTER);
        paragraph.setSpacingAfter(10);
        document.add(paragraph);
    }

    private Font pdfFont(float size, int style) throws IOException {
        return new Font(resolveChineseBaseFont(), size, style);
    }

    private BaseFont resolveChineseBaseFont() throws IOException {
        if (chineseBaseFont != null) {
            return chineseBaseFont;
        }
        synchronized (this) {
            if (chineseBaseFont != null) {
                return chineseBaseFont;
            }
            chineseBaseFont = createChineseBaseFont();
            return chineseBaseFont;
        }
    }

    private BaseFont createChineseBaseFont() throws IOException {
        String[] candidates = {
                "/System/Library/Fonts/Supplemental/Arial Unicode.ttf",
                "/System/Library/Fonts/Hiragino Sans GB.ttc,0",
                "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc,0",
                "/usr/share/fonts/opentype/noto/NotoSerifCJK-Regular.ttc,0",
                "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.otf",
                "/usr/share/fonts/truetype/wqy/wqy-microhei.ttc,0",
                "/usr/share/fonts/truetype/arphic/uming.ttc,0"
        };
        for (String candidate : candidates) {
            String path = candidate.contains(",") ? candidate.substring(0, candidate.indexOf(',')) : candidate;
            if (new File(path).exists()) {
                try {
                    return BaseFont.createFont(candidate, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
                } catch (DocumentException ignored) {
                    // Try next candidate.
                }
            }
        }
        try {
            return BaseFont.createFont("STSong-Light", "UniGB-UCS2-H", BaseFont.NOT_EMBEDDED);
        } catch (DocumentException e) {
            throw new IOException("未找到可用中文字体", e);
        }
    }

    private String joinProjects(Collection<String> projects) {
        return projects.stream()
                .filter(project -> project != null && !project.isBlank())
                .collect(Collectors.joining("\n"));
    }

    private List<GroupedEntries> groupEntries(List<GroupEntry> entries) {
        Map<String, List<GroupEntry>> grouped = new LinkedHashMap<>();
        for (GroupEntry entry : entries) {
            String key = entry.contestName() + "|" + entry.groupName() + "|" + entry.level();
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry);
        }
        List<GroupedEntries> result = new ArrayList<>();
        for (List<GroupEntry> groupRows : grouped.values()) {
            GroupEntry first = groupRows.get(0);
            result.add(new GroupedEntries(first.contestName(), first.groupName(), first.level(), groupRows));
        }
        return result;
    }

    private void addPeople(Map<String, PersonLine> target, List<SignupFullInfoVO.CoachInfoVO> people) {
        for (SignupFullInfoVO.CoachInfoVO person : safeList(people)) {
            String name = defaultText(person.getName(), "");
            if (name.isBlank()) {
                continue;
            }
            String key = (person.getId() == null ? name : String.valueOf(person.getId())) + "|" + name;
            target.putIfAbsent(key, new PersonLine(person.getId(), name, person.getPhone(), person.getIdCard(), person.getRole()));
        }
    }

    private List<MemberLine> normalizeMembers(SignupFullInfoVO.AthleteInfoVO athlete) {
        List<MemberLine> members = new ArrayList<>();
        for (ParticipantMemberInfo member : safeList(athlete.getMembers())) {
            members.add(new MemberLine(member.getAthleteId(), defaultText(member.getName(), "未知"), member.getGender(), member.getBirthdate(), member.getIdCard(), member.getPhone()));
        }
        if (members.isEmpty()) {
            members.add(new MemberLine(athlete.getId(), defaultText(athlete.getName(), athlete.getParticipantName()), athlete.getGender(), athlete.getBirthdate(), athlete.getIdCard(), athlete.getPhone()));
        }
        return members.stream().filter(member -> !member.name().isBlank()).collect(Collectors.toList());
    }

    private String registrationKey(
            SignupFullInfoVO signup,
            SignupFullInfoVO.AthleteInfoVO athlete,
            List<MemberLine> members
    ) {
        String participantKey = athlete.getParticipantId() == null
                ? defaultText(athlete.getParticipantNumber(), athlete.getAthleteNumber())
                : "participant:" + athlete.getParticipantId();
        String memberKey = members.stream()
                .map(MemberLine::key)
                .sorted()
                .collect(Collectors.joining(","));
        return signup.getId() + "|" + defaultText(participantKey, memberKey)
                + "|" + Objects.toString(athlete.getProjectCode(), "")
                + "|" + defaultText(athlete.getGroupName(), "")
                + "|" + defaultText(athlete.getLevel(), "");
    }

    private String buildProjectText(String signupType, SignupFullInfoVO.AthleteInfoVO athlete) {
        return List.of(
                        getSignupTypeLabel(signupType),
                        defaultText(athlete.getContestName(), ""),
                        defaultText(athlete.getGroupName(), ""),
                        defaultText(athlete.getLevel(), "")
                ).stream()
                .filter(text -> text != null && !text.isBlank())
                .collect(Collectors.joining(" "));
    }

    private String defaultParticipantName(String signupType, List<MemberLine> members) {
        String prefix = "team".equals(signupType) ? "团队" : ("mixed".equals(signupType) ? "混双" : "个人");
        String names = members.stream().map(MemberLine::name).filter(s -> !s.isBlank()).collect(Collectors.joining("、"));
        return names.isBlank() ? prefix : prefix + "-" + names;
    }

    private String normalizeFormat(String format) {
        String text = defaultText(format, FORMAT_DOCX).toLowerCase(Locale.ROOT).trim();
        if (FORMAT_PDF.equals(text)) {
            return FORMAT_PDF;
        }
        if (FORMAT_DOCX.equals(text) || "word".equals(text)) {
            return FORMAT_DOCX;
        }
        throw new IllegalArgumentException("不支持的导出格式");
    }

    private String normalizeSignupType(String signupType) {
        if ("team".equals(signupType) || "mixed".equals(signupType)) {
            return signupType;
        }
        return "individual";
    }

    private String getSignupTypeLabel(String signupType) {
        if ("team".equals(signupType)) {
            return "团队";
        }
        if ("mixed".equals(signupType)) {
            return "混双";
        }
        return "个人";
    }

    private String safeFileName(String name) {
        String text = defaultText(name, "赛事").replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return text.isBlank() ? "赛事" : text;
    }

    private String defaultText(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback == null ? "" : fallback;
        }
        return value.trim();
    }

    private <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private class TaekwondoPdfPageEvent extends PdfPageEventHelper {
        private final String eventName;
        private final String dateRange;
        private final String location;
        private final BaseFont baseFont;

        private TaekwondoPdfPageEvent(OrderBookData data, BaseFont baseFont) {
            this.eventName = defaultText(data.event.getName(), "");
            this.dateRange = formatEventDateRange(data.event);
            this.location = defaultText(data.event.getLocation(), "");
            this.baseFont = baseFont;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte canvas = writer.getDirectContent();
            Rectangle page = document.getPageSize();
            Font footerFont = new Font(baseFont, 10, Font.NORMAL);
            float contentRight = page.getRight() - document.rightMargin();
            float contentWidth = contentRight - document.left();
            float eventNameY = page.getTop() - 38;
            float metadataY = page.getTop() - 52;
            float lineY = page.getTop() - 62;
            float metadataColumnWidth = (contentWidth - 12) / 2;

            Font eventNameFont = fitHeaderFont(eventName, 9, 6, contentWidth);
            Font dateFont = fitHeaderFont(dateRange, 9, 7, metadataColumnWidth);
            Font locationFont = fitHeaderFont(location, 9, 7, metadataColumnWidth);
            ColumnText.showTextAligned(canvas, Element.ALIGN_LEFT, new Phrase(eventName, eventNameFont),
                    document.left(), eventNameY, 0);
            ColumnText.showTextAligned(canvas, Element.ALIGN_LEFT, new Phrase(dateRange, dateFont),
                    document.left(), metadataY, 0);
            ColumnText.showTextAligned(canvas, Element.ALIGN_RIGHT, new Phrase(location, locationFont),
                    contentRight, metadataY, 0);

            canvas.setLineWidth(0.6f);
            canvas.moveTo(document.left(), lineY);
            canvas.lineTo(contentRight, lineY);
            canvas.stroke();

            ColumnText.showTextAligned(canvas, Element.ALIGN_CENTER, new Phrase("- " + writer.getPageNumber() + " -", footerFont), page.getWidth() / 2, 28, 0);
        }

        private Font fitHeaderFont(String text, float preferredSize, float minimumSize, float maxWidth) {
            float fontSize = preferredSize;
            while (fontSize > minimumSize && baseFont.getWidthPoint(text, fontSize) > maxWidth) {
                fontSize -= 0.25f;
            }
            return new Font(baseFont, Math.max(fontSize, minimumSize), Font.NORMAL);
        }
    }

    private static class OrderBookData {
        private final Event event;
        private final Map<String, TeamData> teams = new LinkedHashMap<>();
        private final Map<String, List<GroupEntry>> groupEntries = new LinkedHashMap<>();
        private final Set<ProjectKind> configuredProjectKinds = new LinkedHashSet<>();

        private OrderBookData(Event event) {
            this.event = event;
        }
    }

    private static class TeamData {
        private final String unitName;
        private final Map<String, PersonLine> leaders = new LinkedHashMap<>();
        private final Map<String, PersonLine> coaches = new LinkedHashMap<>();
        private final Map<String, PersonLine> staff = new LinkedHashMap<>();
        private final Map<String, AthleteLine> athletes = new LinkedHashMap<>();

        private TeamData(String unitName) {
            this.unitName = unitName;
        }

        private int totalCount() {
            return leaders.size() + coaches.size() + staff.size() + athletes.size();
        }
    }

    private record PersonLine(Long id, String name, String phone, String idCard, String role) {
    }

    private static class AthleteLine {
        private final Long athleteId;
        private final String name;
        private final String gender;
        private final LocalDate birthdate;
        private final String idCard;
        private final String phone;
        private final Set<String> projects = new LinkedHashSet<>();
        private final Map<ProjectKind, Set<TaekwondoRosterItem>> taekwondoItems = new LinkedHashMap<>();

        private AthleteLine(Long athleteId, String name, String gender, LocalDate birthdate, String idCard, String phone) {
            this.athleteId = athleteId;
            this.name = name;
            this.gender = gender;
            this.birthdate = birthdate;
            this.idCard = idCard;
            this.phone = phone;
        }

        private void addTaekwondoProject(
                ProjectKind kind,
                String signupType,
                String groupName,
                String level
        ) {
            taekwondoItems.computeIfAbsent(kind, ignored -> new LinkedHashSet<>())
                    .add(new TaekwondoRosterItem(kind, signupType, groupName, level));
        }

        private String kyorugiClassifications() {
            List<String> values = new ArrayList<>();
            if (taekwondoItems.containsKey(ProjectKind.INDIVIDUAL_KYORUGI)) {
                values.add("个人竞技");
            }
            if (taekwondoItems.containsKey(ProjectKind.TEAM_KYORUGI)) {
                values.add("团体竞技");
            }
            return joinRosterValues(values);
        }

        private String groupItems(ProjectKind... kinds) {
            List<String> values = new ArrayList<>();
            for (ProjectKind kind : kinds) {
                for (TaekwondoRosterItem item : taekwondoItems.getOrDefault(kind, Set.of())) {
                    values.add(TaekwondoOrderBookRules.normalizeGroup(item.groupName()));
                }
            }
            return joinRosterValues(values);
        }

        private String levelItems(ProjectKind... kinds) {
            List<String> values = new ArrayList<>();
            for (ProjectKind kind : kinds) {
                for (TaekwondoRosterItem item : taekwondoItems.getOrDefault(kind, Set.of())) {
                    values.add(TaekwondoOrderBookRules.normalizeLevel(kind, item.level()));
                }
            }
            return joinRosterValues(values);
        }

        private String combinedItems(ProjectKind kind) {
            List<String> values = new ArrayList<>();
            for (TaekwondoRosterItem item : taekwondoItems.getOrDefault(kind, Set.of())) {
                values.add(
                        TaekwondoOrderBookRules.normalizeGroup(item.groupName())
                                + TaekwondoOrderBookRules.normalizeLevel(kind, item.level())
                );
            }
            return joinRosterValues(values);
        }

        private String joinRosterValues(Collection<String> values) {
            return values.stream()
                    .filter(value -> value != null && !value.isBlank())
                    .distinct()
                    .sorted(TaekwondoOrderBookRules::naturalCompare)
                    .collect(Collectors.joining("、"));
        }
    }

    private record TaekwondoRosterItem(
            ProjectKind kind,
            String signupType,
            String groupName,
            String level
    ) {
    }

    private record MemberLine(Long athleteId, String name, String gender, LocalDate birthdate, String idCard, String phone) {
        private String key() {
            return (athleteId == null ? name : String.valueOf(athleteId)) + "|" + Objects.toString(name, "");
        }
    }

    private record GroupEntry(String signupType, ProjectKind projectKind, Integer projectCode,
                              String contestName, String groupName, String level,
                              String participantName, String participantNumber, List<MemberLine> members,
                              String unitName, String registrationKey) {
        private String displayName() {
            if (participantNumber == null || participantNumber.isBlank()) {
                return participantName;
            }
            return participantName + "（" + participantNumber + "）";
        }

        private String memberNames() {
            return members.stream().map(MemberLine::name).filter(s -> !s.isBlank()).collect(Collectors.joining("、"));
        }

        private String participantDisplay() {
            String membersText = memberNames();
            return membersText.isBlank() ? displayName() : membersText;
        }

        private String taekwondoParticipantDisplay() {
            String membersText = memberNames();
            if (projectKind == null || !projectKind.teamCount()) {
                return membersText.isBlank() ? displayName() : membersText;
            }
            String label = "mixed".equals(signupType) ? "组合" : "队伍";
            String display = displayName();
            if (display == null || display.isBlank()
                    || display.startsWith("团队-")
                    || display.startsWith("混双-")
                    || display.equals(membersText)) {
                return membersText;
            }
            return membersText.isBlank()
                    ? label + "：" + display
                    : label + "：" + display + "\n成员：" + membersText;
        }

        private String dedupeKey() {
            return Objects.toString(projectKind, "") + "|" + unitName + "|" + groupName + "|" + level
                    + "|" + registrationKey;
        }
    }

    private record GroupedEntries(String contestName, String groupName, String level, List<GroupEntry> entries) {
    }

    private enum TaekwondoRosterColumn {
        INDEX("序", 0.45f),
        ROLE("职务", 0.75f),
        NAME("姓名", 0.95f),
        GENDER("性别", 0.55f),
        BIRTH_MONTH("出生年月", 0.9f),
        KYORUGI_CLASS("竞技分类", 0.9f),
        KYORUGI_GROUP("竞技组别", 0.85f),
        POOMSAE_GROUP("品势组别", 0.85f),
        KYORUGI_LEVEL("竞技级别", 0.9f),
        POOMSAE_LEVEL("品势级别", 0.9f),
        MIXED("混双", 0.8f),
        TEAM_POOMSAE("团品", 0.8f),
        BREAKING("击破", 0.8f),
        FITNESS("体适能", 0.8f),
        DANCE("跆舞", 0.8f),
        ELECTRONIC_SPEED("电子竞速", 0.9f);

        private final String header;
        private final float width;

        TaekwondoRosterColumn(String header, float width) {
            this.header = header;
            this.width = width;
        }

        private String header() {
            return header;
        }

        private float width() {
            return width;
        }
    }

    private record TaekwondoSectionDefinition(String title, List<ProjectKind> kinds) {
    }

    private record TaekwondoSectionData(
            String title,
            List<TaekwondoGroupBlock> blocks
    ) {
    }

    private record TaekwondoDisplayRow(List<GroupEntry> entries) {
    }

    private record TaekwondoGroupBlock(ProjectKind kind, String label, List<GroupEntry> entries) {
        private TaekwondoOrderBookRules.GroupSortValue sortValue() {
            GroupEntry first = entries.get(0);
            String gender = first.members().stream()
                    .map(MemberLine::gender)
                    .filter(value -> value != null && !value.isBlank())
                    .findFirst()
                    .orElse("");
            return new TaekwondoOrderBookRules.GroupSortValue(
                    gender,
                    first.groupName(),
                    first.level(),
                    label
            );
        }
    }

    private record OrderBookCacheKey(Long eventId, String format, String fingerprint) {
    }

    private record CachedOrderBook(ExportFile file, long createdAt) {
    }
}
