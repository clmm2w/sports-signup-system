package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiChatRequest.EligibilitySelection;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.EventRegulationDocumentService.Document;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Assessment;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Entry;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Profile;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Quota;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Request;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Status;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Subject;
import com.example.signupbackend.service.MiniappAiEligibilityQuestion.Missing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MiniappAiEligibilityServiceTest {
    private final EventService events = mock(EventService.class);
    private final ContestMapper contests = mock(ContestMapper.class);
    private final ContestGroupMapper groups = mock(ContestGroupMapper.class);
    private final ContestGroupItemMapper items = mock(ContestGroupItemMapper.class);
    private final EventRegulationDocumentService documents = mock(EventRegulationDocumentService.class);
    private final MiniappAiEligibilityBusinessService business = mock(MiniappAiEligibilityBusinessService.class);
    private final MiniappAiEligibilityService service = new MiniappAiEligibilityService(events, contests, groups, items,
            documents, new MiniappAiRegulationEvidence(), business);
    private final Event event = new Event();
    private final ContestGroup group = new ContestGroup();
    private final User admin = new User();
    private final Profile athlete = new Profile(51L, "张三", LocalDate.of(2012, 9, 17), "男", null);

    @BeforeEach
    void fixture() {
        event.setId(10L);
        event.setName("本市公开赛");
        event.setAuditStatus("approved");
        event.setRegulationObjectKey("event-regulations/10/current.pdf");
        event.setRegulationFileName("竞赛规程.pdf");
        event.setRegulationUploadedAt(LocalDateTime.of(2026, 12, 1, 8, 30));
        when(events.findById(10L)).thenReturn(event);
        Contest project = new Contest();
        project.setId(20L);
        project.setEventId(10L);
        project.setName("品势");
        when(contests.findByEventId(10L)).thenReturn(List.of(project));
        group.setId(30L);
        group.setEventId(10L);
        group.setContestId(20L);
        group.setName("少年组");
        group.setYears("2012-01-01 至 2015-12-31");
        when(groups.findByEventId(10L)).thenReturn(List.of(group));
        ContestGroupItem item = new ContestGroupItem();
        item.setId(40L);
        item.setEventId(10L);
        item.setContestId(20L);
        item.setContestGroupId(30L);
        item.setItemName("初级");
        item.setSignupType("individual");
        item.setGenderScope("male");
        when(items.findByContestGroupIds(List.of(30L))).thenReturn(List.of(item));
        when(documents.load(event)).thenReturn(regulation("少年组：出生日期在2012年1月1日至2015年12月31日（含首尾）。"));
        admin.setId(9L);
        admin.setEnabled(1);
        admin.setRole("user");
        admin.setUserType("unit_admin");
        admin.setUnitId(15L);
    }

    @Test
    void checksCurrentRegulationAndScopedProfileEntriesAndQuotaTogether() {
        when(business.assess(eq(event), eq(admin), any())).thenReturn(facts(Status.VERIFIED, "", 3));

        var answer = service.answer(10L, admin, "张三能报品势少年组男子个人初级吗？", null);

        assertTrue(answer.privateContent());
        assertTrue(answer.answer().contains("第 2 页"));
        assertTrue(answer.answer().contains("2012年1月1日"));
        assertTrue(answer.answer().contains("竞技 · 少年组 · 甲级 · 待审核"));
        assertTrue(answer.answer().contains("单位级别名额剩余 3"));
        assertTrue(answer.answer().contains("目前核对的年龄、报名条件和名额均符合"));
        assertFalse(answer.answer().contains("2012-09-17"));
        verify(business).assess(event, admin, new Request(List.of(new Subject(null, "张三", false)),
                20L, 30L, "初级", "individual", "male", null));
    }

    @Test
    void keepsAnAuthorizedAthleteIdForAClarificationAndRechecksTheProfile() {
        when(business.assess(eq(event), eq(admin), any()))
                .thenReturn(facts(Status.NEEDS_INPUT, "请补充项目和组别。", 3), facts(Status.INELIGIBLE, "名额已满。", 0));

        var first = service.answer(10L, admin, "张三能报名吗？", null);
        assertEquals(Missing.GROUP, first.pending().missing());
        assertEquals(List.of(51L), first.pending().athleteIds());
        assertTrue(MiniappAiEligibilityQuestion.continues("少年组", first.pending().missing()));
        var next = service.answer(10L, admin, "少年组", first.pending());

        verify(business).assess(event, admin, new Request(List.of(new Subject(51L, null, false)),
                20L, 30L, "初级", "individual", "male", null));
        assertTrue(next.answer().contains("名额已满"));
        assertFalse(next.answer().contains("名额均符合"));
    }

    @Test
    void editorSelectionUsesIdsOnlyThroughTheAuthorizedBusinessCheck() {
        when(business.assess(eq(event), eq(admin), any())).thenReturn(facts(Status.VERIFIED, "", 3));
        var selection = new EligibilitySelection(List.of(51L), 20L, 30L, "初级", "individual", 1);

        assertTrue(service.answer(10L, admin, "为什么选不了这个组别？", null, selection).privateContent());
        verify(business).assess(event, admin, new Request(List.of(new Subject(51L, null, false)),
                20L, 30L, "初级", "individual", "male", null, 1));
    }

    @Test
    void publicAgeChecksUseTheDocumentWithoutReadingUnitDataAndAskForAFinerDate() {
        assertTrue(service.answer(10L, null, "孩子2012年9月出生，能报少年组吗？", null).answer().contains("符合这条年龄条件"));
        group.setYears("2012-09-15 至 2015-12-31");
        when(documents.load(event)).thenReturn(regulation("少年组：出生日期在2012年9月15日至2015年12月31日（含首尾）。"));
        var unclear = service.answer(10L, null, "2012年9月出生能报少年组吗？", null);
        assertTrue(unclear.answer().contains("补充具体出生日期"));
        assertFalse(unclear.privateContent());
        assertTrue(service.answer(10L, null, "张三能报少年组吗？", null).answer().contains("单位管理员账号"));
        verifyNoInteractions(business);
    }

    @Test
    void rejectsStaleEvidenceAndDoesNotClaimEligibilityWhenRulesAndConfigurationDisagree() {
        when(business.assess(eq(event), eq(admin), any())).thenReturn(facts(Status.VERIFIED, "", 3));
        group.setYears("2013-01-01 至 2015-12-31");
        var conflict = service.answer(10L, admin, "张三能报少年组吗？", null);
        assertTrue(conflict.answer().contains("报名配置不一致"));
        assertFalse(conflict.answer().contains("名额均符合"));

        event.setRegulationObjectKey("event-regulations/10/replaced.pdf");
        var stale = service.answer(10L, admin, "张三能报少年组吗？", null);
        assertTrue(stale.answer().contains("重新查询当前版本"));
        assertFalse(stale.answer().contains("2012年"));
    }

    @Test
    void stopsTheOverallVerdictWhenTheRegulationHasAnUnverifiedAdditionalCondition() {
        when(business.assess(eq(event), eq(admin), any())).thenReturn(facts(Status.VERIFIED, "", 3));
        when(documents.load(event)).thenReturn(regulation("少年组：出生日期在2012年1月1日至2015年12月31日（含首尾）。\n"
                + "参赛运动员须具有本地户籍。"));

        var result = service.answer(10L, admin, "张三能报少年组吗？", null);

        assertTrue(result.answer().contains("符合规程中的年龄条件"));
        assertTrue(result.answer().contains("须具有本地户籍"));
        assertTrue(result.answer().contains("无法确认完整报名资格"));
        assertFalse(result.answer().contains("名额均符合"));
    }

    private Assessment facts(Status status, String reason, int remaining) {
        return new Assessment(status, reason, List.of(athlete),
                List.of(new Entry(51L, "竞技", "少年组", "甲级", "individual", "pending")),
                List.of(new Quota("单位级别名额", 4, 4 - remaining, remaining)));
    }

    private Document regulation(String clause) {
        return new Document(event.getId(), EventRegulationDocumentService.versionFor(event), event.getRegulationFileName(),
                event.getRegulationUploadedAt(), EventRegulationDocumentService.Status.AVAILABLE,
                List.of(new Block(2, "第 2 页", "项目：品势\n" + clause)));
    }
}
