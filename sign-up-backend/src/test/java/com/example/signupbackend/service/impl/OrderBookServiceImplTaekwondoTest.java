package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.OrderBookService;
import com.example.signupbackend.service.SignupService;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderBookServiceImplTaekwondoTest {
    private static final Long EVENT_ID = 11L;
    private static final String FULL_UNIT_NAME = "杭州市完整名称跆拳道代表队";

    @Mock
    private EventService eventService;
    @Mock
    private SignupService signupService;
    @Mock
    private ContestMapper contestMapper;
    @InjectMocks
    private OrderBookServiceImpl service;

    private Event event;
    private List<Contest> contests;
    private SignupFullInfoVO signup;

    @BeforeEach
    void setUp() {
        event = new Event();
        event.setId(EVENT_ID);
        event.setName("2026年测试跆拳道公开赛");
        event.setDate(LocalDate.of(2026, 7, 24));
        event.setGameStart(LocalDateTime.of(2026, 7, 24, 9, 0));
        event.setGameEnd(LocalDateTime.of(2026, 7, 25, 17, 0));
        event.setLocation("测试体育馆");

        contests = new ArrayList<>();
        signup = new SignupFullInfoVO();
        signup.setId(100L);
        signup.setEventId(EVENT_ID);
        signup.setUnitName(FULL_UNIT_NAME);
        signup.setStatus("approved");
        signup.setLeaders(List.of(person(1L, "领队甲", "leader")));
        signup.setHeadCoaches(List.of(person(2L, "教练甲", "coach")));
        signup.setStaff(List.of(person(3L, "工作人员甲", "staff")));
        signup.setAthletes(new ArrayList<>());

        addProject(0, "跆拳道品势(PK)", "individual", "儿童组", "太极1章", 1);
        addProject(1, "跆拳道竞技(个人)", "individual", "D组", "28 KG", 1);
        addProject(8, "跆拳道品势(个人)", "individual", "儿童组", "太极3章", 1);
        addProject(9, "跆拳道竞技(团体)", "team", "A组", "55kg", 3);
        addProject(10, "混双", "mixed", "儿童组", "太极二章", 2);
        addProject(11, "跆拳道品势(团体)", "team", "儿童组", "太极四章", 3);
        addProject(12, "跆拳道击破", "individual", "儿童组", "手刀", 1);
        addProject(13, "跆拳道幼儿体适能", "individual", "幼儿组", "障碍跑", 1);
        addProject(14, "跆拳道舞", "team", "公开组", "自选", 4);
        addProject(15, "电子竞速", "individual", "儿童组", "横踢", 1);
        signup.getAthletes().stream()
                .filter(entry -> List.of(1, 8, 15).contains(entry.getProjectCode()))
                .forEach(entry -> {
                    entry.setId(777L);
                    entry.setName("多项运动员");
                    entry.setGender("男");
                    entry.setBirthdate(LocalDate.of(2016, 4, 11));
                });
        signup.getAthletes().stream()
                .filter(entry -> Integer.valueOf(15).equals(entry.getProjectCode()))
                .findFirst()
                .ifPresent(signup.getAthletes()::add);

        when(eventService.findById(EVENT_ID)).thenReturn(event);
        when(contestMapper.findByEventId(EVENT_ID)).thenReturn(contests);
        when(signupService.getFullInfosByEventId(EVENT_ID)).thenReturn(List.of(signup));
    }

    @Test
    void docxUsesSeparateSectionsDynamicRosterColumnsAndThreeNameUnitPairs() throws Exception {
        OrderBookService.ExportFile export = service.generateOrderBook(EVENT_ID, "docx");
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(export.content()))) {
            String text = document.getParagraphs().stream()
                    .map(paragraph -> paragraph.getText() + "\n")
                    .reduce("", String::concat)
                    + document.getTables().stream()
                    .map(XWPFTable::getText)
                    .reduce("", (left, right) -> left + "\n" + right);

            assertTrue(text.contains("竞技分组表"));
            assertTrue(text.contains("团体竞技分组表"));
            assertTrue(text.contains("品势PK分组表"));
            assertTrue(text.contains("个品分组表"));
            assertTrue(text.contains("混双、团品分组表"));
            assertTrue(text.contains("击破分组表"));
            assertTrue(text.contains("电子竞速分组表"));
            assertTrue(text.contains("幼儿体适能分组表"));
            assertTrue(text.contains("跆拳道舞分组表"));
            assertFalse(text.contains("各项目分组表"));
            assertFalse(text.contains("（续）"));
            assertTrue(text.contains("个人竞技男D组28kg"));
            assertTrue(text.contains("品势男儿童组太极三章"));
            assertTrue(text.contains(FULL_UNIT_NAME));

            XWPFTable roster = document.getTables().stream()
                    .filter(table -> table.getRows().stream()
                            .anyMatch(row -> row.getTableCells().stream()
                                    .anyMatch(cell -> "电子竞速".equals(cell.getText()))))
                    .findFirst()
                    .orElseThrow();
            assertEquals(16, roster.getRow(1).getTableCells().size());
            assertTrue(isRepeatHeader(roster.getRow(0)));
            assertTrue(isRepeatHeader(roster.getRow(1)));
            assertTrue(roster.getRows().stream().skip(2).allMatch(this::isCantSplit));

            List<XWPFTable> groupTables = document.getTables().stream()
                    .filter(table -> table.getRow(0) != null
                            && table.getRow(0).getTableCells().size() == 8
                            && "级别".equals(table.getRow(0).getCell(0).getText()))
                    .toList();
            assertEquals(9, groupTables.size());
            assertTrue(groupTables.stream().allMatch(table -> isRepeatHeader(table.getRow(0))));
            assertTrue(groupTables.stream()
                    .flatMap(table -> table.getRows().stream().skip(1))
                    .allMatch(this::isCantSplit));
            assertEquals(
                    List.of("级别", "人数", "姓名", "单位", "姓名", "单位", "姓名", "单位"),
                    groupTables.stream()
                            .map(table -> table.getRow(0).getTableCells().stream()
                                    .map(cell -> cell.getText())
                                    .toList())
                            .filter(headers -> "人数".equals(headers.get(1)))
                            .findFirst()
                            .orElseThrow()
            );
            List<String> multiProjectRows = roster.getRows().stream()
                    .map(row -> row.getTableCells().stream()
                            .map(cell -> cell.getText())
                            .reduce("", (left, right) -> left + "|" + right))
                    .filter(row -> row.contains("多项运动员"))
                    .filter(row -> row.contains("个人竞技"))
                    .toList();
            assertEquals(1, multiProjectRows.size());
            assertTrue(multiProjectRows.get(0).contains("D组"));
            assertTrue(multiProjectRows.get(0).contains("太极三章"));
            assertTrue(multiProjectRows.get(0).contains("横踢"));
            assertTrue(document.getTables().stream()
                    .flatMap(table -> table.getRows().stream())
                    .anyMatch(row -> row.getTableCells().size() >= 2
                            && row.getCell(0).getText().contains("电子竞速男儿童组横踢")
                            && "1人".equals(row.getCell(1).getText())
                            && "多项运动员".equals(row.getCell(2).getText())
                            && FULL_UNIT_NAME.equals(row.getCell(3).getText())));
            assertTrue(document.getTables().stream()
                    .flatMap(table -> table.getRows().stream())
                    .anyMatch(row -> row.getTableCells().size() >= 2
                            && row.getCell(0).getText().contains("混双儿童组太极二章")
                            && "1队".equals(row.getCell(1).getText())
                            && row.getCell(2).getText().contains("成员10-1、成员10-2")
                            && FULL_UNIT_NAME.equals(row.getCell(3).getText())));
            assertTrue(groupTables.stream().anyMatch(table ->
                    table.getText().contains("混双儿童组太极二章")
                            && table.getText().contains("团品男儿童组太极四章")));
            assertTrue(text.contains("成员10-1、成员10-2"));
            assertTrue(text.contains("成员11-1、成员11-2、成员11-3"));
        }
    }

    @Test
    void pdfUsesTheSameSectionsAndKeepsElectronicSpeed() throws Exception {
        OrderBookService.ExportFile export = service.generateOrderBook(EVENT_ID, "pdf");
        PdfReader reader = new PdfReader(export.content());
        try {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            StringBuilder text = new StringBuilder();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                text.append(extractor.getTextFromPage(page));
            }
            assertTrue(text.toString().contains("电子竞速分组表"));
            assertTrue(text.toString().contains("横踢"));
            assertTrue(text.toString().contains(FULL_UNIT_NAME));
            assertFalse(text.toString().contains("各项目分组表"));
            assertFalse(text.toString().contains("（续）"));
        } finally {
            reader.close();
        }
    }

    private boolean isRepeatHeader(XWPFTableRow row) {
        return row.getCtRow().isSetTrPr()
                && row.getCtRow().getTrPr().sizeOfTblHeaderArray() > 0;
    }

    private boolean isCantSplit(XWPFTableRow row) {
        return row.getCtRow().isSetTrPr()
                && row.getCtRow().getTrPr().sizeOfCantSplitArray() > 0;
    }

    private void addProject(
            int code,
            String name,
            String signupType,
            String group,
            String level,
            int memberCount
    ) {
        Contest contest = new Contest();
        contest.setId((long) code + 1);
        contest.setEventId(EVENT_ID);
        contest.setProjectCode(code);
        contest.setName(name);
        contests.add(contest);

        SignupFullInfoVO.AthleteInfoVO entry = new SignupFullInfoVO.AthleteInfoVO();
        entry.setId(1000L + code);
        entry.setParticipantId(2000L + code);
        entry.setProjectCode(code);
        entry.setContestName(name);
        entry.setSignupType(signupType);
        entry.setGroupName(group);
        entry.setLevel(level);
        entry.setParticipantName(name + "测试队");
        entry.setParticipantNumber("P" + code);
        entry.setName("运动员" + code);
        entry.setGender("男");
        entry.setBirthdate(LocalDate.of(2016, 4, Math.min(code + 1, 28)));
        if (memberCount > 1) {
            List<ParticipantMemberInfo> members = new ArrayList<>();
            for (int i = 0; i < memberCount; i++) {
                ParticipantMemberInfo member = new ParticipantMemberInfo();
                member.setAthleteId(10000L + code * 10L + i);
                member.setName("成员" + code + "-" + (i + 1));
                member.setGender(i % 2 == 0 ? "男" : "女");
                member.setBirthdate(LocalDate.of(2016, 4, i + 1));
                member.setMemberOrder(i + 1);
                members.add(member);
            }
            entry.setMembers(members);
        }
        signup.getAthletes().add(entry);
    }

    private SignupFullInfoVO.CoachInfoVO person(Long id, String name, String role) {
        SignupFullInfoVO.CoachInfoVO person = new SignupFullInfoVO.CoachInfoVO();
        person.setId(id);
        person.setName(name);
        person.setRole(role);
        return person;
    }
}
