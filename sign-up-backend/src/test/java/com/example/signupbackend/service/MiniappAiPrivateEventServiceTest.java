package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.sportsmeet.MeetService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MiniappAiPrivateEventServiceTest {
    private final EventService events = mock(EventService.class);
    private final UnitMapper units = mock(UnitMapper.class);
    private final SignupMapper signups = mock(SignupMapper.class);
    private final EventUnitParticipationMapper participations = mock(EventUnitParticipationMapper.class);
    private final ContestMapper contests = mock(ContestMapper.class);
    private final ContestGroupMapper groups = mock(ContestGroupMapper.class);
    private final ContestGroupItemMapper items = mock(ContestGroupItemMapper.class);
    private final MeetService meets = mock(MeetService.class);
    private final MiniappAiPrivateEventService service = new MiniappAiPrivateEventService(
            events, units, signups, participations, contests, groups, items, meets, new AiSensitiveDataService(),
            Clock.fixed(Instant.parse("2026-12-07T04:00:00Z"), MeetService.ZONE));

    @Test
    void returnsOnlyTheCurrentUnitsRejectedReasonAndRedactsNumbers() {
        User user = unitAdmin();
        when(events.findById(7L)).thenReturn(event(7L, "STANDARD"));
        when(signups.findByEventIdAndUnitId(7L, 31L))
                .thenReturn(signup(81L, 7L, 31L, "rejected", "请补齐证明。手机号 13800138000，证件号: A123456789"));

        var reply = service.rejection(7L, null, user);

        assertTrue(reply.answer().contains("请补齐证明"));
        assertTrue(reply.answer().contains("已驳回"));
        assertFalse(reply.answer().contains("13800138000"));
        assertFalse(reply.answer().contains("A123456789"));
        assertEquals(List.of(new Action("RECORD", 7L, 81L)), reply.actions());
    }

    @Test
    void rejectsForeignAndMismatchedRecordsBeforeLookingUpTheirEvent() {
        User user = unitAdmin();
        when(signups.findById(81L)).thenReturn(signup(81L, 7L, 44L, "rejected", "外单位意见"));
        when(signups.findById(82L)).thenReturn(signup(82L, 9L, 31L, "rejected", "外赛事意见"));

        var foreign = service.rejection(7L, 81L, user);
        var mismatched = service.rejection(7L, 82L, user);

        assertEquals(foreign, mismatched);
        assertEquals(List.of(new Action("RECORDS", null, null)), foreign.actions());
        assertFalse(foreign.answer().contains("外单位"));
        verifyNoInteractions(events, meets);
    }

    @Test
    void doesNotExposeAStaleReasonOnAPendingRecord() {
        User user = unitAdmin();
        when(events.findById(7L)).thenReturn(event(7L, "STANDARD"));
        when(signups.findByEventIdAndUnitId(7L, 31L))
                .thenReturn(signup(81L, 7L, 31L, "pending", "上一轮意见"));

        var reply = service.rejection(7L, null, user);

        assertTrue(reply.answer().contains("待审核"));
        assertFalse(reply.answer().contains("上一轮意见"));
    }

    @Test
    void checksRoleBeforeUsingPrivateSignupLookups() {
        User athlete = new User();
        athlete.setRole("user");
        athlete.setUserType("athlete");
        athlete.setEnabled(1);
        athlete.setUnitId(31L);

        assertTrue(service.rejection(7L, 81L, athlete).answer().contains("管理员"));
        assertTrue(service.sportsMeetStatus(7L, athlete).answer().contains("管理员"));
        assertTrue(service.eligibility(7L, athlete, "为什么选不了少年组？").answer().contains("管理员"));
        verifyNoInteractions(units, events, signups, participations, meets);
    }

    @Test
    void readsSportsMeetStatusFromTheSignedInUnitsSummaries() {
        User user = unitAdmin();
        when(events.findById(7L)).thenReturn(event(7L, MeetService.MODE));
        when(meets.mySubmissions(user)).thenReturn(List.of(
                Map.of("eventId", 9L, "status", "rejected", "reason", "其他赛事的原因"),
                Map.of("eventId", 7L, "status", "rejected", "reason", "缺少运动员资料")));

        var reply = service.sportsMeetStatus(7L, user);

        assertTrue(reply.answer().contains("缺少运动员资料"));
        assertFalse(reply.answer().contains("其他赛事"));
        assertEquals(List.of(new Action("SPORTS_MEET_RECORD", 7L, null)), reply.actions());
        verifyNoInteractions(signups);
    }

    @Test
    void guidesSportsMeetWithdrawalUsingTheCurrentStatusAndRegistrationWindow() {
        User user = unitAdmin();
        Event event = event(7L, MeetService.MODE);
        when(events.findById(7L)).thenReturn(event);
        when(meets.mySubmissions(user)).thenReturn(List.of(Map.of("eventId", 7L, "status", "approved")));

        var open = service.sportsMeetWorkflow(7L, user, "运动会报名可以撤回吗？");
        assertTrue(open.answer().contains("已填名单会保留"));
        assertTrue(open.answer().contains("移出正式名单"));
        assertEquals(List.of(new Action("EVENT_SIGNUP", 7L, null)), open.actions());

        var hypothetical = service.sportsMeetWorkflow(7L, user, "运动会报名被驳回怎么办？");
        assertTrue(hypothetical.answer().contains("当前报名已通过审核"));
        assertFalse(hypothetical.answer().contains("先撤回"));

        event.setSignupEnd(LocalDateTime.parse("2026-12-07T12:00:00"));
        var closed = service.sportsMeetWorkflow(7L, user, "运动会撤回后怎么重新报名？");
        assertTrue(closed.answer().contains("现在只能查看记录"));
        assertFalse(closed.answer().contains("重新提交"));
    }

    @Test
    void reportsParticipationBlockerBeforeExplainingRules() {
        User user = unitAdmin();
        when(events.findById(7L)).thenReturn(event(7L, "STANDARD"));

        var reply = service.eligibility(7L, user, "为什么选不了少年组？");

        assertTrue(reply.answer().contains("尚未确认参赛"));
        assertEquals(List.of(new Action("EVENT_SIGNUP", 7L, null)), reply.actions());
        verifyNoInteractions(contests, groups, items);
    }

    @Test
    void describesTheNamedGroupsActualDatesAndLimitsWithoutInventingAnAthleteFailure() {
        User user = unitAdmin();
        Event event = event(7L, "STANDARD");
        event.setRegulationObjectKey("test-regulation");
        when(events.findById(7L)).thenReturn(event);
        confirmParticipation();
        Contest project = new Contest();
        project.setId(1L);
        project.setEventId(7L);
        project.setName("品势");
        when(contests.findByEventId(7L)).thenReturn(List.of(project));
        when(groups.findByEventId(7L)).thenReturn(List.of(
                group(71L, "少年组", "2012-01-01 至 2015-12-31"),
                group(72L, "成年组", "1990-01-01 至 2010-12-31")));
        when(items.findByContestGroupIds(List.of(71L))).thenReturn(List.of(
                level(7L, 71L, "初级", 3),
                level(8L, 71L, "外部条件", 7)));

        var reply = service.eligibility(7L, user, "为什么选不了少年组？");

        assertTrue(reply.answer().contains("2012-01-01 至 2015-12-31"));
        assertTrue(reply.answer().contains("男子 个人 初级 每单位限报 3 人"));
        assertTrue(reply.answer().contains("校验提示"));
        assertFalse(reply.answer().contains("成年组"));
        assertFalse(reply.answer().contains("外部条件"));
        assertEquals(List.of(new Action("EVENT_SIGNUP", 7L, null), new Action("REGULATION", 7L, null)), reply.actions());
    }

    @Test
    void asksForTheGroupWhenSeveralGroupsArePossible() {
        User user = unitAdmin();
        when(events.findById(7L)).thenReturn(event(7L, "STANDARD"));
        when(groups.findByEventId(7L)).thenReturn(List.of(
                group(71L, "少年组", "-"), group(72L, "成年组", "-")));
        confirmParticipation();

        var reply = service.eligibility(7L, user, "为什么选不了这个组别？");

        assertTrue(reply.answer().contains("请告诉我项目和组别名称"));
        verifyNoInteractions(items);
    }

    @Test
    void usesTheSameInclusiveBirthdateRuleAsSubmissionForPublicAgeQuestions() {
        Event event = event(7L, "STANDARD");
        event.setRegulationObjectKey("latest-rules");
        when(events.findById(7L)).thenReturn(event);
        when(groups.findByEventId(7L)).thenReturn(List.of(group(71L, "少年组", "2012-9-1 至 2014-12-31")));

        var reply = service.publicEligibility(7L, "2012 年 9 月出生，能报少年组吗？");

        assertTrue(reply.answer().contains("2012-09-01 至 2014-12-31"));
        assertTrue(reply.answer().contains("符合该组别的年龄条件"));
        assertTrue(reply.answer().contains("剩余名额"));
        assertTrue(reply.actions().contains(new Action("REGULATION", 7L, null)));
        verifyNoInteractions(units, signups, participations, items);
    }

    @Test
    void clarifiesAnOverlappingMonthAndRejectsInvalidOrAmbiguousBirthdates() {
        when(events.findById(7L)).thenReturn(event(7L, "STANDARD"));
        when(groups.findByEventId(7L)).thenReturn(List.of(group(71L, "少年组", "2012-09-15 至 2014-12-31")));

        assertTrue(service.publicEligibility(7L, "2012年9月出生，能报少年组吗？").answer().contains("补充具体出生日期"));
        assertTrue(service.publicEligibility(7L, "出生日期为2012-09-15，少年组能报吗？").answer().contains("符合该组别的年龄条件"));
        assertTrue(service.publicEligibility(7L, "2012年9月32日出生，能报少年组吗？").answer().contains("有效出生日期"));
        assertTrue(service.publicEligibility(7L, "2012年9月出生和2014年9月出生，能报少年组吗？").answer().contains("有效出生日期"));
        assertTrue(service.publicEligibility(7L, "2012年8月出生，能报少年组吗？").answer().contains("年龄上限"));
        assertTrue(service.publicEligibility(7L, "2012年9月出生，能报成年组吗？").answer().contains("请告诉我项目和组别名称"));
    }

    private User unitAdmin() {
        User user = new User();
        user.setId(1L);
        user.setRole("user");
        user.setUserType("unit_admin");
        user.setEnabled(1);
        user.setUnitId(31L);
        Unit unit = new Unit();
        unit.setId(31L);
        when(units.findById(31L)).thenReturn(unit);
        return user;
    }

    private void confirmParticipation() {
        var participation = new EventUnitParticipation();
        participation.setStatus("confirmed");
        when(participations.findByEventAndUnit(7L, 31L)).thenReturn(participation);
    }

    private static Event event(long id, String mode) {
        Event event = new Event();
        event.setId(id);
        event.setRegistrationMode(mode);
        event.setAuditStatus("approved");
        event.setStatus("open");
        event.setSignupStart(LocalDateTime.parse("2026-11-25T10:00:00"));
        event.setSignupEnd(LocalDateTime.parse("2026-12-10T10:00:00"));
        return event;
    }

    private static Signup signup(long id, long eventId, long unitId, String status, String reason) {
        Signup signup = new Signup();
        signup.setId(id);
        signup.setEventId(eventId);
        signup.setUnitId(unitId);
        signup.setStatus(status);
        signup.setRejectReason(reason);
        return signup;
    }

    private static ContestGroup group(long id, String name, String dates) {
        ContestGroup group = new ContestGroup();
        group.setId(id);
        group.setEventId(7L);
        group.setContestId(1L);
        group.setName(name);
        group.setYears(dates);
        return group;
    }

    private static ContestGroupItem level(long eventId, long groupId, String name, int limit) {
        ContestGroupItem level = new ContestGroupItem();
        level.setEventId(eventId);
        level.setContestGroupId(groupId);
        level.setSignupType("individual");
        level.setGenderScope("male");
        level.setItemName(name);
        level.setMaxAthletesPerUnit(limit);
        return level;
    }
}
