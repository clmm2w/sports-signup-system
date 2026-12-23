package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.SignupService;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderBookServiceImplBingdaoTest {
    private static final long EVENT_ID = 21L;
    private static final String INDIVIDUAL_CONTEST = "兵道个人赛";
    private static final String TEAM_CONTEST = "兵道团体赛";

    @Mock
    private EventService eventService;
    @Mock
    private SignupService signupService;
    @Mock
    private ContestMapper contestMapper;
    @InjectMocks
    private OrderBookServiceImpl service;

    @BeforeEach
    void setUp() {
        Event event = new Event();
        event.setId(EVENT_ID);
        event.setName("青少年公开赛");
        event.setDate(LocalDate.of(2026, 10, 18));
        event.setLocation("测试体育馆");
        when(eventService.findById(EVENT_ID)).thenReturn(event);
    }

    @Test
    void wordUsesPortraitLayoutWithBingdaoRosterColumnsAndCounts() throws Exception {
        configureBingdaoEvent();

        byte[] content = service.generateOrderBook(EVENT_ID, "docx").content();
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(content))) {
            var pageSize = document.getDocument().getBody().getSectPr().getPgSz();
            assertEquals("11906", pageSize.getW().toString());
            assertEquals("16838", pageSize.getH().toString());
            assertTrue(document.getHeaderList().stream().anyMatch(header -> header.getText().contains("测试体育馆")));
            assertFalse(document.getFooterList().isEmpty());

            var roster = document.getTables().get(0);
            assertEquals(List.of("序", "职务", "姓名", "性别", "出生年月", INDIVIDUAL_CONTEST, TEAM_CONTEST),
                    cells(roster.getRow(1)));
            assertTrue(roster.getRows().stream().map(this::cells).anyMatch(row ->
                    row.size() == 7 && row.get(2).equals("个人选手甲") && row.get(5).equals("甲组40kg")));
            assertTrue(roster.getRows().stream().map(this::cells).anyMatch(row ->
                    row.size() == 7 && row.get(2).equals("团体选手甲") && row.get(6).equals("甲组")));

            var headings = document.getParagraphs().stream().map(paragraph -> paragraph.getText()).toList();
            assertTrue(headings.contains(INDIVIDUAL_CONTEST + "分组表"));
            assertTrue(headings.contains(TEAM_CONTEST + "分组表"));
            var groupRows = document.getTables().stream()
                    .flatMap(table -> table.getRows().stream())
                    .map(this::cells)
                    .filter(row -> row.size() == 8)
                    .toList();
            assertTrue(groupRows.stream().anyMatch(row -> row.get(0).equals("兵道个人赛男甲组40kg")
                    && row.get(1).equals("1人") && row.get(2).equals("个人选手甲")));
            var teamRows = groupRows.stream().filter(row -> row.get(0).equals("兵道团体赛男甲组")).toList();
            assertEquals(1, teamRows.size());
            var teamRow = teamRows.get(0);
            assertEquals("1队", teamRow.get(1));
            assertTrue(teamRow.get(2).contains("团体选手甲、团体选手乙"));
        }
    }

    @Test
    void pdfUsesPortraitLayoutAndIncludesBothBingdaoSections() throws Exception {
        configureBingdaoEvent();

        PdfReader reader = new PdfReader(service.generateOrderBook(EVENT_ID, "pdf").content());
        try {
            var page = reader.getPageSizeWithRotation(1);
            assertTrue(page.getHeight() > page.getWidth());
            String text = pdfText(reader);
            assertTrue(text.contains("测试体育馆"));
            assertTrue(text.contains(INDIVIDUAL_CONTEST + "分组表"));
            assertTrue(text.contains(TEAM_CONTEST + "分组表"));
            assertTrue(text.contains("个人选手甲"));
            assertTrue(text.contains("团体选手甲"));
            assertTrue(text.contains("团体选手乙"));
        } finally {
            reader.close();
        }
    }

    @Test
    void eventWithBingdaoAndAnOrdinaryContestUsesGenericLayoutWithBothEntries() throws Exception {
        configureEvent(List.of(contest(16, INDIVIDUAL_CONTEST), contest(4, "拳击竞技")), List.of(
                individualEntry(16, INDIVIDUAL_CONTEST, "个人选手甲"),
                individualEntry(4, "拳击竞技", "拳击选手甲")
        ));

        PdfReader reader = new PdfReader(service.generateOrderBook(EVENT_ID, "pdf").content());
        try {
            var page = reader.getPageSizeWithRotation(1);
            assertTrue(page.getWidth() > page.getHeight());
            String text = pdfText(reader);
            assertTrue(text.contains("个人竞技分组表"));
            assertTrue(text.contains("拳击竞技"));
            assertTrue(text.contains("个人选手甲"));
            assertTrue(text.contains("拳击选手甲"));
        } finally {
            reader.close();
        }
    }

    @Test
    void bingdaoAndTaekwondoShareTheLayoutWithSeparateSections() throws Exception {
        String taekwondo = "跆拳道竞技(个人)";
        configureEvent(List.of(contest(16, INDIVIDUAL_CONTEST), contest(1, taekwondo)), List.of(
                individualEntry(16, INDIVIDUAL_CONTEST, "个人选手甲"),
                individualEntry(1, taekwondo, "跆拳道选手甲")
        ));

        byte[] content = service.generateOrderBook(EVENT_ID, "docx").content();
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(content))) {
            var headings = document.getParagraphs().stream().map(paragraph -> paragraph.getText()).toList();
            assertTrue(headings.contains(INDIVIDUAL_CONTEST + "分组表"));
            assertTrue(headings.contains("竞技分组表"));
        }
    }

    @Test
    void recognizesLegacyBingdaoContestWithoutProjectCode() throws Exception {
        configureEvent(List.of(contest(null, INDIVIDUAL_CONTEST)),
                List.of(individualEntry(null, INDIVIDUAL_CONTEST, "个人选手甲")));

        byte[] content = service.generateOrderBook(EVENT_ID, "docx").content();
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(content))) {
            assertTrue(document.getParagraphs().stream()
                    .anyMatch(paragraph -> paragraph.getText().equals(INDIVIDUAL_CONTEST + "分组表")));
        }
    }

    private void configureBingdaoEvent() {
        var team = individualEntry(17, TEAM_CONTEST, "团体选手甲");
        team.setSignupType("team");
        team.setParticipantName("测试团体");
        team.setLevel("团体赛");
        team.setMembers(List.of(member(171L, "团体选手甲", 1), member(172L, "团体选手乙", 2)));
        configureEvent(List.of(contest(16, INDIVIDUAL_CONTEST), contest(17, TEAM_CONTEST)),
                List.of(individualEntry(16, INDIVIDUAL_CONTEST, "个人选手甲"), team));
    }

    private void configureEvent(List<Contest> contests, List<SignupFullInfoVO.AthleteInfoVO> entries) {
        SignupFullInfoVO signup = new SignupFullInfoVO();
        signup.setId(100L);
        signup.setUnitName("测试代表队");
        signup.setStatus("approved");
        signup.setAthletes(entries);
        when(contestMapper.findByEventId(EVENT_ID)).thenReturn(contests);
        when(signupService.getFullInfosByEventId(EVENT_ID)).thenReturn(List.of(signup));
    }

    private Contest contest(Integer code, String name) {
        Contest contest = new Contest();
        contest.setEventId(EVENT_ID);
        contest.setProjectCode(code);
        contest.setName(name);
        return contest;
    }

    private SignupFullInfoVO.AthleteInfoVO individualEntry(Integer code, String contestName, String name) {
        SignupFullInfoVO.AthleteInfoVO entry = new SignupFullInfoVO.AthleteInfoVO();
        long id = code == null ? 110L : 100L + code;
        entry.setId(id);
        entry.setParticipantId(id);
        entry.setName(name);
        entry.setGender("男");
        entry.setBirthdate(LocalDate.of(2015, 7, 20));
        entry.setProjectCode(code);
        entry.setContestName(contestName);
        entry.setSignupType("individual");
        entry.setGroupName("甲组");
        entry.setLevel("40公斤");
        return entry;
    }

    private ParticipantMemberInfo member(long id, String name, int order) {
        ParticipantMemberInfo member = new ParticipantMemberInfo();
        member.setAthleteId(id);
        member.setName(name);
        member.setGender("男");
        member.setBirthdate(LocalDate.of(2015, 8, order));
        member.setMemberOrder(order);
        return member;
    }

    private List<String> cells(XWPFTableRow row) {
        return row.getTableCells().stream().map(XWPFTableCell::getText).toList();
    }

    private String pdfText(PdfReader reader) throws Exception {
        PdfTextExtractor extractor = new PdfTextExtractor(reader);
        StringBuilder result = new StringBuilder();
        for (int page = 1; page <= reader.getNumberOfPages(); page++) {
            result.append(extractor.getTextFromPage(page)).append('\n');
        }
        return result.toString();
    }
}
