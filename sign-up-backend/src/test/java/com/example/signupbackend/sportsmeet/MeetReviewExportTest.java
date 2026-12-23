package com.example.signupbackend.sportsmeet;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.Unit;
import org.apache.poi.ss.usermodel.*;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MeetReviewExportTest {
    static MeetService.View fixture() {
        var base = MeetRoster.university();
        var students = List.of(
                new MeetRoster.Student("a", "张三", "男", "000123", 10L),
                new MeetRoster.Student("b", "李四", "男", "000124", 10L),
                new MeetRoster.Student("c", "王五", "男", "000125", 10L),
                new MeetRoster.Student("d", "赵六", "男", "000126", 10L),
                new MeetRoster.Student("e", "未报项目", "女", "000127", 10L),
                new MeetRoster.Student("f", "=文本姓名", "女", "000128", 20L));
        var roster = new MeetRoster(base.config(), List.of(10L, 20L), base.projects(), students,
                List.of(new MeetRoster.Entry("a", "M-100M"), new MeetRoster.Entry("a", "M-200M"), new MeetRoster.Entry("f", "F-100M")),
                List.of(new MeetRoster.Relay("team", 10L, "M-4X100", List.of("a", "b", "c", "d"))));
        var unit = new Unit(); unit.setId(10L); unit.setName("信息工程学院");
        var other = new Unit(); other.setId(20L); other.setName("文学与新闻传播学院");
        var excluded = new Unit(); excluded.setId(30L); excluded.setName("尚未通过学院");
        var event = new Event(); event.setName("大学秋季运动会");
        return new MeetService.View(event, 8, 1, "source", roster, List.of(unit, other, excluded), false, true, true,
                null, "", 0, "", List.of(
                new MeetService.Summary(10L, unit.getName(), "approved", 1, 5, 4, 2, 1, ""),
                new MeetService.Summary(20L, other.getName(), "approved", 1, 1, 1, 1, 0, ""),
                new MeetService.Summary(30L, excluded.getName(), "pending", 1, 1, 1, 1, 0, "")),
                MeetService.ZONE.getId(), base.projects());
    }

    @Test void allSheetsFollowConfiguredCollegeOrderInsteadOfNameOrInputOrder() throws Exception {
        var v = fixture();
        var base = v.roster();
        var students = new java.util.ArrayList<>(base.students());
        for (int i = 0; i < 4; i++) students.add(new MeetRoster.Student("x" + i, "成员" + i, "男", "900" + i, 20L));
        var entries = new java.util.ArrayList<>(base.entries());
        entries.add(new MeetRoster.Entry("x0", "M-100M"));
        var relays = new java.util.ArrayList<>(base.relays());
        relays.add(new MeetRoster.Relay("other-team", 20L, "M-4X100", List.of("x0", "x1", "x2", "x3")));
        var roster = new MeetRoster(base.config(), List.of(20L, 10L), base.projects(), students, entries, relays);
        var reordered = new MeetService.View(v.event(), v.revision(), v.configRevision(), v.sourceId(), roster,
                v.units(), v.locked(), v.started(), v.manager(), v.selectedUnitId(), v.status(), v.unitRevision(),
                v.reason(), v.submissions(), v.timeZone(), v.templateProjects());
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(MeetReviewExport.write(reordered)))) {
            String first = "文学与新闻传播学院", second = "信息工程学院";
            assertEquals(first, book.getSheetAt(0).getRow(5).getCell(1).getStringCellValue());
            assertEquals(second, book.getSheetAt(0).getRow(6).getCell(1).getStringCellValue());
            assertEquals(first, book.getSheetAt(1).getRow(5).getCell(1).getStringCellValue());
            assertEquals("000128", book.getSheetAt(1).getRow(5).getCell(3).getStringCellValue());
            for (int sheet : List.of(2, 3)) {
                assertEquals(first, book.getSheetAt(sheet).getRow(5).getCell(2).getStringCellValue());
                assertEquals(second, book.getSheetAt(sheet).getRow(6).getCell(2).getStringCellValue());
            }
        }
    }

    @Test void readableReportJoinsNamesCountsPeopleOnceAndKeepsRelayOnlyStudents() throws Exception {
        byte[] data = MeetReviewExport.write(fixture());
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(data))) {
            assertEquals(List.of("学院汇总", "学生报名明细", "个人项目名单", "接力队名单"),
                    java.util.stream.IntStream.range(0, book.getNumberOfSheets()).mapToObj(book::getSheetName).toList());
            var summary = book.getSheetAt(0);
            assertEquals(7, summary.getLastRowNum()); // two approved colleges and a total
            assertEquals(5, summary.getRow(7).getCell(2).getNumericCellValue());
            assertEquals(4, summary.getRow(7).getCell(3).getNumericCellValue());
            assertEquals(1, summary.getRow(7).getCell(4).getNumericCellValue());
            assertEquals(3, summary.getRow(7).getCell(5).getNumericCellValue());
            assertEquals(1, summary.getRow(7).getCell(6).getNumericCellValue());
            var details = book.getSheetAt(1);
            assertEquals(9, details.getLastRowNum());
            assertEquals("000123", details.getRow(5).getCell(3).getStringCellValue());
            assertEquals(CellType.STRING, details.getRow(5).getCell(3).getCellType());
            assertEquals("男子100米\n男子200米", details.getRow(5).getCell(5).getStringCellValue());
            assertEquals("", details.getRow(6).getCell(5).getStringCellValue());
            assertEquals("男子4×100米接力", details.getRow(6).getCell(6).getStringCellValue());
            assertEquals("=文本姓名", details.getRow(9).getCell(2).getStringCellValue());
            assertEquals(CellType.STRING, details.getRow(9).getCell(2).getCellType());
            var projects = book.getSheetAt(2);
            assertEquals(7, projects.getLastRowNum());
            assertEquals("男子100米", projects.getRow(5).getCell(1).getStringCellValue());
            assertEquals("张三", projects.getRow(5).getCell(3).getStringCellValue());
            var teams = book.getSheetAt(3);
            assertEquals("张三\n000123", teams.getRow(5).getCell(3).getStringCellValue());
            assertEquals("赵六\n000126", teams.getRow(5).getCell(6).getStringCellValue());
            assertTrue(teams.getRow(3).getCell(0).getStringCellValue().contains("不代表比赛棒次"));
            for (var sheet : book) {
                assertFalse(sheet.isDisplayGridlines());
                assertEquals(5, sheet.getPaneInformation().getHorizontalSplitPosition());
                assertTrue(sheet.getPrintSetup().getLandscape());
                assertEquals(1, sheet.getPrintSetup().getFitWidth());
                assertEquals(0, sheet.getPrintSetup().getFitHeight());
                assertNotNull(sheet.getRepeatingRows());
                assertTrue(sheet.getRow(2).getCell(0).getStringCellValue().contains("v8"));
            }
        }
        String output = System.getProperty("sports.review.fixture");
        if (output != null) Files.write(Path.of(output), data);
    }
}
