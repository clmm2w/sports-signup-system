package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.service.SignupRosterExportService;
import com.example.signupbackend.service.SignupService;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.TableRowAlign;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTLanguage;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblGrid;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblWidth;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STPageOrientation;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STHint;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTblWidth;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
public class SignupRosterExportServiceImpl implements SignupRosterExportService {
    private static final String DOCX_CONTENT_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final DateTimeFormatter EXPORT_TIME = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm");
    private static final int TABLE_WIDTH_DXA = 15280;
    private static final int[] SUMMARY_WIDTHS = {1800, 5840, 1800, 5840};
    private static final int[] STAFF_WIDTHS = {900, 1800, 2500, 5700, 4380};
    private static final int[] ATHLETE_WIDTHS = {700, 1700, 900, 1800, 4000, 2600, 3580};
    private static final int[] PROJECT_WIDTHS = {650, 1200, 2100, 1900, 1600, 2600, 3100, 2130};

    @Autowired
    private SignupService signupService;

    @Override
    public ExportFile generateRoster(Long signupId) {
        SignupFullInfoVO info = signupService.getFullInfoBySignupId(signupId);
        if (info == null) {
            throw new IllegalArgumentException("报名记录不存在");
        }

        String eventName = defaultText(info.getEventName(), "未知赛事");
        String unitName = defaultText(info.getUnitName(), "未知单位");
        byte[] content = generateDocx(info);
        return new ExportFile(
                content,
                safeFileName(eventName) + "_" + safeFileName(unitName) + "_报名名单.docx",
                DOCX_CONTENT_TYPE
        );
    }

