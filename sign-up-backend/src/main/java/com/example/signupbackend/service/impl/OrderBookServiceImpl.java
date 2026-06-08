package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.OrderBookService;
import com.example.signupbackend.service.SignupService;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.BreakType;
import org.apache.poi.xwpf.usermodel.TableWidthType;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class OrderBookServiceImpl implements OrderBookService {
    private static final String FORMAT_DOCX = "docx";
    private static final String FORMAT_PDF = "pdf";

    @Autowired
    private EventService eventService;

    @Autowired
    private SignupService signupService;

    private volatile BaseFont chineseBaseFont;

    @Override
    public ExportFile generateOrderBook(Long eventId, String format) {
        Event event = eventService.findById(eventId);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }

        String normalizedFormat = normalizeFormat(format);
        OrderBookData data = buildOrderBookData(event);
        if (data.teams.isEmpty()) {
            throw new IllegalArgumentException("该赛事暂无审核通过的报名信息");
        }

        byte[] content = FORMAT_PDF.equals(normalizedFormat)
                ? generatePdf(data)
                : generateDocx(data);
        String extension = FORMAT_PDF.equals(normalizedFormat) ? ".pdf" : ".docx";
        String contentType = FORMAT_PDF.equals(normalizedFormat)
                ? "application/pdf"
                : "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        return new ExportFile(content, safeFileName(event.getName()) + "_秩序册" + extension, contentType);
    }

    private OrderBookData buildOrderBookData(Event event) {
        List<SignupFullInfoVO> approvedSignups = signupService.getFullInfosByEventId(event.getId()).stream()
                .filter(signup -> "approved".equals(signup.getStatus()))
                .collect(Collectors.toList());

        OrderBookData data = new OrderBookData(event);
        for (SignupFullInfoVO signup : approvedSignups) {
            String unitName = defaultText(signup.getUnitName(), "未知单位");
            TeamData team = data.teams.computeIfAbsent(unitName, name -> new TeamData(name));

            addPeople(team.leaders, signup.getLeaders());
            addPeople(team.coaches, signup.getHeadCoaches());
            addPeople(team.staff, signup.getStaff());

            for (SignupFullInfoVO.AthleteInfoVO athlete : safeList(signup.getAthletes())) {
                String signupType = normalizeSignupType(athlete.getSignupType());
                List<MemberLine> members = normalizeMembers(athlete);
                String projectText = buildProjectText(signupType, athlete);

                for (MemberLine member : members) {
                    AthleteLine athleteLine = team.athletes.computeIfAbsent(member.key(), key ->
                            new AthleteLine(member.athleteId, member.name, member.gender, member.idCard, member.phone));
                    athleteLine.projects.add(projectText);
                }

                GroupEntry entry = new GroupEntry(
                        signupType,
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
            XWPFTable table = createDocxTable(document, new String[]{"竞赛项目", "组别", "级别", type.equals("individual") ? "人数" : "队数", "参赛主体", "成员", "单位"});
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
            PdfPTable table = createPdfTable(new float[]{1.8f, 1.5f, 1.4f, 0.8f, 2.3f, 3.0f, 2.0f}, new String[]{"竞赛项目", "组别", "级别", type.equals("individual") ? "人数" : "队数", "参赛主体", "成员", "单位"});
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
            members.add(new MemberLine(member.getAthleteId(), defaultText(member.getName(), "未知"), member.getGender(), member.getIdCard(), member.getPhone()));
        }
        if (members.isEmpty()) {
            members.add(new MemberLine(athlete.getId(), defaultText(athlete.getName(), athlete.getParticipantName()), athlete.getGender(), athlete.getIdCard(), athlete.getPhone()));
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
        private final String idCard;
        private final String phone;
        private final Set<String> projects = new LinkedHashSet<>();

        private AthleteLine(Long athleteId, String name, String gender, String idCard, String phone) {
            this.athleteId = athleteId;
            this.name = name;
            this.gender = gender;
            this.idCard = idCard;
            this.phone = phone;
        }
    }

    private record MemberLine(Long athleteId, String name, String gender, String idCard, String phone) {
        private String key() {
            return (athleteId == null ? name : String.valueOf(athleteId)) + "|" + Objects.toString(name, "");
        }
    }

    private record GroupEntry(String signupType, String contestName, String groupName, String level,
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
    }

    private record GroupedEntries(String contestName, String groupName, String level, List<GroupEntry> entries) {
    }
}
