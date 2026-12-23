package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.MiniappAiChatRequest;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupAmendment.Summary;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MiniappAiGuidanceServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T03:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime CHINA_NOW = LocalDateTime.of(2026, 12, 6, 11, 0);

    private final EventService events = mock(EventService.class);
    private final SignupService signups = mock(SignupService.class);
    private final SignupMapper signupMapper = mock(SignupMapper.class);
    private final EventUnitParticipationMapper participations = mock(EventUnitParticipationMapper.class);
    private final UnitMapper units = mock(UnitMapper.class);
    private final MiniappAiGuidanceService service = new MiniappAiGuidanceService(events, signups, signupMapper, participations, units, CLOCK);

    private final User user = new User();
    private final Event event = new Event();

    @BeforeEach
    void setup() {
        user.setId(1L);
        user.setRole("user");
        user.setEnabled(1);
        user.setUserType("unit_admin");
        user.setUnitId(12L);
        Unit unit = new Unit();
        unit.setId(12L);
        when(units.findById(12L)).thenReturn(unit);

        event.setId(25L);
        event.setAuditStatus("approved");
        event.setRegistrationMode("STANDARD");
        event.setStatus("open");
        event.setSignupStart(CHINA_NOW.minusHours(5));
        event.setSignupEnd(CHINA_NOW.plusHours(5));
        when(events.findById(25L)).thenReturn(event);
    }

    @Test
    void foreignRecordDoesNotResolveItsEventOrStatus() {
        Signup otherUnit = signup(100L, "rejected");
        otherUnit.setUnitId(13L);
        otherUnit.setRejectReason("私人审核原因");
        when(signupMapper.findById(100L)).thenReturn(otherUnit);

        var result = service.build(request("RECORD", 100L), user, "为什么驳回？");

        assertThat(result.direct()).isTrue();
        assertThat(result.answer()).contains("无法查看该报名记录").doesNotContain("私人审核原因", "已驳回");
        assertThat(result.modelContext()).isEmpty();
        assertThat(result.actions()).containsExactly(new Action("RECORDS", null, null));
        verifyNoInteractions(events, signups, participations);
    }

    @Test
    void hiddenEventDoesNotReturnAnyUnitState() {
        event.setAuditStatus("pending");
        var result = service.build(request("EVENT", null), user, "报名进度？");

        assertThat(result.answer()).contains("暂不可查看");
        assertThat(result.actions()).containsExactly(new Action("EVENTS", null, null));
        verifyNoInteractions(signupMapper, signups, participations);
    }

    @Test
    void approvedRecordRequiresOpenWindowAndConfirmedParticipationToEdit() {
        when(signupMapper.findByEventIdAndUnitId(25L, 12L)).thenReturn(signup(100L, "approved"));
        event.setStatus("closed");

        assertThat(service.build(request("EVENT", null), user, "已提交的报名还能修改吗？").answer())
                .contains("暂不能进入报名表");
        event.setStatus("open");
        assertThat(service.build(request("EVENT", null), user, "已提交的报名还能修改吗？").answer())
                .contains("尚未确认参赛");
        confirmParticipation();
        var result = service.build(request("EVENT", null), user, "已提交的报名还能修改吗？");
        assertThat(result.answer()).contains("保留原名单和状态", "进入待审核");
        assertThat(result.actions()).containsExactly(new Action("RECORD", 25L, 100L));
    }

    @Test
    void historicalRecordRemainsViewOnlyEvenWhenCurrentRecordCanBeEdited() {
        when(signupMapper.findById(99L)).thenReturn(signup(99L, "approved"));
        when(signupMapper.findByEventIdAndUnitId(25L, 12L)).thenReturn(signup(100L, "rejected"));
        confirmParticipation();

        var result = service.build(request("EDITOR", 99L), user, "还能改吗？");

        assertThat(result.answer()).contains("历史报名", "已通过").doesNotContain("已驳回");
        assertThat(result.actions()).containsExactly(new Action("RECORD", 25L, 99L), new Action("RECORDS", null, null));
    }

    @Test
    void historicalRecordDoesNotInterceptGeneralRosterHelp() {
        when(signupMapper.findById(99L)).thenReturn(signup(99L, "approved"));

        var result = service.build(request("RECORD", 99L), user, "怎么批量导入运动员？");

        assertThat(result.answer()).contains("从会话里选择文件").doesNotContain("已通过");
        assertThat(result.actions()).containsExactly(new Action("ROSTER", null, null));
    }

    @Test
    void approvedRegistrationAndAmendmentDraftCanCoexist() {
        when(signupMapper.findByEventIdAndUnitId(25L, 12L)).thenReturn(signup(100L, "approved"));
        when(signups.getDraftSummaries(25L, user)).thenReturn(List.of(new Summary(25L, "amendment", 100L, 2L, null, false)));

        var result = service.build(request("EVENT", null), user, "这场赛事的报名进度怎样？");

        assertThat(result.answer()).contains("已通过", "已有修改草稿", "提交后才会替换原名单");
        assertThat(result.modelContext()).isEmpty();
    }

    @Test
    void participationConfirmationDoesNotCountAsSubmittingRegistration() {
        confirmParticipation();
        assertThat(service.build(request("EVENT", null), user, "已经确认参赛，算报名成功了吗？").answer())
                .contains("已确认参赛，尚未正式提交报名", "提交审核");

        when(signupMapper.findByEventIdAndUnitId(25L, 12L)).thenReturn(signup(100L, "pending"));
        var result = service.build(request("EVENT", null), user, "已经确认参赛，算报名成功了吗？");
        assertThat(result.answer()).contains("已确认参赛，报名状态为“待审核”");
        assertThat(result.actions()).containsExactly(new Action("RECORD", 25L, 100L));
    }

    @Test
    void rejectedReasonStaysInOwnedRecordEvenAfterDeadline() {
        Signup rejected = signup(100L, "rejected");
        rejected.setRejectReason("陈姓运动员的资料待补充");
        when(signupMapper.findById(100L)).thenReturn(rejected);
        when(signupMapper.findByEventIdAndUnitId(25L, 12L)).thenReturn(rejected);
        event.setSignupEnd(CHINA_NOW.minusHours(1));

        var result = service.build(request("RECORD", 100L), user, "报名驳回后怎么修改？");

        assertThat(result.answer()).contains("已驳回", "查看审核原因", "报名已截止").doesNotContain("陈姓");
        assertThat(result.actions()).containsExactly(new Action("RECORD", 25L, 100L));
        assertThat(result.modelContext()).isEmpty();
    }

    @Test
    void sportsMeetUsesDedicatedFlowWithoutLegacyQueries() {
        event.setRegistrationMode("SPORTS_MEET");

        var result = service.build(request("EVENT", null), user, "怎么报名？");

        assertThat(result.direct()).isTrue();
        assertThat(result.answer()).contains("常规赛事", "运动会").doesNotContain("确认参赛");
        assertThat(result.actions()).containsExactly(new Action("EVENTS", null, null));
        verifyNoInteractions(signupMapper, signups, participations);
    }

    @Test
    void athleteInUnitCannotReadItsRegistrationEvenWithFakedEditorContext() {
        user.setUserType("athlete");
        MiniappAiChatRequest request = request("EDITOR", null);
        request.setIssue("ROSTER_EMPTY");
        request.setStep(3);

        var result = service.build(request, user, "本单位报名审核了吗？");

        assertThat(result.answer()).contains("单位管理员统一报名");
        assertThat(result.actions()).isEmpty();
        verifyNoInteractions(signupMapper, signups, participations);
    }

    @Test
    void editorIssueHasADedicatedAnswerAndUnknownQuestionStaysConservative() {
        confirmParticipation();
        MiniappAiChatRequest request = request("EDITOR", null);
        request.setStep(3);
        request.setIssue("ROSTER_EMPTY");
        var result = service.build(request, user, "报名时找不到人员怎么办？");
        assertThat(result.answer()).contains("运动员名册");
        assertThat(result.actions()).containsExactly(new Action("ROSTER", null, null));
        assertThat(result.direct()).isTrue();

        request.setIssue(null);
        var fallback = service.build(request, user, "帮我写一个故事");
        assertThat(fallback.modelContext()).isNull();
        assertThat(fallback.direct()).isFalse();
    }

    @Test
    void submitQuestionUsesTheEditorIssueWithoutOverridingAnUnrelatedQuestion() {
        confirmParticipation();
        MiniappAiChatRequest request = request("EDITOR", null);
        request.setStep(5);
        request.setIssue("DRAFT_CONFLICT");

        var conflict = service.build(request, user, "为什么不能提交审核？");
        assertThat(conflict.answer()).contains("加载最新名单", "备份");

        request.setIssue("SUBMIT_UNKNOWN");
        var unknown = service.build(request, user, "为什么不能提交审核？");
        assertThat(unknown.answer()).contains("核对状态和名单", "回原报名页按提示重试");

        var importAnswer = service.build(request, user, "怎么批量导入运动员？");
        assertThat(importAnswer.answer()).contains("从会话里选择文件");
        assertThat(importAnswer.actions()).containsExactly(new Action("ROSTER", null, null));

        event.setSignupEnd(CHINA_NOW.minusHours(1));
        assertThat(service.build(request, user, "为什么不能提交审核？").answer()).contains("报名已截止");
        assertThat(service.build(request, user, "提交时断网，怎么确认有没有报上？").answer())
                .contains("当前暂不能重新提交").doesNotContain("回原报名页按提示重试");
    }

    @Test
    void rosterNavigationDistinguishesTheRequestedKindOfRoster() {
        confirmParticipation();
        MiniappAiChatRequest request = request("EDITOR", null);
        request.setStep(2);
        request.setIssue("ROSTER_EMPTY");

        assertThat(service.build(request, user, "报名时找不到人员怎么办？").actions())
                .containsExactly(new Action("STAFF_ROSTER", null, null));
        assertThat(service.build(request, user, "怎么批量导入运动员？").actions())
                .containsExactly(new Action("ROSTER", null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"我已经提交审核了吗？", "这个参赛项目的报名审核到哪了？", "现在审核了没？", "提交结果是什么？"})
    void lifecycleQuestionsTakePriorityOverEditorHowToKeywords(String question) {
        when(signupMapper.findByEventIdAndUnitId(25L, 12L)).thenReturn(signup(100L, "pending"));
        var request = request("EDITOR", null);
        request.setStep(5);
        request.setIssue("REVIEW_INVALID");

        var result = service.build(request, user, question);

        assertThat(result.direct()).isTrue();
        assertThat(result.answer()).contains("待审核").doesNotContain("去修改", "年龄", "回原报名页按提示重试");
        assertThat(result.actions()).containsExactly(new Action("RECORD", 25L, 100L));
    }

    @Test
    void cancellationAndWithdrawalAreSeparateOperations() {
        confirmParticipation();
        var request = request("EVENT", null);
        assertThat(service.build(request, user, "怎么取消确认参赛？").answer())
                .contains("点“取消参赛”", "重新确认参赛");

        when(signupMapper.findByEventIdAndUnitId(25L, 12L)).thenReturn(signup(100L, "approved"));
        assertThat(service.build(request, user, "怎么取消参赛？").answer())
                .contains("先核对报名记录").doesNotContain("点“取消参赛”");
        assertThat(service.build(request, user, "怎么撤回已通过的报名？").answer()).contains("撤回会移出正式名单");

        when(signupMapper.findByEventIdAndUnitId(25L, 12L)).thenReturn(signup(100L, "withdrawn"));
        assertThat(service.build(request, user, "撤回后怎么重报？").answer())
                .contains("已撤回", "重新提交").doesNotContain("没有可撤回");
    }

    @Test
    void editingAndRetryRespectAnUnconfirmedRegistration() {
        var request = request("EDITOR", null);
        request.setStep(5);
        request.setIssue("REVIEW_INVALID");

        var blocked = service.build(request, user, "为什么不能提交审核？");
        assertThat(blocked.answer()).contains("尚未确认参赛").doesNotContain("修正后回到本页");
        assertThat(blocked.actions()).containsExactly(new Action("EVENT_SIGNUP", 25L, null));

        var uncertain = service.build(request, user, "提交时断网，怎么确认有没有报上？");
        assertThat(uncertain.answer()).contains("暂未查到本单位的正式报名记录", "核对状态和名单", "当前暂不能重新提交")
                .doesNotContain("按提示重试");
    }

    @Test
    void editorWithoutAnOriginalRecordUsesTheLatestSubmissionToAvoidDuplicateEntry() {
        confirmParticipation();
        when(signupMapper.findByEventIdAndUnitId(25L, 12L)).thenReturn(signup(100L, "pending"));
        var request = request("EDITOR", null);
        request.setStep(5);
        request.setIssue("REVIEW_INVALID");

        var result = service.build(request, user, "为什么不能提交审核？");
        assertThat(result.answer()).contains("已有“待审核”的报名", "核对已提交的名单");
        assertThat(result.actions()).containsExactly(new Action("RECORD", 25L, 100L));

        event.setSignupEnd(CHINA_NOW.minusSeconds(1));
        assertThat(service.build(request, user, "为什么不能提交审核？").answer())
                .contains("报名已截止").doesNotContain("继续修改");
    }

    @Test
    void personalRegistrationQuestionDoesNotAskAnAdminToSwitchUnits() {
        var result = service.build(request("EVENT", null), user, "个人能报名吗？");
        assertThat(result.answer()).contains("由单位管理员统一报名", "个人项目").doesNotContain("切换单位");
        verifyNoInteractions(signupMapper, signups, participations);
    }

    @Test
    void deadlineUsesChinaTimeAndRemainsEditableAtTheExactEnd() {
        confirmParticipation();
        event.setSignupStart(CHINA_NOW.minusMinutes(15));
        event.setSignupEnd(CHINA_NOW);
        var request = request("EVENT", null);

        assertThat(service.build(request, user, "我还能不能报？").answer()).contains("开始报名");
        assertThat(service.build(request, user, "报名截止后还能修改吗？").answer()).contains("小程序关闭报名修改");

        event.setSignupEnd(CHINA_NOW.minusSeconds(1));
        assertThat(service.build(request, user, "我还能不能报？").answer()).contains("报名已截止");
    }

    @Test
    void ordinaryStepHelpIsDirectAndExplicitStepFormattingCanUsePresentation() {
        confirmParticipation();
        var request = request("EDITOR", null);
        request.setStep(3);

        var direct = service.build(request, user, "下一步怎么操作？");
        assertThat(direct.direct()).isTrue();
        assertThat(direct.modelContext()).isEmpty();

        var formatted = service.build(request, user, "这一页请一步一步说");
        assertThat(formatted.direct()).isFalse();
        assertThat(formatted.modelContext()).contains("运动员名册");
        assertThat(service.build(request, user, "请列出步骤，怎么选项目？").modelContext()).contains("个人、混双或团体");

        request.setIssue("DRAFT_CONFLICT");
        assertThat(service.build(request, user, "批量导入请详细说").answer()).contains("从会话里选择文件");
    }

    @Test
    void contactGuidanceFindsTheOfficialPageWithoutRepeatingStoredDetails() {
        event.setContact("联系人及号码");
        var result = service.build(request("EVENT", null), user, "怎么联系主办方？");
        assertThat(result.answer()).contains("赛事信息", "公示的联系方式").doesNotContain("联系人及号码");
        assertThat(result.modelContext()).isEmpty();
        verifyNoInteractions(signupMapper, signups, participations);
    }

    private MiniappAiChatRequest request(String scene, Long signupId) {
        MiniappAiChatRequest request = new MiniappAiChatRequest();
        request.setEventId(25L);
        request.setScene(scene);
        request.setSignupId(signupId);
        return request;
    }

    private Signup signup(Long id, String status) {
        Signup signup = new Signup();
        signup.setId(id);
        signup.setEventId(25L);
        signup.setUnitId(12L);
        signup.setStatus(status);
        return signup;
    }

    private void confirmParticipation() {
        EventUnitParticipation participation = new EventUnitParticipation();
        participation.setStatus("confirmed");
        when(participations.findByEventAndUnit(25L, 12L)).thenReturn(participation);
    }
}
