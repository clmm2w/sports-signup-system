package com.example.signupbackend.sportsmeet;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Human-readable report of the same approved snapshot used by the interchange export. */
public final class MeetReviewExport {
    private MeetReviewExport() {}

    public static byte[] write(MeetService.View view) throws IOException {
        var roster = view.roster();
        roster.validate();
        Map<Long, String> units = new HashMap<>();
        view.units().forEach(unit -> units.put(unit.getId(), unit.getName()));
        var students = roster.students().stream().collect(Collectors.toMap(MeetRoster.Student::id, Function.identity()));
        var projects = roster.projects().stream().collect(Collectors.toMap(MeetRoster.Project::id, Function.identity()));
        var active = roster.activeStudents();
        Map<Long, Integer> unitOrder = new HashMap<>();
        for (int i = 0; i < roster.unitIds().size(); i++) unitOrder.put(roster.unitIds().get(i), i);
        var orderedStudents = roster.students().stream().filter(s -> active.contains(s.id()))
                .sorted(Comparator.comparingInt((MeetRoster.Student s) -> unitOrder.getOrDefault(s.unitId(), Integer.MAX_VALUE))
                        .thenComparing(MeetRoster.Student::studentNo)).toList();
        Map<String, List<String>> individual = new HashMap<>(), relay = new HashMap<>();
        roster.entries().forEach(e -> individual.computeIfAbsent(e.studentId(), k -> new ArrayList<>()).add(label(projects.get(e.projectId()))));
        roster.relays().forEach(team -> team.members().forEach(id ->
                relay.computeIfAbsent(id, k -> new ArrayList<>()).add(label(projects.get(team.projectId())))));
        String context = "名单版本：v" + view.revision() + "    导出时间："
                + ZonedDateTime.now(MeetService.ZONE).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + "（北京时间）";
        try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var report = new Report(book, view.event().getName(), context);
            var summary = report.sheet("学院汇总", "仅包含已通过学院的有效参赛报名。参赛人数按学生去重，个人报名按人次、接力按队统计。",
                    new int[]{8, 32, 14, 14, 14, 18, 16}, "序号", "学院", "参赛人数", "男生人数", "女生人数", "个人报名（人次）", "接力（队）");
            int index = 0;
            for (var unit : view.submissions().stream().filter(s -> "approved".equals(s.status()))
                    .sorted(Comparator.comparingInt((MeetService.Summary s) -> unitOrder.getOrDefault(s.unitId(), Integer.MAX_VALUE))).toList()) {
                var members = orderedStudents.stream().filter(s -> s.unitId().equals(unit.unitId())).toList();
                report.row(summary, ++index, unit.unitName(), members.size(), members.stream().filter(s -> "男".equals(s.gender())).count(),
                        members.stream().filter(s -> "女".equals(s.gender())).count(),
                        roster.entries().stream().filter(e -> students.get(e.studentId()).unitId().equals(unit.unitId())).count(),
                        roster.relays().stream().filter(t -> t.unitId().equals(unit.unitId())).count());
            }
            var total = report.row(summary, "", "合计", active.size(), orderedStudents.stream().filter(s -> "男".equals(s.gender())).count(),
                    orderedStudents.stream().filter(s -> "女".equals(s.gender())).count(), roster.entries().size(), roster.relays().size());
            for (var cell : total) cell.setCellStyle(cell.getCellType() == CellType.NUMERIC ? report.totalNumber : report.total);

            var details = report.sheet("学生报名明细", "每名参赛学生一行；仅参加接力的学生也包含在内。",
                    new int[]{8, 32, 14, 24, 10, 38, 38}, "序号", "学院", "姓名", "学号", "性别", "个人项目", "接力项目");
            index = 0;
            for (var student : orderedStudents) report.row(details, ++index, units.get(student.unitId()), student.name(), student.studentNo(),
                    student.gender(), String.join("\n", individual.getOrDefault(student.id(), List.of())), String.join("\n", relay.getOrDefault(student.id(), List.of())));

            var byProject = report.sheet("个人项目名单", "按项目、学院和学号排列；同一学生报名多个项目时分别列出。",
                    new int[]{8, 26, 32, 14, 24, 10}, "序号", "项目", "学院", "姓名", "学号", "性别");
            index = 0;
            for (var project : roster.projects()) {
                if (!"individual".equals(project.kind())) continue;
                var entered = roster.entries().stream().filter(e -> e.projectId().equals(project.id())).map(MeetRoster.Entry::studentId).collect(Collectors.toSet());
                for (var student : orderedStudents) if (entered.contains(student.id()))
                    report.row(byProject, ++index, label(project), units.get(student.unitId()), student.name(), student.studentNo(), student.gender());
            }

            var teams = report.sheet("接力队名单", "每支队伍一行；成员编号仅用于核对，不代表比赛棒次。成员单元格显示姓名及学号。",
                    new int[]{8, 26, 32, 24, 24, 24, 24}, "序号", "项目", "学院", "成员1", "成员2", "成员3", "成员4");
            index = 0;
            for (var project : roster.projects()) {
                for (var team : roster.relays().stream().filter(t -> t.projectId().equals(project.id()))
                        .sorted(Comparator.comparingInt(t -> unitOrder.getOrDefault(t.unitId(), Integer.MAX_VALUE))).toList()) {
                    var values = new ArrayList<Object>(List.of(++index, label(project), units.get(team.unitId())));
                    for (String id : team.members()) {
                        var student = students.get(id);
                        values.add(student.name() + "\n" + student.studentNo());
                    }
                    report.row(teams, values.toArray());
                }
            }
            report.finish();
            book.write(out);
            return out.toByteArray();
        }
    }

    private static String label(MeetRoster.Project project) { return project.gender() + "子" + project.name(); }

    private static final class Report {
        private final XSSFWorkbook book;
        private final String meetName, context;
        private final CellStyle title, note, header, body, stripe, number, stripeNumber, total, totalNumber;

        Report(XSSFWorkbook book, String meetName, String context) {
            this.book = book; this.meetName = meetName; this.context = context;
            body = style(false, 11, IndexedColors.DARK_BLUE, null);
            body.setWrapText(true);
            body.setDataFormat(book.createDataFormat().getFormat("@"));
            stripe = book.createCellStyle(); stripe.cloneStyleFrom(body);
            ((XSSFCellStyle) stripe).setFillForegroundColor(color(241, 245, 250)); stripe.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            number = book.createCellStyle(); number.cloneStyleFrom(body); number.setAlignment(HorizontalAlignment.RIGHT); number.setDataFormat(book.createDataFormat().getFormat("#,##0"));
            stripeNumber = book.createCellStyle(); stripeNumber.cloneStyleFrom(number);
            ((XSSFCellStyle) stripeNumber).setFillForegroundColor(color(241, 245, 250)); stripeNumber.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            title = style(true, 16, IndexedColors.DARK_BLUE, null);
            note = style(false, 10, IndexedColors.GREY_50_PERCENT, null);
            header = style(true, 11, IndexedColors.WHITE, IndexedColors.DARK_BLUE); header.setAlignment(HorizontalAlignment.CENTER);
            total = style(true, 11, IndexedColors.DARK_BLUE, IndexedColors.GREY_25_PERCENT);
            total.setDataFormat(body.getDataFormat());
            totalNumber = book.createCellStyle(); totalNumber.cloneStyleFrom(total);
            totalNumber.setDataFormat(number.getDataFormat()); totalNumber.setAlignment(HorizontalAlignment.RIGHT);
        }

        private CellStyle style(boolean bold, int size, IndexedColors color, IndexedColors fill) {
            var font = book.createFont(); font.setFontName("Arial"); font.setFontHeightInPoints((short) size); font.setBold(bold); font.setColor(color.getIndex());
            if (color == IndexedColors.DARK_BLUE) font.setColor(color(32, 54, 83));
            var style = book.createCellStyle(); style.setFont(font); style.setVerticalAlignment(VerticalAlignment.CENTER);
            if (fill != null) { style.setFillForegroundColor(fill == IndexedColors.DARK_BLUE ? color(36, 87, 167) : color(231, 237, 245)); style.setFillPattern(FillPatternType.SOLID_FOREGROUND); }
            return style;
        }

        private static XSSFColor color(int red, int green, int blue) {
            return new XSSFColor(new byte[]{(byte) red, (byte) green, (byte) blue}, null);
        }

        Sheet sheet(String name, String explanation, int[] widths, String... headers) {
            var sheet = book.createSheet(name); sheet.setDisplayGridlines(false);
            banner(sheet, 1, meetName + " · " + name, title, headers.length, 28);
            banner(sheet, 2, context, note, headers.length, 22);
            banner(sheet, 3, explanation, note, headers.length, 26);
            var row = sheet.createRow(4); row.setHeightInPoints(26);
            for (int i = 0; i < headers.length; i++) { var cell = row.createCell(i); cell.setCellValue(headers[i]); cell.setCellStyle(header); sheet.setColumnWidth(i, widths[i] * 256); }
            sheet.createFreezePane(2, 5);
            sheet.setRepeatingRows(new CellRangeAddress(0, 4, -1, -1));
            var print = sheet.getPrintSetup(); print.setLandscape(true); print.setPaperSize(PrintSetup.A4_PAPERSIZE); print.setFitWidth((short) 1); print.setFitHeight((short) 0);
            sheet.setFitToPage(true); sheet.setAutobreaks(true);
            sheet.getFooter().setRight("第 &P 页 / 共 &N 页");
            return sheet;
        }

        private void banner(Sheet sheet, int index, String text, CellStyle style, int columns, int height) {
            var row = sheet.createRow(index); row.setHeightInPoints(height);
            var cell = row.createCell(0); cell.setCellValue(text); cell.setCellStyle(style);
            sheet.addMergedRegion(new CellRangeAddress(index, index, 0, columns - 1));
        }

        Row row(Sheet sheet, Object... values) {
            var row = sheet.createRow(sheet.getLastRowNum() + 1);
            boolean alternate = row.getRowNum() % 2 == 0;
            int lines = 1;
            for (int i = 0; i < values.length; i++) {
                var cell = row.createCell(i);
                if (values[i] instanceof Number value) { cell.setCellValue(value.doubleValue()); cell.setCellStyle(alternate ? stripeNumber : number); }
                else {
                    String value = Objects.toString(values[i], ""); cell.setCellValue(value); cell.setCellStyle(alternate ? stripe : body);
                    int estimated = Math.max(1, sheet.getColumnWidth(i) / 256 - 2);
                    int wrappedLines = 0;
                    for (String line : value.split("\n", -1)) {
                        int width = line.codePoints().map(c -> c > 255 ? 2 : 1).sum();
                        wrappedLines += Math.max(1, (width + estimated - 1) / estimated);
                    }
                    lines = Math.max(lines, wrappedLines);
                }
            }
            row.setHeightInPoints(Math.min(409, Math.max(26, lines * 16 + 8)));
            return row;
        }

        void finish() {
            for (int i = 0; i < book.getNumberOfSheets(); i++) {
                var sheet = book.getSheetAt(i);
                int columns = sheet.getRow(4).getLastCellNum();
                if (sheet.getLastRowNum() > 4) sheet.setAutoFilter(new CellRangeAddress(4,
                        sheet.getLastRowNum() - (i == 0 ? 1 : 0), 0, columns - 1));
                book.setPrintArea(i, 0, columns - 1, 0, sheet.getLastRowNum());
            }
        }
    }
}
