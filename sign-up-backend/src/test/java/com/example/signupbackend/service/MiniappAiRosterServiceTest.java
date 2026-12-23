package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.entity.MiniappAiRoster;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupAmendment;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.MiniappAiRosterMapper;
import com.example.signupbackend.mapper.MiniappAiRosterMapper.AthleteProject;
import com.example.signupbackend.mapper.MiniappAiRosterMapper.Scope;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.service.MiniappAiRosterService.Filter;
import com.example.signupbackend.service.MiniappAiRosterService.QueryMode;
import com.example.signupbackend.service.MiniappAiRosterService.SignupType;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MiniappAiRosterServiceTest {
    private final EventService events = mock(EventService.class);
    private final SignupMapper signups = mock(SignupMapper.class);
    private final SignupService signupService = mock(SignupService.class);
    private final UnitMapper units = mock(UnitMapper.class);
    private final ContestMapper contests = mock(ContestMapper.class);
    private final ContestGroupMapper groups = mock(ContestGroupMapper.class);
    private final MiniappAiRosterMapper roster = mock(MiniappAiRosterMapper.class);
    private final MiniappAiRosterService service = new MiniappAiRosterService(
            events, signups, signupService, units, contests, groups, roster, mock(AthleteMapper.class));
    private final User user = new User();

    MiniappAiRosterServiceTest() {
        user.setEnabled(1);
        user.setUnitId(7L);
        user.setRole("user");
        user.setUserType("unit_admin");
        when(units.findById(7L)).thenReturn(new Unit());
        Event event = new Event();
        event.setId(11L);
        event.setAuditStatus("approved");
        when(events.findById(11L)).thenReturn(event);
    }

    @Test
    void returnsDistinctAthletesAcrossIndividualAndTeamProjects() {
        submitted("pending");
        when(roster.findAthleteProjects(scope("pending", null, List.of(), List.of()))).thenReturn(List.of(
                new AthleteProject(101L, "队员一", "个人品势"), new AthleteProject(101L, "队员一", "团体品势"),
                new AthleteProject(102L, "队员二", "团体品势"), new AthleteProject(103L, "队员二", "团体品势"),
                new AthleteProject(101L, "队员一", "个人品势")));

        MiniappAiRosterService.Result answer = service.read(11L, null, user);

        assertEquals("这份报名已提交，待审核。报名名单共 3 名参赛运动员。", answer.answer());
        assertEquals("已提交，待审核", answer.roster().status());
        assertEquals(3, answer.roster().count());
        assertFalse(answer.roster().truncated());
        assertEquals(List.of(
                new MiniappAiRoster.Entry("队员一", List.of("个人品势", "团体品势")),
                new MiniappAiRoster.Entry("队员二", List.of("团体品势")),
                new MiniappAiRoster.Entry("队员二", List.of("团体品势"))
        ), answer.roster().entries());
        assertEquals(List.of(new Action("RECORD", 11L, 45L)), answer.actions());
    }

    @Test
    void capsDisplayedNamesAndKeepsTotalCountForAnExplicitRecord() {
        Signup signup = signup(45L, 7L, 11L, "approved");
        when(signups.findById(45L)).thenReturn(signup);
        when(this.roster.findAthleteProjects(scope("approved", null, List.of(), List.of())))
                .thenReturn(LongStream.rangeClosed(1, 25).mapToObj(id -> new AthleteProject(id, "队员" + id, "项目")).toList());

        MiniappAiRoster roster = service.read(11L, 45L, user).roster();

        assertEquals("已通过审核", roster.status());
        assertEquals(25, roster.count());
        assertEquals(20, roster.entries().size());
        assertTrue(roster.truncated());
    }

    @Test
    void switchingToAnotherUnitDisallowsTheOldSignupAndDoesNotReadItsRoster() {
        Signup signup = signup(45L, 7L, 11L, "approved");
        when(signups.findById(45L)).thenReturn(signup);
        user.setUnitId(8L);
        when(units.findById(8L)).thenReturn(new Unit());

        MiniappAiRosterService.Result answer = service.read(11L, 45L, user);

        assertNull(answer.roster());
        assertEquals(List.of(new Action("RECORDS", null, null)), answer.actions());
        verifyNoInteractions(signupService, roster);
    }

    @Test
    void doesNotReadARecordForAnotherEventOrUnapprovedEvent() {
        Signup signup = signup(45L, 7L, 11L, "approved");
        when(signups.findById(45L)).thenReturn(signup);

        assertEquals(List.of(new Action("RECORDS", null, null)), service.read(13L, 45L, user).actions());
        assertEquals(List.of(new Action("CHOOSE_EVENT", null, null)), service.read(13L, null, user).actions());
        verifyNoInteractions(signupService, roster);
    }

    @Test
    void athletesAndDisabledAdministratorsNeverQueryPrivateSignupRecords() {
        user.setUserType("athlete");
        assertNull(service.read(11L, 45L, user).roster());
        user.setUserType("unit_admin");
        user.setEnabled(0);
        assertNull(service.read(11L, 45L, user).roster());

        verifyNoInteractions(signups, signupService, roster);
    }

    @Test
    void distinguishesSavedDraftsAndWithdrawalsFromSubmittedRosters() {
        Signup withdrawn = signup(45L, 7L, 11L, "withdrawn");
        when(signupService.getDraftSummaries(11L, user)).thenReturn(
                List.of(new SignupAmendment.Summary(11L, "standard", null, null, null, false)));

        MiniappAiRosterService.Result draftAnswer = service.read(11L, null, user);
        assertTrue(draftAnswer.answer().contains("草稿，尚未提交"));
        assertNull(draftAnswer.roster());
        when(signups.findByEventIdAndUnitId(11L, 7L)).thenReturn(withdrawn);
        MiniappAiRosterService.Result withdrawnAnswer = service.read(11L, null, user);
        assertTrue(withdrawnAnswer.answer().contains("已撤回"));
        assertNull(withdrawnAnswer.roster());
    }

    @Test
    void prefersAnExactGroupLabelBeforeInterpretingItAsAnEntryType() {
        submitted("pending");
        when(groups.findByEventId(11L)).thenReturn(List.of(group(51L, 21L, "个人组"), group(52L, 21L, "少年组")));
        when(roster.findAthleteProjects(scope("pending", null, List.of(), List.of(51L)))).thenReturn(List.of(
                new AthleteProject(102L, "队员二", "品势"), new AthleteProject(103L, "队员三", "品势")));

        var reply = service.read(11L, null, user, new Filter(null, "个人组", null), QueryMode.ROSTER, null);

        assertEquals(List.of("队员二", "队员三"), reply.roster().entries().stream().map(MiniappAiRoster.Entry::name).toList());
        assertEquals(new Filter(null, "个人组", null), reply.appliedFilter());
        assertTrue(reply.resolved());
    }

    @Test
    void fallsBackToTheIndividualTypeAndResolvesTheActualProjectLabel() {
        submitted("pending");
        when(contests.findByEventId(11L)).thenReturn(List.of(contest(21L, "个人传统品势"), contest(22L, "团体竞技")));
        when(groups.findByEventId(11L)).thenReturn(List.of(group(52L, 21L, "少年组"), group(53L, 22L, "个人组")));
        when(roster.findAthleteProjects(scope("pending", "individual", List.of(21L), List.of())))
                .thenReturn(List.of(new AthleteProject(101L, "队员一", "个人传统品势")));

        var reply = service.read(11L, null, user, new Filter(null, "个人组", "传统品势"), QueryMode.ROSTER, null);

        assertEquals(List.of(new MiniappAiRoster.Entry("队员一", List.of("个人传统品势"))), reply.roster().entries());
        assertEquals(new Filter(SignupType.INDIVIDUAL, null, "个人传统品势"), reply.appliedFilter());
    }

    @Test
    void aConfiguredEmptyIndividualGroupDoesNotFallBackToParticipantsInOtherGroups() {
        submitted("pending");
        when(groups.findByEventId(11L)).thenReturn(List.of(group(51L, 21L, "个人组"), group(52L, 21L, "少年组")));
        Filter filter = new Filter(null, "个人组", null);

        var reply = service.read(11L, null, user, filter, QueryMode.COUNT, null);

        assertTrue(reply.answer().contains("0 名参赛运动员"));
        assertEquals(filter, reply.appliedFilter());
        assertNull(reply.roster());
        verify(roster).countAthletes(scope("pending", null, List.of(), List.of(51L)));
    }

    @Test
    void countsMatchingAthletesAtTheDatabaseAndUsesTheWholeSignupAuditState() {
        submitted("pending");
        when(groups.findByEventId(11L)).thenReturn(List.of(group(52L, 21L, "少年组"), group(53L, 22L, "成年组")));
        when(roster.countAthletes(scope("pending", null, List.of(), List.of(52L)))).thenReturn(1);
        Filter group = new Filter(null, "少年组", null);

        var reply = service.read(11L, null, user, group, QueryMode.PENDING_COUNT, null);

        assertTrue(reply.answer().contains("1 名参赛运动员待审核。审核以整份报名为单位。"));
        assertNull(reply.roster());
        assertEquals(group, reply.appliedFilter());

        submitted("approved");
        reply = service.read(11L, null, user, group, QueryMode.PENDING_COUNT, null);

        assertTrue(reply.answer().contains("0 名参赛运动员待审核"));
        assertNull(reply.roster());
        assertFalse(reply.answer().contains("队员一"));
        verify(roster).countAthletes(scope("pending", null, List.of(), List.of(52L)));
        verifyNoInteractions(signupService);
    }

    @Test
    void countSqlBindsRecordScopeAndDeduplicatesMemberAndIndividualAthletesWithoutLoadingNames() {
        Configuration mybatis = new Configuration();
        mybatis.addMapper(MiniappAiRosterMapper.class);
        var statement = mybatis.getMappedStatement(MiniappAiRosterMapper.class.getName() + ".countAthletes");
        var filtered = statement.getBoundSql(scope("pending", "individual", List.of(21L), List.of(52L, 53L)));
        String sql = filtered.getSql().replaceAll("\\s+", " ");

        assertTrue(sql.contains("COUNT(DISTINCT CASE WHEN spm.id IS NULL THEN sd.athlete_id ELSE spm.athlete_id END)"));
        assertTrue(sql.contains("s.id = ? AND s.event_id = ? AND s.unit_id = ? AND s.status = ?"));
        assertTrue(sql.contains("NOT IN ('team', 'mixed')"));
        assertTrue(sql.matches(".*c\\.id IN\\s*\\(\\s*\\?\\s*\\).*"));
        assertTrue(sql.matches(".*cg\\.id IN\\s*\\(\\s*\\?\\s*,\\s*\\?\\s*\\).*"));
        assertFalse(sql.contains("JOIN athlete"));
        assertEquals(List.of("signupId", "eventId", "unitId", "status"), filtered.getParameterMappings().stream()
                .limit(4).map(mapping -> mapping.getProperty()).toList());
        assertFalse(statement.getBoundSql(scope("pending", null, List.of(), List.of())).getSql().contains("cg.id IN"));
    }

    @Test
    void asksForAFullLabelBeforeQueryingMissingOrAmbiguousGroups() {
        submitted("pending");
        when(groups.findByEventId(11L)).thenReturn(List.of(group(52L, 21L, "少年甲组"), group(53L, 22L, "少年乙组")));

        var reply = service.read(11L, null, user, new Filter(null, "不存在的组别", null), QueryMode.COUNT, null);

        assertFalse(reply.resolved());
        assertTrue(reply.answer().contains("完整名称"));
        assertNull(reply.roster());
        assertNull(reply.appliedFilter());
        assertFalse(service.read(11L, null, user, new Filter(null, "少年", null), QueryMode.COUNT, null).resolved());
        verifyNoInteractions(roster, signupService);
    }

    @Test
    void temporarilyLooksUpAnExactNameWithinTheFilteredRoster() {
        submitted("pending");
        when(groups.findByEventId(11L)).thenReturn(List.of(group(52L, 21L, "少年组")));
        when(roster.findAthleteProjects(scope("pending", null, List.of(), List.of(52L)))).thenReturn(List.of(
                new AthleteProject(101L, "张小明", "品势"), new AthleteProject(102L, "周小明", "竞技")));

        var reply = service.read(11L, null, user, new Filter(null, "少年组", null), QueryMode.ROSTER, "张小明");

        assertEquals(List.of(new MiniappAiRoster.Entry("张小明", List.of("品势"))), reply.roster().entries());
        assertEquals(new Filter(null, "少年组", null), reply.appliedFilter());
        assertFalse(reply.answer().contains("张小明"));
        assertFalse(reply.answer().contains("周小明"));
        assertEquals(0, service.read(11L, null, user, new Filter(null, "少年组", null), QueryMode.ROSTER, "小明").roster().count());
    }

    private void submitted(String status) {
        Signup signup = signup(45L, 7L, 11L, status);
        when(signups.findByEventIdAndUnitId(11L, 7L)).thenReturn(signup);
    }

    private Signup signup(Long id, Long unitId, Long eventId, String status) {
        Signup signup = new Signup();
        signup.setId(id);
        signup.setUnitId(unitId);
        signup.setEventId(eventId);
        signup.setStatus(status);
        return signup;
    }

    private Scope scope(String status, String type, List<Long> contests, List<Long> groups) {
        return new Scope(11L, 45L, 7L, status, type, contests, groups);
    }

    private Contest contest(Long id, String name) {
        Contest contest = new Contest();
        contest.setId(id);
        contest.setEventId(11L);
        contest.setName(name);
        return contest;
    }

    private ContestGroup group(Long id, Long contestId, String name) {
        ContestGroup group = new ContestGroup();
        group.setId(id);
        group.setEventId(11L);
        group.setContestId(contestId);
        group.setName(name);
        return group;
    }
}
