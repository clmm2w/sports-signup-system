package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.WeighInSheetExportService;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class WeighInSheetExportServiceImpl implements WeighInSheetExportService {
    private static final String CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String[] INDIVIDUAL_HEADERS = {
            "序号", "姓名", "性别", "代表队", "级别",
            "第一次称重(Kg)", "第二次称重(Kg)", "是否合格", "运动员签字"
    };
    private static final int[] INDIVIDUAL_COLUMN_WIDTHS = {5, 11, 6, 28, 25, 12, 12, 9, 14};
    private static final String[] TEAM_HEADERS = {
            "姓名", "性别", "代表队", "级别",
            "（男）第一次称重(Kg)", "（女）第二次称重(Kg)", "是否合格", "运动员签字"
    };
    private static final int[] TEAM_COLUMN_WIDTHS = {36, 9, 28, 20, 13, 13, 9, 14};
    private static final Pattern WEIGHT_PATTERN = Pattern.compile(
            "(?i)(\\d+(?:\\.\\d+)?)\\s*(kg|公斤)\\s*(\\+|以上|以下)?"
    );

    @Autowired
    private EventService eventService;

    @Autowired
    private SignupService signupService;

    @Override
    public ExportFile generate(Long eventId) {
        Event event = eventService.findById(eventId);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }

        List<WeighInRow> rows = collectRows(signupService.getFullInfosByEventId(eventId));
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("该赛事暂无可导出的称重运动员");
        }

        byte[] content = createWorkbook(rows);
        return new ExportFile(
                content,
                safeFileName(event.getName()) + "_称重表.xlsx",
                CONTENT_TYPE
        );
    }

    private List<WeighInRow> collectRows(List<SignupFullInfoVO> signups) {
        Map<String, WeighInRow> uniqueRows = new LinkedHashMap<>();
        for (SignupFullInfoVO signup : safeList(signups)) {
            if (signup == null || !"approved".equals(signup.getStatus())) {
                continue;
            }
            for (SignupFullInfoVO.AthleteInfoVO entry : safeList(signup.getAthletes())) {
                if (isPoomsae(entry)) {
                    continue;
                }
                WeightInfo weight = findWeight(entry);
                List<ParticipantMemberInfo> members = safeList(entry.getMembers());
                if (members.size() > 1) {
                    if (weight != null || isCompetitiveTeamEntry(entry)) {
                        addTeamRow(uniqueRows, signup, entry, weight);
                    }
                    continue;
                }
                if (weight == null) {
                    continue;
                }
                addIndividualRow(uniqueRows, signup, entry, weight);
            }
        }

        List<WeighInRow> result = new ArrayList<>(uniqueRows.values());
        result.sort(Comparator
                .comparing(WeighInRow::team)
                .thenComparing(WeighInRow::project, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(WeighInRow::group, String.CASE_INSENSITIVE_ORDER)
                .thenComparingDouble(WeighInRow::weightValue)
                .thenComparing(WeighInRow::weightSuffix, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(WeighInRow::unit, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(WeighInRow::name, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private void addIndividualRow(Map<String, WeighInRow> uniqueRows,
                                  SignupFullInfoVO signup,
                                  SignupFullInfoVO.AthleteInfoVO entry,
                                  WeightInfo weight) {
        String name = defaultText(firstNonBlank(entry.getName(), entry.getParticipantName()), "未填写姓名");
        String gender = requireGender(name, entry.getGender());
        String project = defaultText(entry.getContestName(), "未命名项目");
        String group = normalizeWeightText(defaultText(entry.getGroupName(), ""), weight);
        String level = buildLevel(project, group, gender, weight.displayText());
        String unit = defaultText(signup.getUnitName(), "未填写代表队");
        String identity = entry.getId() == null
                ? unit + "|" + name + "|" + gender
                : String.valueOf(entry.getId());
        String key = "individual|" + identity + "|" + normalizeKey(project) + "|" + normalizeKey(group)
                + "|" + normalizeKey(weight.displayText());

        uniqueRows.putIfAbsent(key, new WeighInRow(
                name, gender, unit, project, group, level,
                weight.value(), weight.suffix(), false, 1
        ));
    }

    private void addTeamRow(Map<String, WeighInRow> uniqueRows,
                            SignupFullInfoVO signup,
                            SignupFullInfoVO.AthleteInfoVO entry,
                            WeightInfo weight) {
        List<String> names = new ArrayList<>();
        List<String> identities = new ArrayList<>();
        boolean hasMale = false;
        boolean hasFemale = false;
        for (ParticipantMemberInfo member : safeList(entry.getMembers())) {
            String name = defaultText(member.getName(), "未填写姓名");
            String gender = requireGender(name, member.getGender());
            names.add(name);
            hasMale = hasMale || "男".equals(gender);
            hasFemale = hasFemale || "女".equals(gender);
            identities.add(member.getAthleteId() == null
                    ? name + "|" + gender
                    : String.valueOf(member.getAthleteId()));
        }
        if (names.isEmpty()) {
            return;
        }

        String name = String.join("、", names);
        List<String> genders = new ArrayList<>();
        if (hasMale) {
            genders.add("男");
        }
        if (hasFemale) {
            genders.add("女");
        }
        String gender = String.join("、", genders);
        String project = defaultText(entry.getContestName(), "未命名项目");
        String group = weight == null
                ? defaultText(entry.getGroupName(), "")
                : normalizeWeightText(defaultText(entry.getGroupName(), ""), weight);
        String level = buildTeamLevel(project, group, entry.getLevel(), weight);
        String unit = defaultText(signup.getUnitName(), "未填写代表队");
        String key = "team|" + String.join(",", identities) + "|" + normalizeKey(project)
                + "|" + normalizeKey(group) + "|" + normalizeKey(defaultText(entry.getLevel(), ""));

        uniqueRows.putIfAbsent(key, new WeighInRow(
                name, gender, unit, project, group, level,
                weight == null ? Double.MAX_VALUE : weight.value(),
                weight == null ? "" : weight.suffix(), true, names.size()
        ));
    }

    private String requireGender(String name, String rawGender) {
        String gender = normalizeGender(rawGender);
        if (gender == null) {
            throw new InvalidDataException("运动员“" + name + "”性别未填写或不是男/女，请补全后再导出");
        }
        return gender;
    }

    private boolean isPoomsae(SignupFullInfoVO.AthleteInfoVO entry) {
        return entryText(entry).contains("品势");
    }

    private boolean isCompetitiveTeamEntry(SignupFullInfoVO.AthleteInfoVO entry) {
        String text = entryText(entry);
        return text.contains("竞技") || text.contains("团竞");
    }

    private String entryText(SignupFullInfoVO.AthleteInfoVO entry) {
        return defaultText(entry.getContestName(), "")
                + defaultText(entry.getGroupName(), "")
                + defaultText(entry.getLevel(), "");
    }

    private WeightInfo findWeight(SignupFullInfoVO.AthleteInfoVO entry) {
        if (entry == null) {
            return null;
        }
        String source = String.join(" ",
                defaultText(entry.getGroupName(), ""),
                defaultText(entry.getLevel(), "")
        );
        Matcher matcher = WEIGHT_PATTERN.matcher(source);
        if (!matcher.find()) {
            return null;
        }
        double value = Double.parseDouble(matcher.group(1));
        String number = matcher.group(1).endsWith(".0")
                ? matcher.group(1).substring(0, matcher.group(1).length() - 2)
                : matcher.group(1);
        String suffix = normalizeWeightSuffix(matcher.group(3));
        return new WeightInfo(value, suffix, number + "kg" + suffix);
    }

    private String buildLevel(String project, String group, String gender, String weight) {
        List<String> parts = new ArrayList<>();
        addPart(parts, project, "");
        addPart(parts, group, String.join("", parts));
        addPart(parts, gender, String.join("", parts));
        addPart(parts, weight, String.join("", parts));
        return String.join("", parts);
    }

    private String buildTeamLevel(String project, String group, String rawLevel, WeightInfo weight) {
        List<String> parts = new ArrayList<>();
        String normalizedLevel = weight == null
                ? defaultText(rawLevel, "")
                : normalizeWeightText(defaultText(rawLevel, ""), weight);
        String groupAndLevel = group + normalizedLevel;
        if (!normalizeKey(groupAndLevel).contains(normalizeKey(project))) {
            addPart(parts, project, "");
        }
        addPart(parts, group, String.join("", parts));
        addPart(parts, normalizedLevel, String.join("", parts));
        if (weight != null) {
            addPart(parts, weight.displayText(), String.join("", parts));
        }
        return String.join("", parts);
    }

    private String normalizeWeightText(String text, WeightInfo weight) {
        Matcher matcher = WEIGHT_PATTERN.matcher(defaultText(text, ""));
        return matcher.find() ? matcher.replaceFirst(weight.displayText()) : text;
    }

    private void addPart(List<String> parts, String value, String current) {
        String text = defaultText(value, "");
        if (!text.isBlank() && !normalizeKey(current).contains(normalizeKey(text))) {
            parts.add(text);
        }
    }

    private byte[] createWorkbook(List<WeighInRow> rows) {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            workbook.setForceFormulaRecalculation(true);
            Styles styles = createStyles(workbook);
            writeIndividualSheet(
                    workbook, "男子",
                    rows.stream().filter(row -> !row.team() && "男".equals(row.gender())).toList(),
                    styles
            );
            writeIndividualSheet(
                    workbook, "女子",
                    rows.stream().filter(row -> !row.team() && "女".equals(row.gender())).toList(),
                    styles
            );
            List<WeighInRow> teamRows = rows.stream().filter(WeighInRow::team).toList();
            if (!teamRows.isEmpty()) {
                writeTeamSheet(workbook, teamRows, styles);
            }
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("生成称重表失败", e);
        }
    }

    private void writeIndividualSheet(XSSFWorkbook workbook, String sheetName,
                                      List<WeighInRow> rows, Styles styles) {
        Sheet sheet = createBaseSheet(workbook, sheetName, INDIVIDUAL_COLUMN_WIDTHS, 8);
        writeTitleAndHeaders(sheet, sheetName + " 称重表", INDIVIDUAL_HEADERS, styles, 8);

        int rowIndex = 3;
        for (int i = 0; i < rows.size(); i++, rowIndex++) {
            WeighInRow data = rows.get(i);
            Row row = sheet.createRow(rowIndex);
            row.setHeightInPoints(20);
            setCell(row, 0, i + 1, styles.body());
            setCell(row, 1, data.name(), styles.body());
            setCell(row, 2, data.gender(), styles.body());
            setCell(row, 3, data.unit(), styles.body());
            setCell(row, 4, data.level(), styles.body());
            setBlankCell(row, 5, styles.weight());
            setBlankCell(row, 6, styles.weight());
            setBlankCell(row, 7, styles.body());
            setBlankCell(row, 8, styles.body());
            setCell(row, 9, data.memberCount(), styles.footer());
        }
        sheet.setColumnHidden(9, true);
        writeIndividualFooter(workbook, sheet, rows, rowIndex, styles);
    }

    private void writeTeamSheet(XSSFWorkbook workbook, List<WeighInRow> rows, Styles styles) {
        Sheet sheet = createBaseSheet(workbook, "多人", TEAM_COLUMN_WIDTHS, 7);
        writeTitleAndHeaders(sheet, "多人 称重表", TEAM_HEADERS, styles, 7);

        int rowIndex = 3;
        for (WeighInRow data : rows) {
            Row row = sheet.createRow(rowIndex++);
            row.setHeightInPoints(24);
            setCell(row, 0, data.name(), styles.body());
            setCell(row, 1, data.gender(), styles.body());
            setCell(row, 2, data.unit(), styles.body());
            setCell(row, 3, data.level(), styles.body());
            setBlankCell(row, 4, styles.weight());
            setBlankCell(row, 5, styles.weight());
            setBlankCell(row, 6, styles.body());
            setBlankCell(row, 7, styles.body());
            setCell(row, 8, data.memberCount(), styles.footer());
        }
        sheet.setColumnHidden(8, true);
        writeTeamFooter(workbook, sheet, rows, rowIndex, styles);
    }

    private Sheet createBaseSheet(XSSFWorkbook workbook, String sheetName,
                                  int[] columnWidths, int lastVisibleColumn) {
        Sheet sheet = workbook.createSheet(sheetName);
        sheet.setDisplayGridlines(false);
        sheet.setHorizontallyCenter(true);
        sheet.setRepeatingRows(CellRangeAddress.valueOf("1:3"));
        sheet.getPrintSetup().setPaperSize(PrintSetup.A4_PAPERSIZE);
        sheet.getPrintSetup().setLandscape(false);
        sheet.getPrintSetup().setFitWidth((short) 1);
        sheet.getPrintSetup().setFitHeight((short) 0);
        sheet.setFitToPage(true);
        sheet.getFooter().setCenter("第 &P 页，共 &N 页");
        sheet.setMargin(Sheet.LeftMargin, 0.31);
        sheet.setMargin(Sheet.RightMargin, 0.31);
        sheet.setMargin(Sheet.TopMargin, 0.28);
        sheet.setMargin(Sheet.BottomMargin, 0.63);

        for (int i = 0; i < columnWidths.length; i++) {
            sheet.setColumnWidth(i, columnWidths[i] * 256);
        }

        Row blankTop = sheet.createRow(0);
        blankTop.setHeightInPoints(15.6f);
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, lastVisibleColumn));
        return sheet;
    }

    private void writeTitleAndHeaders(Sheet sheet, String titleText, String[] headers,
                                      Styles styles, int lastVisibleColumn) {
        Row title = sheet.createRow(1);
        title.setHeightInPoints(18);
        Cell titleCell = title.createCell(0);
        titleCell.setCellValue(titleText);
        titleCell.setCellStyle(styles.title());
        sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, lastVisibleColumn));

        Row header = sheet.createRow(2);
        header.setHeightInPoints(34);
        for (int column = 0; column < headers.length; column++) {
            Cell cell = header.createCell(column);
            cell.setCellValue(headers[column]);
            cell.setCellStyle(styles.header());
        }
    }

    private void writeIndividualFooter(XSSFWorkbook workbook, Sheet sheet,
                                       List<WeighInRow> rows, int rowIndex, Styles styles) {
        int dataStartExcel = 4;
        int dataEndExcel = Math.max(dataStartExcel, rowIndex);
        int summaryRowIndex = rowIndex + 1;
        sheet.createRow(summaryRowIndex);
        mergeAndSet(sheet, summaryRowIndex, 0, 2,
                "称重运动员数：" + totalAthletes(rows), styles.footer());
        mergeAndSetFormula(sheet, summaryRowIndex, 3, 5,
                "\"合格人数：\"&SUMIF(H" + dataStartExcel + ":H" + dataEndExcel
                        + ",\"√\",J" + dataStartExcel + ":J" + dataEndExcel + ")",
                styles.footer());
        mergeAndSetFormula(sheet, summaryRowIndex, 6, 8,
                "\"不合格人数：\"&SUMIF(H" + dataStartExcel + ":H" + dataEndExcel
                        + ",\"×\",J" + dataStartExcel + ":J" + dataEndExcel + ")",
                styles.footer());

        int signatureRow = summaryRowIndex + 2;
        mergeAndSet(sheet, signatureRow, 0, 2, "称重裁判员签字：", styles.footer());
        mergeAndSet(sheet, signatureRow, 3, 5, "仲裁委员签字：", styles.footer());
        mergeAndSet(sheet, signatureRow, 6, 8, "参赛队代表签字：", styles.footer());
        writeNotesAndPrintArea(workbook, sheet, summaryRowIndex + 4, 8, styles);
    }

    private void writeTeamFooter(XSSFWorkbook workbook, Sheet sheet,
                                 List<WeighInRow> rows, int rowIndex, Styles styles) {
        int dataStartExcel = 4;
        int dataEndExcel = Math.max(dataStartExcel, rowIndex);
        int summaryRowIndex = rowIndex + 1;
        sheet.createRow(summaryRowIndex);
        mergeAndSet(sheet, summaryRowIndex, 0, 1,
                "称重运动员数：" + totalAthletes(rows), styles.footer());
        mergeAndSetFormula(sheet, summaryRowIndex, 2, 3,
                "\"合格人数：\"&SUMIF(G" + dataStartExcel + ":G" + dataEndExcel
                        + ",\"√\",I" + dataStartExcel + ":I" + dataEndExcel + ")",
                styles.footer());
        mergeAndSetFormula(sheet, summaryRowIndex, 4, 7,
                "\"不合格人数：\"&SUMIF(G" + dataStartExcel + ":G" + dataEndExcel
                        + ",\"×\",I" + dataStartExcel + ":I" + dataEndExcel + ")",
                styles.footer());

        int signatureRow = summaryRowIndex + 2;
        mergeAndSet(sheet, signatureRow, 0, 1, "称重裁判员签字：", styles.footer());
        mergeAndSet(sheet, signatureRow, 2, 3, "仲裁委员签字：", styles.footer());
        mergeAndSet(sheet, signatureRow, 4, 7, "参赛队代表签字：", styles.footer());
        writeNotesAndPrintArea(workbook, sheet, summaryRowIndex + 4, 7, styles);
    }

    private void writeNotesAndPrintArea(XSSFWorkbook workbook, Sheet sheet,
                                        int noteRow, int lastVisibleColumn, Styles styles) {
        setMergedText(sheet, noteRow, lastVisibleColumn,
                "注：体重合格在是否合格处画“√”，不合格者画“×”", styles.note());
        setMergedText(sheet, noteRow + 1, lastVisibleColumn, "称重须知：", styles.note());
        setMergedText(sheet, noteRow + 2, lastVisibleColumn,
                "    1、称重时男运动员着内裤；女运动员着内裤、胸罩；如运动员有要求可裸体称重；", styles.note());
        setMergedText(sheet, noteRow + 3, lastVisibleColumn,
                "    2、第一次称重不合格者，可在规定时间内有第二次称重的机会；", styles.note());
        setMergedText(sheet, noteRow + 4, lastVisibleColumn,
                "    3、称重原始单据交技术代表，复印件交编排记录组；", styles.note());
        setMergedText(sheet, noteRow + 5, lastVisibleColumn,
                "    4、称重体重精确到小数点后的百分位，以此为测量标准；", styles.note());
        setMergedText(sheet, noteRow + 6, lastVisibleColumn,
                "       如54Kg以下级 53.99、54.00为合格，54Kg以上级 54.01起为合格，53.99为不合格。",
                styles.note());

        int lastRow = noteRow + 6;
        workbook.setPrintArea(workbook.getSheetIndex(sheet), 0, lastVisibleColumn, 0, lastRow);
    }

    private int totalAthletes(List<WeighInRow> rows) {
        return rows.stream().mapToInt(WeighInRow::memberCount).sum();
    }

    private void mergeAndSet(Sheet sheet, int rowIndex, int firstColumn, int lastColumn,
                             String value, CellStyle style) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) {
            row = sheet.createRow(rowIndex);
        }
        Cell cell = row.createCell(firstColumn);
        cell.setCellValue(value);
        cell.setCellStyle(style);
        sheet.addMergedRegion(new CellRangeAddress(rowIndex, rowIndex, firstColumn, lastColumn));
    }

    private void mergeAndSetFormula(Sheet sheet, int rowIndex, int firstColumn, int lastColumn,
                                    String formula, CellStyle style) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) {
            row = sheet.createRow(rowIndex);
        }
        Cell cell = row.createCell(firstColumn);
        cell.setCellFormula(formula);
        cell.setCellStyle(style);
        sheet.addMergedRegion(new CellRangeAddress(rowIndex, rowIndex, firstColumn, lastColumn));
    }

    private Styles createStyles(Workbook workbook) {
        Font bodyFont = workbook.createFont();
        bodyFont.setFontName("黑体");
        bodyFont.setFontHeightInPoints((short) 8);

        Font titleFont = workbook.createFont();
        titleFont.setFontName("黑体");
        titleFont.setFontHeightInPoints((short) 12);
        titleFont.setBold(true);

        CellStyle title = workbook.createCellStyle();
        title.setFont(titleFont);
        title.setAlignment(HorizontalAlignment.CENTER);
        title.setVerticalAlignment(VerticalAlignment.CENTER);

        CellStyle header = borderedStyle(workbook, bodyFont);
        header.setAlignment(HorizontalAlignment.CENTER);
        header.setVerticalAlignment(VerticalAlignment.CENTER);
        header.setWrapText(true);
        header.setFillForegroundColor(IndexedColors.WHITE.getIndex());
        header.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        CellStyle body = borderedStyle(workbook, bodyFont);
        body.setAlignment(HorizontalAlignment.CENTER);
        body.setVerticalAlignment(VerticalAlignment.CENTER);

        CellStyle weight = workbook.createCellStyle();
        weight.cloneStyleFrom(body);
        weight.setDataFormat(workbook.createDataFormat().getFormat("0.00"));

        CellStyle footer = workbook.createCellStyle();
        footer.setFont(bodyFont);
        footer.setVerticalAlignment(VerticalAlignment.CENTER);

        CellStyle note = workbook.createCellStyle();
        note.setFont(bodyFont);
        note.setVerticalAlignment(VerticalAlignment.CENTER);

        return new Styles(title, header, body, weight, footer, note);
    }

    private CellStyle borderedStyle(Workbook workbook, Font font) {
        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        return style;
    }

    private void setCell(Row row, int column, String value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private void setBlankCell(Row row, int column, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setBlank();
        cell.setCellStyle(style);
    }

    private void setCell(Row row, int column, double value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private void setMergedText(Sheet sheet, int rowIndex, int lastVisibleColumn,
                               String value, CellStyle style) {
        Row row = sheet.createRow(rowIndex);
        Cell cell = row.createCell(0);
        cell.setCellValue(value);
        cell.setCellStyle(style);
        sheet.addMergedRegion(new CellRangeAddress(rowIndex, rowIndex, 0, lastVisibleColumn));
    }

    private String normalizeGender(String gender) {
        String text = defaultText(gender, "").trim().toLowerCase(Locale.ROOT);
        if ("男".equals(text) || "male".equals(text) || "m".equals(text)) {
            return "男";
        }
        if ("女".equals(text) || "female".equals(text) || "f".equals(text)) {
            return "女";
        }
        return null;
    }

    private String normalizeWeightSuffix(String suffix) {
        if (suffix == null || suffix.isBlank()) {
            return "";
        }
        return switch (suffix.trim()) {
            case "以上" -> "+";
            case "以下" -> "以下";
            default -> suffix.trim();
        };
    }

    private String normalizeKey(String value) {
        return defaultText(value, "")
                .toLowerCase(Locale.ROOT)
                .replace("公斤", "kg")
                .replaceAll("\\s+", "");
    }

    private String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    private String defaultText(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String safeFileName(String value) {
        String fileName = defaultText(value, "赛事").replaceAll("[\\\\/:*?\"<>|]", "_");
        return fileName.length() > 80 ? fileName.substring(0, 80) : fileName;
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private record Styles(CellStyle title, CellStyle header, CellStyle body,
                          CellStyle weight, CellStyle footer, CellStyle note) {
    }

    private record WeightInfo(double value, String suffix, String displayText) {
    }

    private record WeighInRow(String name, String gender, String unit,
                              String project, String group, String level,
                              double weightValue, String weightSuffix,
                              boolean team, int memberCount) {
    }
}