    private byte[] generateDocx(SignupFullInfoVO info) {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            configureLandscapePage(document);
            addTitle(document, defaultText(info.getEventName(), "未知赛事") + "报名名单");
            addCenteredText(document, "审核状态：" + statusLabel(info.getStatus())
                    + "    导出时间：" + LocalDateTime.now().format(EXPORT_TIME), 10, false);
            addSummaryTable(document, info);
            addStaffSection(document, info);
            if (info.isDelegationEnabled()) {
                addDelegationSections(document, info);
            } else {
                addAthleteSection(document, "运动员名单", safeList(info.getAthletes()));
                addProjectSection(document, "报名项目明细", safeList(info.getAthletes()));
            }
            document.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("生成报名名单失败", e);
        }
    }

    private void configureLandscapePage(XWPFDocument document) {
        CTSectPr section = document.getDocument().getBody().addNewSectPr();
        CTPageSz pageSize = section.addNewPgSz();
        pageSize.setOrient(STPageOrientation.LANDSCAPE);
        pageSize.setW(BigInteger.valueOf(16840));
        pageSize.setH(BigInteger.valueOf(11900));
        CTPageMar margins = section.addNewPgMar();
        margins.setTop(BigInteger.valueOf(720));
        margins.setBottom(BigInteger.valueOf(720));
        margins.setLeft(BigInteger.valueOf(720));
        margins.setRight(BigInteger.valueOf(720));
    }

    private void addSummaryTable(XWPFDocument document, SignupFullInfoVO info) {
        addHeading(document, "报名信息");
        XWPFTable table = createTable(document, 4);
        addRow(table, new String[]{"单位名称", defaultText(info.getUnitName(), "-"), "所属地区", defaultText(info.getUnitArea(), "-")}, Set.of(0, 2));
        addRow(table, new String[]{"联系人", defaultText(info.getUnitContact(), "-"), "联系电话", defaultText(info.getUnitContactPhone(), "-")}, Set.of(0, 2));
        applyTableGeometry(table, SUMMARY_WIDTHS);
    }

    private void addStaffSection(XWPFDocument document, SignupFullInfoVO info) {
        addHeading(document, "领队、教练及工作人员");
        XWPFTable table = createTableWithHeader(document, new String[]{"序号", "职务", "姓名", "身份证号", "联系电话"});
        List<StaffLine> staff = new ArrayList<>();
        addStaff(staff, "领队", info.getLeaders());
        addStaff(staff, "教练", info.getHeadCoaches());
        addStaff(staff, "教练", info.getAssistantCoaches());
        addStaff(staff, "工作人员", info.getStaff());
        staff.sort(Comparator.comparingInt(StaffLine::roleOrder).thenComparing(StaffLine::name));

        if (staff.isEmpty()) {
            addEmptyRow(table, 5);
            applyTableGeometry(table, STAFF_WIDTHS);
            return;
        }
        for (int i = 0; i < staff.size(); i++) {
            StaffLine person = staff.get(i);
            addRow(table, new String[]{
                    String.valueOf(i + 1), person.role(), person.name(), person.idCard(), person.phone()
            }, Set.of());
        }
        applyTableGeometry(table, STAFF_WIDTHS);
    }

    private void addDelegationSections(XWPFDocument document, SignupFullInfoVO info) {
        Map<Integer, List<SignupFullInfoVO.AthleteInfoVO>> entriesByDelegation = safeList(info.getAthletes()).stream()
                .collect(Collectors.groupingBy(
                        item -> item.getDelegationNo() == null ? 1 : item.getDelegationNo(),
                        java.util.TreeMap::new,
                        Collectors.toList()
                ));
        for (Map.Entry<Integer, List<SignupFullInfoVO.AthleteInfoVO>> entry : entriesByDelegation.entrySet()) {
            String delegationName = entry.getValue().stream()
                    .map(SignupFullInfoVO.AthleteInfoVO::getDelegationName)
                    .filter(name -> name != null && !name.isBlank())
                    .findFirst()
                    .orElse(defaultText(info.getUnitName(), "") + delegationShortName(entry.getKey()));
            addAthleteSection(document, delegationName + "运动员名单", entry.getValue());
            addProjectSection(document, delegationName + "报名项目明细", entry.getValue());
        }
    }

    private void addAthleteSection(XWPFDocument document, String heading,
                                   List<SignupFullInfoVO.AthleteInfoVO> entries) {
        addHeading(document, heading);
        XWPFTable table = createTableWithHeader(document, new String[]{
                "序号", "姓名", "性别", "出生日期", "身份证号", "联系电话", "报名项目"
        });
        List<AthleteLine> athletes = collectAthletes(entries);
        if (athletes.isEmpty()) {
            addEmptyRow(table, 7);
            applyTableGeometry(table, ATHLETE_WIDTHS);
            return;
        }
        for (int i = 0; i < athletes.size(); i++) {
            AthleteLine athlete = athletes.get(i);
            addRow(table, new String[]{
                    String.valueOf(i + 1),
                    athlete.name,
                    athlete.gender,
                    formatDate(athlete.birthdate),
                    athlete.idCard,
                    athlete.phone,
                    String.join("、", athlete.projects)
            }, Set.of());
        }
        applyTableGeometry(table, ATHLETE_WIDTHS);
    }

    private void addProjectSection(XWPFDocument document, String heading,
                                   List<SignupFullInfoVO.AthleteInfoVO> sourceEntries) {
        addHeading(document, heading);
        XWPFTable table = createTableWithHeader(document, new String[]{
                "序号", "报名类型", "竞赛项目", "组别", "级别", "参赛人/队伍", "成员", "运动员号码"
        });
        List<SignupFullInfoVO.AthleteInfoVO> entries = new ArrayList<>(safeList(sourceEntries));
        entries.sort(Comparator
                .comparing((SignupFullInfoVO.AthleteInfoVO item) -> defaultText(item.getContestName(), ""))
                .thenComparing(item -> defaultText(item.getGroupName(), ""))
                .thenComparing(item -> defaultText(item.getLevel(), ""))
                .thenComparing(item -> defaultText(item.getSignupType(), ""))
                .thenComparing(item -> defaultText(item.getParticipantName(), item.getName())));

        if (entries.isEmpty()) {
            addEmptyRow(table, 8);
            applyTableGeometry(table, PROJECT_WIDTHS);
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            SignupFullInfoVO.AthleteInfoVO item = entries.get(i);
            List<ParticipantMemberInfo> members = safeList(item.getMembers());
            String memberNames = members.stream()
                    .map(ParticipantMemberInfo::getName)
                    .filter(name -> name != null && !name.isBlank())
                    .sorted()
                    .collect(Collectors.joining("、"));
            String participantName = defaultText(item.getParticipantName(), defaultText(item.getName(), memberNames));
            addRow(table, new String[]{
                    String.valueOf(i + 1),
                    signupTypeLabel(item.getSignupType()),
                    defaultText(item.getContestName(), "-"),
                    defaultText(item.getGroupName(), "-"),
                    defaultText(item.getLevel(), "-"),
                    participantName,
                    memberNames.isBlank() ? "-" : memberNames,
                    defaultText(item.getParticipantNumber(), defaultText(item.getAthleteNumber(), "-"))
            }, Set.of());
        }
        applyTableGeometry(table, PROJECT_WIDTHS);
    }

    private List<AthleteLine> collectAthletes(List<SignupFullInfoVO.AthleteInfoVO> entries) {
        Map<String, AthleteLine> athletes = new LinkedHashMap<>();
        for (SignupFullInfoVO.AthleteInfoVO entry : safeList(entries)) {
            String project = buildProjectText(entry);
            List<ParticipantMemberInfo> members = safeList(entry.getMembers());
            if (("team".equals(entry.getSignupType()) || "mixed".equals(entry.getSignupType())) && !members.isEmpty()) {
                for (ParticipantMemberInfo member : members) {
                    mergeAthlete(athletes, member.getAthleteId(), member.getName(), member.getGender(), member.getBirthdate(),
                            member.getIdCard(), member.getPhone(), project);
                }
            } else {
                mergeAthlete(athletes, entry.getId(), entry.getName(), entry.getGender(), entry.getBirthdate(),
                        entry.getIdCard(), entry.getPhone(), project);
            }
        }
        return athletes.values().stream()
                .sorted(Comparator.comparing((AthleteLine athlete) -> athlete.name)
                        .thenComparing(athlete -> athlete.idCard))
                .toList();
    }

    private void mergeAthlete(Map<String, AthleteLine> athletes, Long athleteId, String name, String gender,
                              LocalDate birthdate, String idCard, String phone, String project) {
        String key;
        if (athleteId != null) {
            key = "id:" + athleteId;
        } else if (idCard != null && !idCard.isBlank()) {
            key = "id-card:" + idCard.trim();
        } else {
            key = "name:" + defaultText(name, "未知") + "|birthdate:" + formatDate(birthdate);
        }
        AthleteLine athlete = athletes.computeIfAbsent(key, ignored ->
                new AthleteLine(defaultText(name, "未知"), defaultText(gender, "-"), birthdate,
                        defaultText(idCard, "-"), defaultText(phone, "-")));
        if (project != null && !project.isBlank()) {
            athlete.projects.add(project);
        }
    }

    private String buildProjectText(SignupFullInfoVO.AthleteInfoVO entry) {
        List<String> parts = new ArrayList<>();
        parts.add(defaultText(entry.getContestName(), "未知项目"));
        if (entry.getGroupName() != null && !entry.getGroupName().isBlank()) parts.add(entry.getGroupName());
        if (entry.getLevel() != null && !entry.getLevel().isBlank()) parts.add(entry.getLevel());
        return String.join(" / ", parts) + "（" + signupTypeLabel(entry.getSignupType()) + "）";
    }

    private void addStaff(List<StaffLine> target, String fallbackRole, List<SignupFullInfoVO.CoachInfoVO> people) {
        for (SignupFullInfoVO.CoachInfoVO person : safeList(people)) {
            String role = defaultText(person.getRole(), fallbackRole);
            target.add(new StaffLine(role, defaultText(person.getName(), "未知"), defaultText(person.getIdCard(), "-"),
                    defaultText(person.getPhone(), "-"), roleOrder(role)));
        }
    }

    private int roleOrder(String role) {
        if ("领队".equals(role)) return 1;
        if (role != null && role.contains("教练")) return 2;
        return 3;
    }

    private XWPFTable createTableWithHeader(XWPFDocument document, String[] headers) {
        XWPFTable table = createTable(document, headers.length);
        XWPFTableRow row = table.createRow();
        ensureCells(row, headers.length);
        for (int i = 0; i < headers.length; i++) {
            setCellText(row.getCell(i), headers[i], true, "E8EEF5");
        }
        row.getCtRow().addNewTrPr().addNewTblHeader();
        return table;
    }

    private XWPFTable createTable(XWPFDocument document, int columns) {
        XWPFTable table = document.createTable(1, columns);
        table.removeRow(0);
        table.setTableAlignment(TableRowAlign.LEFT);
        table.setCellMargins(80, 120, 80, 120);
        return table;
    }

    private void applyTableGeometry(XWPFTable table, int[] widths) {
        if (widths.length == 0 || java.util.Arrays.stream(widths).sum() != TABLE_WIDTH_DXA) {
            throw new IllegalArgumentException("Word表格列宽配置不正确");
        }

        CTTblPr tableProperties = table.getCTTbl().getTblPr();
        CTTblWidth tableWidth = tableProperties.isSetTblW() ? tableProperties.getTblW() : tableProperties.addNewTblW();
        tableWidth.setType(STTblWidth.DXA);
        tableWidth.setW(BigInteger.valueOf(TABLE_WIDTH_DXA));
        CTTblWidth tableIndent = tableProperties.isSetTblInd() ? tableProperties.getTblInd() : tableProperties.addNewTblInd();
        tableIndent.setType(STTblWidth.DXA);
        tableIndent.setW(BigInteger.valueOf(120));

        CTTblGrid grid = table.getCTTbl().getTblGrid();
        if (grid == null) {
            grid = table.getCTTbl().addNewTblGrid();
        }
        while (grid.sizeOfGridColArray() > 0) {
            grid.removeGridCol(0);
        }
        for (int width : widths) {
            grid.addNewGridCol().setW(BigInteger.valueOf(width));
        }

        for (XWPFTableRow row : table.getRows()) {
            for (int i = 0; i < Math.min(widths.length, row.getTableCells().size()); i++) {
                XWPFTableCell cell = row.getCell(i);
                cell.setWidth(String.valueOf(widths[i]));
                cell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
            }
        }
    }

    private void addRow(XWPFTable table, String[] values, Set<Integer> boldColumns) {
        XWPFTableRow row = table.createRow();
        ensureCells(row, values.length);
        for (int i = 0; i < values.length; i++) {
            setCellText(row.getCell(i), values[i], boldColumns.contains(i), boldColumns.contains(i) ? "EEF3F8" : null);
        }
    }

    private void addEmptyRow(XWPFTable table, int columns) {
        XWPFTableRow row = table.createRow();
        ensureCells(row, columns);
        setCellText(row.getCell(0), "暂无", false, null);
        if (columns > 1) {
            row.getCell(0).getCTTc().addNewTcPr().addNewGridSpan().setVal(BigInteger.valueOf(columns));
            for (int i = columns - 1; i >= 1; i--) {
                row.removeCell(i);
            }
        }
    }

    private void ensureCells(XWPFTableRow row, int columns) {
        while (row.getTableCells().size() < columns) {
            row.addNewTableCell();
        }
    }

    private void setCellText(XWPFTableCell cell, String text, boolean bold, String fill) {
        if (fill != null) {
            cell.getCTTc().addNewTcPr().addNewShd().setFill(fill);
        }
        cell.removeParagraph(0);
        XWPFParagraph paragraph = cell.addParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun run = paragraph.createRun();
        styleRun(run, 9, bold);
        String[] lines = defaultText(text, "").split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) run.addBreak();
            run.setText(lines[i]);
        }
    }

    private void addTitle(XWPFDocument document, String text) {
        addCenteredText(document, text, 18, true);
    }

    private void addHeading(XWPFDocument document, String text) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setSpacingBefore(160);
        paragraph.setSpacingAfter(80);
        XWPFRun run = paragraph.createRun();
        styleRun(run, 13, true);
        run.setColor("1F4D78");
        run.setText(text);
    }

    private void addCenteredText(XWPFDocument document, String text, int size, boolean bold) {
        XWPFParagraph paragraph = document.createParagraph();
        paragraph.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun run = paragraph.createRun();
        styleRun(run, size, bold);
        run.setText(text);
    }

    private void styleRun(XWPFRun run, int size, boolean bold) {
        run.setFontFamily("SimSun");
        run.setFontSize(size);
        run.setBold(bold);
        var runProperties = run.getCTR().isSetRPr() ? run.getCTR().getRPr() : run.getCTR().addNewRPr();
        var fonts = runProperties.sizeOfRFontsArray() > 0 ? runProperties.getRFontsArray(0) : runProperties.addNewRFonts();
        fonts.setAscii("SimSun");
        fonts.setHAnsi("SimSun");
        fonts.setEastAsia("SimSun");
        fonts.setHint(STHint.EAST_ASIA);
        CTLanguage language = runProperties.sizeOfLangArray() > 0 ? runProperties.getLangArray(0) : runProperties.addNewLang();
        language.setVal("zh-CN");
        language.setEastAsia("zh-CN");
    }

    private String signupTypeLabel(String type) {
        if ("team".equals(type)) return "团队";
        if ("mixed".equals(type)) return "混双";
        return "个人";
    }

    private String delegationShortName(int delegationNo) {
        String[] names = {"一", "二", "三", "四", "五", "六", "七", "八", "九", "十"};
        return (delegationNo >= 1 && delegationNo <= names.length ? names[delegationNo - 1] : delegationNo) + "队";
    }

    private String statusLabel(String status) {
        if ("approved".equals(status)) return "已通过";
        if ("rejected".equals(status)) return "已驳回";
        if ("pending".equals(status)) return "未审核";
        if ("withdrawn".equals(status)) return "已撤回";
        if ("draft".equals(status)) return "草稿";
        return defaultText(status, "未知");
    }

    private String safeFileName(String value) {
        return defaultText(value, "报名").replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private String formatDate(LocalDate value) {
        return value == null ? "-" : value.toString();
    }

    private String defaultText(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private record StaffLine(String role, String name, String idCard, String phone, int roleOrder) {
    }

    private static final class AthleteLine {
        private final String name;
        private final String gender;
        private final LocalDate birthdate;
        private final String idCard;
        private final String phone;
        private final Set<String> projects = new TreeSet<>();

        private AthleteLine(String name, String gender, LocalDate birthdate, String idCard, String phone) {
            this.name = name;
            this.gender = gender;
            this.birthdate = birthdate;
            this.idCard = idCard;
            this.phone = phone;
        }
    }
}
