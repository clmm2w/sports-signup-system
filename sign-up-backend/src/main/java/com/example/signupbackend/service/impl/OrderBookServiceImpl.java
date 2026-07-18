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
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STFldCharType;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STMerge;

@Service
public class OrderBookServiceImpl implements OrderBookService {
    private static final String FORMAT_DOCX = "docx";
    private static final String FORMAT_PDF = "pdf";
    private static final Set<Integer> TAEKWONDO_PROJECT_CODES = Set.of(0, 1, 8, 9, 10, 11, 12, 13, 14);
    private static final Set<Integer> TAEKWONDO_POOMSAE_CODES = Set.of(0, 8, 10, 11);
    private static final Set<Integer> TAEKWONDO_KYORUGI_CODES = Set.of(1, 9);
    private static final DateTimeFormatter CHINESE_DATE = DateTimeFormatter.ofPattern("M月d日");

    @Autowired
    private EventService eventService;

    @Autowired
    private SignupService signupService;

    @Autowired
    private ContestMapper contestMapper;

    private volatile BaseFont chineseBaseFont;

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

        byte[] content = FORMAT_PDF.equals(normalizedFormat)
                ? (taekwondo ? generateTaekwondoPdf(data) : generatePdf(data))
                : (taekwondo ? generateTaekwondoDocx(data) : generateDocx(data));
        String extension = FORMAT_PDF.equals(normalizedFormat) ? ".pdf" : ".docx";
        String contentType = FORMAT_PDF.equals(normalizedFormat)
                ? "application/pdf"
                : "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        return new ExportFile(content, safeFileName(event.getName()) + "_秩序册" + extension, contentType);
    }

    private OrderBookData buildOrderBookData(Event event, boolean taekwondoOnly) {
        List<SignupFullInfoVO> approvedSignups = signupService.getFullInfosByEventId(event.getId()).stream()
                .filter(signup -> "approved".equals(signup.getStatus()))
                .collect(Collectors.toList());

        OrderBookData data = new OrderBookData(event);
        for (SignupFullInfoVO signup : approvedSignups) {
            List<SignupFullInfoVO.AthleteInfoVO> eligibleAthletes = safeList(signup.getAthletes()).stream()
                    .filter(athlete -> !taekwondoOnly || isTaekwondoProject(athlete.getProjectCode(), athlete.getContestName()))
                    .collect(Collectors.toList());
            if (eligibleAthletes.isEmpty()) {
                continue;
            }

            String unitName = defaultText(signup.getUnitName(), "未知单位");
            TeamData team = data.teams.computeIfAbsent(unitName, name -> new TeamData(name));

            addPeople(team.leaders, signup.getLeaders());
            addPeople(team.coaches, signup.getHeadCoaches());
            addPeople(team.staff, signup.getStaff());

            for (SignupFullInfoVO.AthleteInfoVO athlete : eligibleAthletes) {
                String signupType = normalizeSignupType(athlete.getSignupType());
                List<MemberLine> members = normalizeMembers(athlete);
                String projectText = buildProjectText(signupType, athlete);

                for (MemberLine member : members) {
                    AthleteLine athleteLine = team.athletes.computeIfAbsent(member.key(), key ->
                            new AthleteLine(member.athleteId, member.name, member.gender, member.birthdate, member.idCard, member.phone));
                    athleteLine.projects.add(projectText);
                    athleteLine.setTaekwondoGroupName(defaultText(athlete.getGroupName(), ""));
                    if (isTaekwondoPoomsae(athlete.getProjectCode(), athlete.getContestName())) {
                        athleteLine.poomsaeItems.add(normalizeTaekwondoLevel(athlete.getLevel()));
                    } else if (isTaekwondoKyorugi(athlete.getProjectCode(), athlete.getContestName())) {
                        athleteLine.kyorugiItems.add(normalizeTaekwondoLevel(athlete.getLevel()));
                    }
                }

                GroupEntry entry = new GroupEntry(
                        signupType,
                        athlete.getProjectCode(),
                        defaultText(athlete.getContestName(), "未知项目"),
                        defaultText(athlete.getGroupName(), "未知组别"),
                        defaultText(athlete.getLevel(), "无级别"),
                        defaultText(athlete.getParticipantName(), defaultParticipantName(signupType, members)),
                        defaultText(athlete.getParticipantNumber(), athlete.getAthleteNumber()),
                        members,
                        unitName
                );
                data.groupEntries.computeIfAbsent(signupType, key -> new ArrayList<>()).add(entry);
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

        data.groupEntries.values().forEach(entries -> entries.sort(Comparator
                .comparing(GroupEntry::contestName)
                .thenComparing(GroupEntry::groupName)
                .thenComparing(GroupEntry::level)
                .thenComparing(GroupEntry::displayName)));
    }

    private byte[] generateTaekwondoDocx(OrderBookData data) {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            addTaekwondoDocxHeaderFooter(document, data);
            addDocxHeading(document, "各代表队名单");
            addTaekwondoDocxRepresentativeList(document, data.teams.values());
            addDocxPageBreak(document);
            addDocxHeading(document, "各项目分组表");
            addTaekwondoDocxGroupTables(document, data);
            addDocxPageBreak(document);
            addDocxHeading(document, "各代表队人数统计表");
            addTaekwondoDocxTeamStats(document, data.teams.values());
            document.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("生成跆拳道Word秩序册失败", e);
        }
    }

    private void addTaekwondoDocxRepresentativeList(XWPFDocument document, Collection<TeamData> teams) {
        XWPFTable table = document.createTable(1, 8);
        table.removeRow(0);
        table.setWidthType(TableWidthType.PCT);
        table.setWidth("100%");
        int teamIndex = 1;
        for (TeamData team : teams) {
            XWPFTableRow section = table.createRow();
            ensureDocxCells(section, 8);
            mergeDocxRowCells(section, 0, 7);
            setDocxCellText(section.getCell(0), "（" + teamIndex++ + "）" + team.unitName + "（" + team.totalCount() + "人）", true);
            addDocxRow(table, new String[]{"序", "姓名", "性别", "职务", "出生年月", "组别", "竞技", "品势"}, true);

            int index = 1;
            index = addTaekwondoDocxPeopleRows(table, index, "领队", team.leaders.values());
            index = addTaekwondoDocxPeopleRows(table, index, "教练", team.coaches.values());
            index = addTaekwondoDocxPeopleRows(table, index, "工作人员", team.staff.values());
            for (AthleteLine athlete : team.athletes.values()) {
                addDocxRow(table, new String[]{
                        String.valueOf(index++),
                        athlete.name,
                        defaultText(athlete.gender, ""),
                        "运动员",
                        formatBirthdate(athlete.birthdate, athlete.idCard),
                        defaultText(athlete.taekwondoGroupName, ""),
                        joinInline(athlete.kyorugiItems),
                        joinInline(athlete.poomsaeItems)
                }, false);
            }
        }
    }

    private int addTaekwondoDocxPeopleRows(XWPFTable table, int index, String role, Collection<PersonLine> people) {
        for (PersonLine person : people) {
            addDocxRow(table, new String[]{String.valueOf(index++), person.name(), "", role, "", "", "", ""}, false);
        }
        return index;
    }

    private void addTaekwondoDocxGroupTables(XWPFDocument document, OrderBookData data) {
        XWPFTable table = document.createTable(1, 6);
        table.removeRow(0);
        table.setWidthType(TableWidthType.PCT);
        table.setWidth("100%");
        addDocxRow(table, new String[]{"项目", "人数", "代表队", "姓名", "代表队", "姓名"}, true);
        for (TaekwondoGroupBlock block : buildTaekwondoGroupBlocks(data)) {
            List<GroupEntry> entries = block.entries();
            for (int i = 0; i < entries.size(); i += 2) {
                GroupEntry left = entries.get(i);
                GroupEntry right = i + 1 < entries.size() ? entries.get(i + 1) : null;
                addDocxRow(table, new String[]{
                        i == 0 ? block.label() : "",
                        i == 0 ? String.valueOf(entries.size()) : "",
                        left.unitName(),
                        left.participantDisplay(),
                        right == null ? "" : right.unitName(),
                        right == null ? "" : right.participantDisplay()
                }, false);
            }
        }
    }

    private void addTaekwondoDocxTeamStats(XWPFDocument document, Collection<TeamData> teams) {
        XWPFTable table = createDocxTable(document, new String[]{"序", "代表队", "领队", "教练", "工作人员", "运动员", "总计"});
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
                    blankZero(team.leaders.size()),
                    blankZero(team.coaches.size()),
                    blankZero(team.staff.size()),
                    blankZero(team.athletes.size()),
                    String.valueOf(team.totalCount())
            }, false);
        }
        addDocxRow(table, new String[]{"总计", "", blankZero(leaderTotal), blankZero(coachTotal), blankZero(staffTotal), blankZero(athleteTotal), String.valueOf(leaderTotal + coachTotal + staffTotal + athleteTotal)}, true);
    }

    private byte[] generateTaekwondoPdf(OrderBookData data) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 54, 54, 82, 54);
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPageEvent(new TaekwondoPdfPageEvent(data, resolveChineseBaseFont()));
            document.open();
            addTaekwondoPdfTitle(document, "各代表队名单");
            addTaekwondoPdfRepresentativeList(document, data.teams.values());
            document.newPage();
            addTaekwondoPdfTitle(document, "各项目分组表");
            addTaekwondoPdfGroupTables(document, data);
            document.newPage();
            addTaekwondoPdfTitle(document, "各代表队人数统计表");
            addTaekwondoPdfTeamStats(document, data.teams.values());
            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("生成跆拳道PDF秩序册失败", e);
        }
    }

    private void addTaekwondoPdfRepresentativeList(Document document, Collection<TeamData> teams) throws DocumentException, IOException {
        PdfPTable table = new PdfPTable(new float[]{0.55f, 1.65f, 0.8f, 1.35f, 1.65f, 1.4f, 0.95f, 0.95f});
        table.setWidthPercentage(100);
        table.setSplitRows(true);
        table.setSpacingBefore(46);
        int teamIndex = 1;
        for (TeamData team : teams) {
            PdfPCell section = createTaekwondoPdfCell("（" + teamIndex++ + "）" + team.unitName + "（" + team.totalCount() + "人）", 11, Font.BOLD);
            section.setColspan(8);
            section.setHorizontalAlignment(Element.ALIGN_LEFT);
            section.setPadding(3);
            table.addCell(section);
            addTaekwondoPdfHeaderRow(table, new String[]{"序", "姓名", "性别", "职务", "出生年月", "组别", "竞技", "品势"});

            int index = 1;
            index = addTaekwondoPdfPeopleRows(table, index, "领队", team.leaders.values());
            index = addTaekwondoPdfPeopleRows(table, index, "教练", team.coaches.values());
            index = addTaekwondoPdfPeopleRows(table, index, "工作人员", team.staff.values());
            for (AthleteLine athlete : team.athletes.values()) {
                addTaekwondoPdfRow(table, new String[]{
                        String.valueOf(index++),
                        athlete.name,
                        defaultText(athlete.gender, ""),
                        "运动员",
                        formatBirthdate(athlete.birthdate, athlete.idCard),
                        defaultText(athlete.taekwondoGroupName, ""),
                        joinInline(athlete.kyorugiItems),
                        joinInline(athlete.poomsaeItems)
                });
            }
        }
        document.add(table);
    }

    private int addTaekwondoPdfPeopleRows(PdfPTable table, int index, String role, Collection<PersonLine> people) throws IOException {
        for (PersonLine person : people) {
            addTaekwondoPdfRow(table, new String[]{String.valueOf(index++), person.name(), "", role, "", "", "", ""});
        }
        return index;
    }

    private void addTaekwondoPdfGroupTables(Document document, OrderBookData data) throws DocumentException, IOException {
        PdfPTable table = new PdfPTable(new float[]{1.45f, 0.45f, 2.35f, 1.05f, 2.35f, 1.05f});
        table.setWidthPercentage(100);
        table.setSplitRows(false);
        table.setSpacingBefore(40);
        addTaekwondoPdfHeaderRow(table, new String[]{"项目", "人数", "代表队", "姓名", "代表队", "姓名"});
        for (TaekwondoGroupBlock block : buildTaekwondoGroupBlocks(data)) {
            List<GroupEntry> entries = block.entries();
            int rowCount = Math.max(1, (int) Math.ceil(entries.size() / 2.0));
            for (int i = 0; i < entries.size(); i += 2) {
                GroupEntry left = entries.get(i);
                GroupEntry right = i + 1 < entries.size() ? entries.get(i + 1) : null;
                if (i == 0) {
                    PdfPCell labelCell = createTaekwondoPdfCell(block.label(), 8, Font.NORMAL);
                    labelCell.setRowspan(rowCount);
                    table.addCell(labelCell);
                    PdfPCell countCell = createTaekwondoPdfCell(String.valueOf(entries.size()), 8, Font.NORMAL);
                    countCell.setRowspan(rowCount);
                    table.addCell(countCell);
                }
                addTaekwondoPdfCell(table, left.unitName(), 8, Font.NORMAL);
                addTaekwondoPdfCell(table, left.participantDisplay(), 8, Font.NORMAL);
                addTaekwondoPdfCell(table, right == null ? "" : right.unitName(), 8, Font.NORMAL);
                addTaekwondoPdfCell(table, right == null ? "" : right.participantDisplay(), 8, Font.NORMAL);
            }
        }
        document.add(table);
    }

    private void addTaekwondoPdfTeamStats(Document document, Collection<TeamData> teams) throws DocumentException, IOException {
        PdfPTable table = new PdfPTable(new float[]{0.65f, 3.0f, 0.8f, 0.8f, 1.0f, 1.0f, 0.8f});
        table.setWidthPercentage(100);
        table.setSpacingBefore(56);
        addTaekwondoPdfHeaderRow(table, new String[]{"序", "代表队", "领队", "教练", "工作人员", "运动员", "总计"});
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
        XWPFTable table = header.createTable(1, 3);
        table.setWidthType(TableWidthType.PCT);
        table.setWidth("100%");
        XWPFTableRow row = table.getRow(0);
        setDocxCellText(row.getCell(0), defaultText(data.event.getName(), ""), false);
        setDocxCellText(row.getCell(1), formatEventDateRange(data.event), false);
        setDocxCellText(row.getCell(2), defaultText(data.event.getLocation(), ""), false);

        XWPFFooter footer = document.createFooter(HeaderFooterType.DEFAULT);
        XWPFParagraph paragraph = footer.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun prefix = paragraph.createRun();
        prefix.setFontFamily("宋体");
        prefix.setFontSize(10);
        prefix.setText("- ");
        addDocxPageNumberField(paragraph);
        XWPFRun suffix = paragraph.createRun();
        suffix.setFontFamily("宋体");
        suffix.setFontSize(10);
        suffix.setText(" -");
    }

    private void addDocxPageNumberField(XWPFParagraph paragraph) {
        XWPFRun begin = paragraph.createRun();
        begin.getCTR().addNewFldChar().setFldCharType(STFldCharType.BEGIN);
        XWPFRun instr = paragraph.createRun();
        instr.getCTR().addNewInstrText().setStringValue("PAGE");
        XWPFRun separate = paragraph.createRun();
        separate.getCTR().addNewFldChar().setFldCharType(STFldCharType.SEPARATE);
        XWPFRun current = paragraph.createRun();
        current.setFontFamily("宋体");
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

    private List<TaekwondoGroupBlock> buildTaekwondoGroupBlocks(OrderBookData data) {
        List<GroupEntry> allEntries = data.groupEntries.values().stream()
                .flatMap(Collection::stream)
                .filter(entry -> isTaekwondoProject(entry.projectCode(), entry.contestName()))
                .collect(Collectors.toList());
        Map<String, List<GroupEntry>> grouped = new LinkedHashMap<>();
        for (GroupEntry entry : allEntries) {
            String label = buildTaekwondoGroupLabel(entry);
            grouped.computeIfAbsent(label, ignored -> new ArrayList<>()).add(entry);
        }
        List<TaekwondoGroupBlock> blocks = new ArrayList<>();
        for (Map.Entry<String, List<GroupEntry>> entry : grouped.entrySet()) {
            List<GroupEntry> rows = entry.getValue();
            rows.sort(Comparator.comparing(GroupEntry::unitName).thenComparing(GroupEntry::participantDisplay));
            blocks.add(new TaekwondoGroupBlock(entry.getKey(), rows));
        }
        blocks.sort(Comparator.comparing(TaekwondoGroupBlock::label));
        return blocks;
    }

    private String buildTaekwondoGroupLabel(GroupEntry entry) {
        String groupName = defaultText(entry.groupName(), "");
        String stem = groupName.replaceAll("组$", "");
        String gender = normalizeGender(firstMemberGender(entry));
        String level = normalizeTaekwondoLevel(entry.level());
        if (stem.startsWith("小学") && stem.length() > 2 && !gender.isBlank()) {
            return "小学" + gender + stem.substring(2) + level;
        }
        if (stem.matches("[甲乙丙丁]") && !gender.isBlank()) {
            return gender + stem + level;
        }
        if (!gender.isBlank()) {
            return stem + ("男".equals(gender) ? "男子" : "女子") + level;
        }
        return stem + level;
    }

    private String firstMemberGender(GroupEntry entry) {
        return entry.members().stream()
                .map(MemberLine::gender)
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .orElse("");
    }

    private String normalizeGender(String gender) {
        String text = defaultText(gender, "");
        if (text.contains("男")) {
            return "男";
        }
        if (text.contains("女")) {
            return "女";
        }
        return "";
    }

    private String normalizeTaekwondoLevel(String level) {
        String text = defaultText(level, "");
        text = text.replace("KG", "kg").replace("Kg", "kg");
        text = text.replaceFirst("^(男子|女子|男|女)(甲|乙|丙|丁)?", "");
        text = text.replaceFirst("^(甲|乙|丙|丁)(?=\\d)", "");
        return text;
    }

    private String formatBirthdate(LocalDate birthdate, String idCard) {
        LocalDate resolved = birthdate == null ? IdCardUtils.birthdate(idCard) : birthdate;
        return resolved == null ? "" : resolved.toString();
    }

    private String joinInline(Collection<String> values) {
        return values.stream()
                .filter(value -> value != null && !value.isBlank())
                .distinct()
                .collect(Collectors.joining("、"));
    }

    private String blankZero(int value) {
        return value == 0 ? "" : String.valueOf(value);
    }

    private boolean isTaekwondoEvent(Long eventId) {
        return contestMapper.findByEventId(eventId).stream()
                .anyMatch(contest -> isTaekwondoContest(contest));
    }

    private boolean isTaekwondoContest(Contest contest) {
        return contest != null && isTaekwondoProject(contest.getProjectCode(), contest.getName());
    }

    private boolean isTaekwondoProject(Integer projectCode, String contestName) {
        if (projectCode != null && TAEKWONDO_PROJECT_CODES.contains(projectCode)) {
            return true;
        }
        return contestName != null && contestName.contains("跆拳道");
    }

    private boolean isTaekwondoPoomsae(Integer projectCode, String contestName) {
        if (projectCode != null && TAEKWONDO_POOMSAE_CODES.contains(projectCode)) {
            return true;
        }
        return contestName != null && contestName.contains("品势");
    }

    private boolean isTaekwondoKyorugi(Integer projectCode, String contestName) {
        if (projectCode != null && TAEKWONDO_KYORUGI_CODES.contains(projectCode)) {
            return true;
        }
        return contestName != null && contestName.contains("竞技");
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
            Font headerFont = new Font(baseFont, 9, Font.NORMAL);
            Font footerFont = new Font(baseFont, 10, Font.NORMAL);
            float headerY = page.getTop() - 48;
            float lineY = headerY - 8;

            ColumnText.showTextAligned(canvas, Element.ALIGN_LEFT, new Phrase(eventName, headerFont), document.left(), headerY, 0);
            ColumnText.showTextAligned(canvas, Element.ALIGN_CENTER, new Phrase(dateRange, headerFont), page.getWidth() / 2, headerY, 0);
            ColumnText.showTextAligned(canvas, Element.ALIGN_RIGHT, new Phrase(location, headerFont), page.getRight() - document.rightMargin(), headerY, 0);

            canvas.setLineWidth(0.6f);
            canvas.moveTo(document.left(), lineY);
            canvas.lineTo(page.getRight() - document.rightMargin(), lineY);
            canvas.stroke();

            ColumnText.showTextAligned(canvas, Element.ALIGN_CENTER, new Phrase("- " + writer.getPageNumber() + " -", footerFont), page.getWidth() / 2, 28, 0);
        }
    }

    private static class OrderBookData {
        private final Event event;
        private final Map<String, TeamData> teams = new LinkedHashMap<>();
        private final Map<String, List<GroupEntry>> groupEntries = new LinkedHashMap<>();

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
        private String taekwondoGroupName;
        private final Set<String> kyorugiItems = new LinkedHashSet<>();
        private final Set<String> poomsaeItems = new LinkedHashSet<>();

        private AthleteLine(Long athleteId, String name, String gender, LocalDate birthdate, String idCard, String phone) {
            this.athleteId = athleteId;
            this.name = name;
            this.gender = gender;
            this.birthdate = birthdate;
            this.idCard = idCard;
            this.phone = phone;
        }

        private void setTaekwondoGroupName(String groupName) {
            if ((taekwondoGroupName == null || taekwondoGroupName.isBlank()) && groupName != null && !groupName.isBlank()) {
                taekwondoGroupName = groupName;
            }
        }
    }

    private record MemberLine(Long athleteId, String name, String gender, LocalDate birthdate, String idCard, String phone) {
        private String key() {
            return (athleteId == null ? name : String.valueOf(athleteId)) + "|" + Objects.toString(name, "");
        }
    }

    private record GroupEntry(String signupType, Integer projectCode, String contestName, String groupName, String level,
                              String participantName, String participantNumber, List<MemberLine> members,
                              String unitName) {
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
    }

    private record GroupedEntries(String contestName, String groupName, String level, List<GroupEntry> entries) {
    }

    private record TaekwondoGroupBlock(String label, List<GroupEntry> entries) {
    }
}
