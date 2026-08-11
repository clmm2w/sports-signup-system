package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.WeighInSheetExportService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WeighInSheetExportServiceImplTest {
    private static final Long EVENT_ID = 26L;

    @Mock
    private EventService eventService;

    @Mock
    private SignupService signupService;

    @InjectMocks
    private WeighInSheetExportServiceImpl service;

    private Event event;

    @BeforeEach
    void setUp() {
        event = new Event();
        event.setId(EVENT_ID);
        event.setName("2026/测试跆拳道公开赛");
        when(eventService.findById(EVENT_ID)).thenReturn(event);
    }

    @Test
    void generatesTemplateWithGroupedTeamMembersTwoWeighInsAndAlignedFooter() throws Exception {
        SignupFullInfoVO approved = signup("approved", "测试代表队");
        approved.getAthletes().add(individual(101L, "张三", "男", "跆拳道竞技(个人)", "甲组", "28 KG"));
        approved.getAthletes().add(individual(101L, "张三", "男", "跆拳道竞技(个人)", "甲组", "28kg"));
        approved.getAthletes().add(individual(101L, "张三", "男", "跆拳道竞技(个人)", "甲组", "30kg+"));
        approved.getAthletes().add(individual(102L, "不称重", "男", "跆拳道品势(个人)", "甲组", "太极一章"));
        approved.getAthletes().add(individual(103L, "品势误配公斤级", "女", "跆拳道品势(个人)", "甲组", "28kg"));

        SignupFullInfoVO.AthleteInfoVO team = individual(
                null, "测试团体", "团体", "混双", "混双团竞C1组", ""
        );
        team.setMembers(List.of(
                member(202L, "韩梅梅", "女"),
                member(201L, "李雷", "男")
        ));
        approved.getAthletes().add(team);

        SignupFullInfoVO.AthleteInfoVO poomsaeTeam = individual(
                null, "品势团体", "团体", "跆拳道品势(团体)", "少儿乙组", "太极2章"
        );
        poomsaeTeam.setMembers(List.of(
                member(211L, "品势甲", "男"),
                member(212L, "品势乙", "女")
        ));
        approved.getAthletes().add(poomsaeTeam);

        SignupFullInfoVO pending = signup("pending", "待审核代表队");
        pending.getAthletes().add(individual(301L, "待审核", "男", "拳击", "成年组", "55kg"));
        when(signupService.getFullInfosByEventId(EVENT_ID)).thenReturn(List.of(approved, pending));

        WeighInSheetExportService.ExportFile export = service.generate(EVENT_ID);

        assertEquals("2026_测试跆拳道公开赛_称重表.xlsx", export.filename());
        assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", export.contentType());
        assertTrue(export.content().length > 0);

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(export.content()))) {
            assertEquals(List.of("男子", "女子", "多人"), List.of(
                    workbook.getSheetAt(0).getSheetName(),
                    workbook.getSheetAt(1).getSheetName(),
                    workbook.getSheetAt(2).getSheetName()
            ));
            Sheet men = workbook.getSheet("男子");
            Sheet women = workbook.getSheet("女子");
            Sheet teams = workbook.getSheet("多人");
            assertEquals("男子 称重表", men.getRow(1).getCell(0).getStringCellValue());
            assertEquals("第一次称重(Kg)", men.getRow(2).getCell(5).getStringCellValue());
            assertEquals("第二次称重(Kg)", men.getRow(2).getCell(6).getStringCellValue());
            assertEquals("是否合格", men.getRow(2).getCell(7).getStringCellValue());
            assertEquals(9, men.getRow(2).getLastCellNum());
            assertEquals(2, countDataRows(men));
            assertEquals(0, countDataRows(women));
            assertTrue(findDataRow(men, "张三", "跆拳道竞技(个人)甲组男28kg"));
            assertTrue(findDataRow(men, "张三", "跆拳道竞技(个人)甲组男30kg+"));
            assertEquals("姓名", teams.getRow(2).getCell(0).getStringCellValue());
            assertEquals("（男）第一次称重(Kg)", teams.getRow(2).getCell(4).getStringCellValue());
            assertEquals("（女）第二次称重(Kg)", teams.getRow(2).getCell(5).getStringCellValue());
            assertEquals("韩梅梅、李雷", teams.getRow(3).getCell(0).getStringCellValue());
            assertEquals("男、女", teams.getRow(3).getCell(1).getStringCellValue());
            assertEquals("混双团竞C1组", teams.getRow(3).getCell(3).getStringCellValue());
            assertFalse(findTeamName(teams, "品势甲、品势乙"));
            assertFalse(findName(men, "韩梅梅"));
            assertFalse(findName(women, "韩梅梅"));
            assertFalse(findName(men, "李雷"));
            assertFalse(findName(women, "李雷"));
            assertFalse(findName(men, "不称重"));
            assertFalse(findName(women, "品势误配公斤级"));
            assertFalse(findName(men, "待审核"));

            Row firstDataRow = men.getRow(3);
            assertEquals("", firstDataRow.getCell(5).getStringCellValue());
            assertEquals("0.00", firstDataRow.getCell(5).getCellStyle().getDataFormatString());

            Row summary = findRowStartingWith(men, "称重运动员数：");
            assertNotNull(summary);
            assertEquals("称重运动员数：2", summary.getCell(0).getStringCellValue());
            assertEquals(CellType.FORMULA, summary.getCell(3).getCellType());
            assertEquals("\"合格人数：\"&SUMIF(H4:H5,\"√\",J4:J5)",
                    summary.getCell(3).getCellFormula());
            assertEquals("\"不合格人数：\"&SUMIF(H4:H5,\"×\",J4:J5)",
                    summary.getCell(6).getCellFormula());
            Row teamSummary = findRowStartingWith(teams, "称重运动员数：");
            assertEquals("称重运动员数：2", teamSummary.getCell(0).getStringCellValue());
            assertEquals("\"合格人数：\"&SUMIF(G4:G4,\"√\",I4:I4)",
                    teamSummary.getCell(2).getCellFormula());
            assertTrue(men.isColumnHidden(9));
            assertTrue(teams.isColumnHidden(8));
            assertEquals("称重裁判员签字：", men.getRow(summary.getRowNum() + 2).getCell(0).getStringCellValue());
            assertEquals("仲裁委员签字：", men.getRow(summary.getRowNum() + 2).getCell(3).getStringCellValue());
            assertEquals("参赛队代表签字：", men.getRow(summary.getRowNum() + 2).getCell(6).getStringCellValue());
            assertTrue(hasMergedRegion(men, summary.getRowNum(), 0, 2));
            assertTrue(hasMergedRegion(men, summary.getRowNum() + 2, 6, 8));
            List<String> expectedNotes = List.of(
                    "注：体重合格在是否合格处画“√”，不合格者画“×”",
                    "称重须知：",
                    "    1、称重时男运动员着内裤；女运动员着内裤、胸罩；如运动员有要求可裸体称重；",
                    "    2、第一次称重不合格者，可在规定时间内有第二次称重的机会；",
                    "    3、称重原始单据交技术代表，复印件交编排记录组；",
                    "    4、称重体重精确到小数点后的百分位，以此为测量标准；",
                    "       如54Kg以下级 53.99、54.00为合格，54Kg以上级 54.01起为合格，53.99为不合格。"
            );
            for (int i = 0; i < expectedNotes.size(); i++) {
                assertEquals(expectedNotes.get(i),
                        men.getRow(summary.getRowNum() + 4 + i).getCell(0).getStringCellValue());
            }

            assertEquals(PrintSetup.A4_PAPERSIZE, men.getPrintSetup().getPaperSize());
            assertFalse(men.getPrintSetup().getLandscape());
            assertEquals("第 &P 页，共 &N 页", men.getFooter().getCenter());
            assertEquals("1:3", men.getRepeatingRows().formatAsString());
            assertNotNull(workbook.getPrintArea(workbook.getSheetIndex(men)));
        }
    }

    @Test
    void recognizesKgCaseSpacingChineseAndPlusSuffix() throws Exception {
        SignupFullInfoVO approved = signup("approved", "测试队");
        approved.getAthletes().add(individual(1L, "甲", "男", "拳击", "A组", "28kg"));
        approved.getAthletes().add(individual(2L, "乙", "男", "拳击", "A组", "29 KG"));
        approved.getAthletes().add(individual(3L, "丙", "男", "柔道", "B组", "30公斤"));
        approved.getAthletes().add(individual(4L, "丁", "男", "柔道", "B组", "31Kg+"));
        approved.getAthletes().add(individual(5L, "戊", "女", "柔道", "C组32公斤以上", ""));
        when(signupService.getFullInfosByEventId(EVENT_ID)).thenReturn(List.of(approved));

        WeighInSheetExportService.ExportFile export = service.generate(EVENT_ID);
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(export.content()))) {
            Sheet men = workbook.getSheet("男子");
            assertEquals(4, countDataRows(men));
            assertTrue(findLevel(men, "拳击A组男28kg"));
            assertTrue(findLevel(men, "拳击A组男29kg"));
            assertTrue(findLevel(men, "柔道B组男30kg"));
            assertTrue(findLevel(men, "柔道B组男31kg+"));
            assertTrue(findLevel(workbook.getSheet("女子"), "柔道C组32kg+女"));
        }
    }

    @Test
    void rejectsEligibleAthleteWithUnknownGender() {
        SignupFullInfoVO approved = signup("approved", "测试队");
        approved.getAthletes().add(individual(1L, "性别缺失", "", "拳击", "A组", "60kg"));
        when(signupService.getFullInfosByEventId(EVENT_ID)).thenReturn(List.of(approved));

        WeighInSheetExportService.InvalidDataException error = assertThrows(
                WeighInSheetExportService.InvalidDataException.class,
                () -> service.generate(EVENT_ID)
        );
        assertTrue(error.getMessage().contains("性别未填写"));
    }

    @Test
    void rejectsExportWhenNoEligibleApprovedAthletesExist() {
        SignupFullInfoVO approved = signup("approved", "测试队");
        approved.getAthletes().add(individual(1L, "品势选手", "女", "跆拳道品势", "A组", "太极一章"));
        when(signupService.getFullInfosByEventId(EVENT_ID)).thenReturn(List.of(approved));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.generate(EVENT_ID)
        );
        assertEquals("该赛事暂无可导出的称重运动员", error.getMessage());
    }

    private SignupFullInfoVO signup(String status, String unitName) {
        SignupFullInfoVO signup = new SignupFullInfoVO();
        signup.setStatus(status);
        signup.setUnitName(unitName);
        signup.setAthletes(new ArrayList<>());
        return signup;
    }

    private SignupFullInfoVO.AthleteInfoVO individual(Long id, String name, String gender,
                                                       String project, String group, String level) {
        SignupFullInfoVO.AthleteInfoVO entry = new SignupFullInfoVO.AthleteInfoVO();
        entry.setId(id);
        entry.setName(name);
        entry.setGender(gender);
        entry.setContestName(project);
        entry.setGroupName(group);
        entry.setLevel(level);
        return entry;
    }

    private ParticipantMemberInfo member(Long id, String name, String gender) {
        ParticipantMemberInfo member = new ParticipantMemberInfo();
        member.setAthleteId(id);
        member.setName(name);
        member.setGender(gender);
        return member;
    }

    private int countDataRows(Sheet sheet) {
        int count = 0;
        for (int rowIndex = 3; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (row == null || row.getCell(0) == null) {
                continue;
            }
            if (row.getCell(0).getCellType() == CellType.NUMERIC) {
                count++;
            }
        }
        return count;
    }

    private boolean findDataRow(Sheet sheet, String name, String level) {
        for (int rowIndex = 3; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (row != null && text(row.getCell(1)).equals(name) && text(row.getCell(4)).equals(level)) {
                return true;
            }
        }
        return false;
    }

    private boolean findName(Sheet sheet, String name) {
        for (Row row : sheet) {
            if (text(row.getCell(1)).equals(name)) {
                return true;
            }
        }
        return false;
    }

    private boolean findTeamName(Sheet sheet, String name) {
        for (Row row : sheet) {
            if (text(row.getCell(0)).equals(name)) {
                return true;
            }
        }
        return false;
    }

    private boolean findLevel(Sheet sheet, String level) {
        for (Row row : sheet) {
            if (text(row.getCell(4)).equals(level)) {
                return true;
            }
        }
        return false;
    }

    private Row findRowStartingWith(Sheet sheet, String firstCellText) {
        for (Row row : sheet) {
            if (text(row.getCell(0)).startsWith(firstCellText)) {
                return row;
            }
        }
        return null;
    }

    private boolean hasMergedRegion(Sheet sheet, int row, int firstColumn, int lastColumn) {
        return sheet.getMergedRegions().stream().anyMatch(region ->
                region.getFirstRow() == row
                        && region.getLastRow() == row
                        && region.getFirstColumn() == firstColumn
                        && region.getLastColumn() == lastColumn
        );
    }

    private String text(Cell cell) {
        return cell == null || cell.getCellType() != CellType.STRING ? "" : cell.getStringCellValue();
    }
}
