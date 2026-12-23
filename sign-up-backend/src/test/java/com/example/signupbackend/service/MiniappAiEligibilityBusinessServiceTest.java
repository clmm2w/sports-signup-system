package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventDelegationRule;
import com.example.signupbackend.entity.EventDelegationRulesVO;
import com.example.signupbackend.entity.EventEntryPolicy;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.EventAthleteUnitClaimMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.MiniappAiEligibilityMapper;
import com.example.signupbackend.mapper.SignupEntryLimitMapper;
import com.example.signupbackend.mapper.SignupIntentionMapper;
import com.example.signupbackend.mapper.UnitMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static com.example.signupbackend.service.MiniappAiEligibilityBusinessService.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MiniappAiEligibilityBusinessServiceTest {
    private final MiniappAiEligibilityMapper data = mock(MiniappAiEligibilityMapper.class);
    private final SignupEntryLimitMapper limits = mock(SignupEntryLimitMapper.class);
    private final UnitMapper units = mock(UnitMapper.class);
    private final ContestMapper contests = mock(ContestMapper.class);
    private final ContestGroupMapper groups = mock(ContestGroupMapper.class);
    private final ContestGroupItemMapper items = mock(ContestGroupItemMapper.class);
    private final EventUnitParticipationMapper participation = mock(EventUnitParticipationMapper.class);
    private final EventAthleteUnitClaimMapper claims = mock(EventAthleteUnitClaimMapper.class);
    private final SignupIntentionMapper intentions = mock(SignupIntentionMapper.class);
    private final SignupBirthdateOverride birthdays = new SignupBirthdateOverride();
    private final ProjectCatalogService catalog = mock(ProjectCatalogService.class);
    private final EventDelegationRuleService delegations = mock(EventDelegationRuleService.class);
    private final MiniappAiMeetEligibility meet = mock(MiniappAiMeetEligibility.class);
    private final MiniappAiEligibilityBusinessService service = new MiniappAiEligibilityBusinessService(data, limits, units,
            contests, groups, items, participation, claims, intentions, birthdays, catalog, delegations, meet, false, false);

    @Test
    void checksExactScopedArchiveConfiguredAgeExistingEntriesAndRemainingItemQuota() {
        setupIndividual();
        birthdays.setEventId(1L);
        LocalDate override = LocalDate.parse("2012-09-01");
        birthdays.setAthletes(Map.of(11L, new SignupBirthdateOverride.AthleteBirthdate(8L, override)));
        when(data.findUnitAthletes(8L, null, "小明")).thenReturn(List.of(athlete(11L, 8L, "小明", "男", "2010-04-03")));
        when(data.findEffectiveEntries(1L, 8L, List.of(11L))).thenReturn(List.of(
                new MiniappAiEligibilityMapper.PersonEntry(11L, "竞技", "少年组", "甲级", "individual", "pending")));
        when(limits.countIndividualUsed(1L, 8L, 31L)).thenReturn(2);

        Assessment reply = service.assess(event(), user("unit_admin", 8L), individual());

        assertEquals(Status.VERIFIED, reply.status());
        assertEquals(override, reply.profiles().get(0).birthdate());
        assertEquals("竞技", reply.entries().get(0).projectName());
        assertEquals(1, reply.quotas().get(0).remaining());
        verify(data).alreadyRegistered(1L, 8L, 21L, "individual", List.of(11L), 1, "甲级");
    }

    @Test
    void rejectsDuplicateProjectAcrossGroupsAndRecognizesQuotaExhaustion() {
        setupIndividual();
        when(data.alreadyRegistered(1L, 8L, 21L, "individual", List.of(11L), 1, "甲级")).thenReturn(true);
        Assessment duplicate = service.assess(event(), user("unit_admin", 8L), individual());
        assertEquals(Status.INELIGIBLE, duplicate.status());
        assertTrue(duplicate.reason().contains("不能重复报名"));
        verifyNoInteractions(limits);

        when(data.alreadyRegistered(1L, 8L, 21L, "individual", List.of(11L), 1, "甲级")).thenReturn(false);
        when(limits.countIndividualUsed(1L, 8L, 31L)).thenReturn(3);
        Assessment full = service.assess(event(), user("unit_admin", 8L), individual());
        assertEquals(Status.INELIGIBLE, full.status());
        assertEquals(0, full.quotas().get(0).remaining());
    }

    @Test
    void missingLevelReturnsAuthorizedFactsAndNeverCountsQuota() {
        setupIndividual();
        Request partial = new Request(List.of(new Subject(null, "小明", false)), 21L, 22L, null, "individual", null, null);
        Assessment reply = service.assess(event(), user("unit_admin", 8L), partial);
        assertEquals(Status.NEEDS_INPUT, reply.status());
        assertEquals(11L, reply.profiles().get(0).athleteId());
        assertTrue(reply.reason().contains("具体级别"));
        verifyNoInteractions(limits);
    }

    @Test
    void requiresFreshAuthorizedIdentityAndNeverReadsForeignOrAmbiguousEntries() {
        when(units.findById(8L)).thenReturn(new Unit());
        when(data.findUnitAthletes(8L, null, "小明")).thenReturn(List.of(athlete(11L, 9L, "小明", "男", "2012-01-01")));
        assertEquals(Status.NEEDS_INPUT, service.assess(event(), user("unit_admin", 8L), individual()).status());
        when(data.findUnitAthletes(8L, null, "小明")).thenReturn(List.of(
                athlete(11L, 8L, "小明", "男", "2012-01-01"), athlete(12L, 8L, "小明", "男", "2012-01-02")));
        assertTrue(service.assess(event(), user("unit_admin", 8L), individual()).reason().contains("同名"));
        assertEquals(Status.FORBIDDEN, service.assess(event(), user("athlete", 8L), individual()).status());
        assertEquals(Status.FORBIDDEN, service.assess(event(), null, individual()).status());
        verify(data, never()).findEffectiveEntries(any(), any(), any());
        verify(data, never()).findOwnBoundAthletes(any(), any());
        verifyNoInteractions(limits, claims);
    }

    @Test
    void athleteCanReadOnlyOwnBoundResultsAndNoUnitQuotas() {
        setupIndividual();
        Request self = new Request(List.of(new Subject(null, null, true)), 21L, 22L, "甲级", "individual", null, null);
        when(data.findOwnBoundAthletes(6L, 8L)).thenReturn(List.of(athlete(11L, 8L, "小明", "男", "2012-09-01")));
        Assessment reply = service.assess(event(), user("athlete", 8L), self);
        assertEquals(Status.NEEDS_INPUT, reply.status());
        assertTrue(reply.reason().contains("单位剩余名额"));
        assertEquals("小明", reply.profiles().get(0).name());
        verify(data).findEffectiveEntries(1L, 8L, List.of(11L));
        verifyNoInteractions(limits, claims);
    }

    @Test
    void technicalDataFailuresRemainDistinctFromMissingConditions() {
        setupIndividual();
        when(data.findEffectiveEntries(1L, 8L, List.of(11L))).thenThrow(new DataAccessResourceFailureException("test fault"));
        assertThrows(DataAccessResourceFailureException.class, () -> service.assess(event(), user("unit_admin", 8L), individual()));
    }

    @Test
    void asksForTeamMembersAndChecksHomogeneousGroupQuotaWhenAllAreKnown() {
        setupIndividual();
        ContestGroup group = group();
        group.setMaxMaleTeamsPerUnit(1);
        when(groups.findById(22L)).thenReturn(group);
        when(items.findByContestGroupIds(List.of(22L))).thenReturn(List.of(item("team", "male", null)));
        Request incomplete = new Request(List.of(new Subject(null, "小明", false)), 21L, 22L, "甲级", "team", "male", null);
        Assessment missing = service.assess(event(), user("unit_admin", 8L), incomplete);
        assertEquals(Status.NEEDS_INPUT, missing.status());
        assertEquals(NextInput.MEMBERS, missing.nextInput());
        when(data.findUnitAthletes(8L, null, "小华")).thenReturn(List.of(athlete(12L, 8L, "小华", "男", "2013-01-02")));
        Request complete = new Request(List.of(new Subject(null, "小明", false), new Subject(null, "小华", false)),
                21L, 22L, "甲级", "team", "male", null);
        when(limits.countTeamUsed(1L, 8L, 22L, "男子")).thenReturn(1);
        Assessment result = service.assess(event(), user("unit_admin", 8L), complete);
        assertEquals(Status.INELIGIBLE, result.status());
        assertEquals(0, result.quotas().get(0).remaining());
        verify(data).alreadyRegistered(1L, 8L, 21L, "team", List.of(11L, 12L), 2, "甲级");
    }

    @Test
    void asksForDelegationAndUsesActiveGroupedRemainingQuotaForExplicitNumber() {
        setupIndividual();
        EventDelegationRule rule = new EventDelegationRule();
        rule.setDelegationNo(1);
        rule.setMaxAthletes(2);
        EventDelegationRulesVO configured = new EventDelegationRulesVO();
        configured.setRules(List.of(rule));
        when(delegations.findByEventId(1L)).thenReturn(configured);
        when(delegations.isDelegationAllowed(List.of(rule), 2)).thenReturn(true);
        when(delegations.resolveMaxAthletes(List.of(rule), 2)).thenReturn(2);
        when(data.delegationUsage(1L, 8L, List.of(11L))).thenReturn(List.of(
                new MiniappAiEligibilityMapper.DelegationUsage(1, 1, 0),
                new MiniappAiEligibilityMapper.DelegationUsage(2, 2, 0)));

        Assessment missing = service.assess(event(), user("unit_admin", 8L), individual());
        assertTrue(missing.reason().contains("哪一队"));
        assertTrue(missing.needsDelegation());
        Request selected = new Request(individual().subjects(), 21L, 22L, "甲级", "individual", "male", null, 2);
        Assessment full = service.assess(event(), user("unit_admin", 8L), selected);
        assertEquals(Status.INELIGIBLE, full.status());
        assertTrue(full.reason().contains("剩余的运动员名额不足"));
    }

    @Test
    void rejectsExclusiveProjectsAndCountsDistinctAthletesWithinOneTeam() {
        setupIndividual();
        var contest = contests.findById(21L);
        contest.setExclusiveGroup("竞技或品势");
        contest.setMaxAthletesPerDelegation(2);
        var user = user("unit_admin", 8L);
        when(data.hasExclusiveConflict(1L, 8L, 21L, "竞技或品势", List.of(11L))).thenReturn(true, false);
        assertTrue(service.assess(event(), user, individual()).reason().contains("互斥"));
        when(data.delegationProjectAthleteIds(1L, 8L, 21L, 1)).thenReturn(List.of(12L, 13L));
        assertTrue(service.assess(event(), user, individual()).reason().contains("每支代表队最多可报 2"));
        when(data.delegationProjectAthleteIds(1L, 8L, 21L, 1)).thenReturn(List.of(11L, 12L));
        assertEquals(Status.VERIFIED, service.assess(event(), user, individual()).status());
    }

    @Test
    void aFullProjectAndEventCanStillTakeAnotherAllowedItemFromTheSameAthlete() {
        setupIndividual();
        var user = user("unit_admin", 8L);
        var project = contests.findById(21L);
        project.setAllowMultipleItems(true);
        project.setMaxAthletesPerUnit(2);
        delegations.findByEventId(1L).setPolicy(new EventEntryPolicy(5, null, false));
        when(data.projectAthleteIds(1L, 8L, 21L)).thenReturn(List.of(11L,12L),List.of(12L,13L));
        when(data.delegationUsage(1L, 8L, List.of(11L))).thenReturn(List.of(
                new MiniappAiEligibilityMapper.DelegationUsage(1, 5, 1)));
        var result = service.assess(event(), user, individual());
        assertEquals(Status.VERIFIED,result.status());
        var used = result.quotas().stream().filter(q -> q.remaining() == 0).toList();
        assertEquals(List.of("该项目每单位运动员名额","全场每单位运动员名额"),used.stream().map(q -> q.label()).toList());
        assertEquals(List.of(2,5),used.stream().map(q -> q.used()).toList());
        var newcomer = service.assess(event(),user,individual());
        assertEquals(Status.INELIGIBLE,newcomer.status());
        assertTrue(newcomer.reason().contains("该项目每单位最多可报 2"));
    }

    @Test
    void enforcesEventTotalAndPreviousTeamBeforeReportingEligibility() {
        setupIndividual();
        var config = delegations.findByEventId(1L);
        config.setPolicy(new EventEntryPolicy(12, null, false));
        var user = user("unit_admin", 8L);
        when(data.delegationUsage(1L, 8L, List.of(11L))).thenReturn(List.of(
                new MiniappAiEligibilityMapper.DelegationUsage(1, 12, 0)));
        assertTrue(service.assess(event(), user, individual()).reason().contains("每单位最多可报 12"));
        var rule = new EventDelegationRule();
        rule.setDelegationNo(1);
        rule.setMaxAthletes(30);
        config.setRules(List.of(rule));
        config.setPolicy(new EventEntryPolicy(null, 2, true));
        when(delegations.isDelegationAllowed(config.getRules(), 2)).thenReturn(true);
        when(delegations.resolveMaxAthletes(config.getRules(), 2)).thenReturn(30);
        Request second = new Request(individual().subjects(), 21L, 22L, "甲级", "individual", "male", null, 2);
        assertTrue(service.assess(event(), user, second).reason().contains("报满 30 人"));
        when(data.delegationUsage(1L, 8L, List.of(11L))).thenReturn(List.of(
                new MiniappAiEligibilityMapper.DelegationUsage(1, 30, 0)));
        assertEquals(Status.VERIFIED, service.assess(event(), user, second).status());
        when(delegations.isDelegationAllowed(config.getRules(), 3)).thenReturn(true);
        when(delegations.resolveMaxAthletes(config.getRules(), 3)).thenReturn(30);
        when(data.delegationUsage(1L, 8L, List.of(11L))).thenReturn(List.of(
                new MiniappAiEligibilityMapper.DelegationUsage(1, 30, 0),
                new MiniappAiEligibilityMapper.DelegationUsage(2, 30, 0)));
        Request third = new Request(individual().subjects(), 21L, 22L, "甲级", "individual", "male", null, 3);
        assertTrue(service.assess(event(), user, third).reason().contains("最多可报 2 支代表队"));
    }

    private void setupIndividual() {
        when(units.findById(8L)).thenReturn(new Unit());
        when(data.findUnitAthletes(8L, null, "小明")).thenReturn(List.of(athlete(11L, 8L, "小明", "男", "2012-09-01")));
        when(groups.findById(22L)).thenReturn(group());
        var contest = new Contest();
        contest.setEventId(1L);
        contest.setId(21L);
        when(contests.findById(21L)).thenReturn(contest);
        when(items.findByContestGroupIds(List.of(22L))).thenReturn(List.of(item("individual", "male", 3)));
        var confirmed = new EventUnitParticipation();
        confirmed.setStatus("confirmed");
        when(participation.findByEventAndUnit(1L, 8L)).thenReturn(confirmed);
        var delegationRules = new EventDelegationRulesVO();
        delegationRules.setRules(List.of());
        when(delegations.findByEventId(1L)).thenReturn(delegationRules);
    }

    private static ContestGroup group() {
        var group = new ContestGroup();
        group.setId(22L);
        group.setContestId(21L);
        group.setEventId(1L);
        group.setName("少年组");
        group.setYears("2012-01-01 至 2014-12-31");
        return group;
    }

    private static ContestGroupItem item(String type, String gender, Integer quota) {
        var item = new ContestGroupItem();
        item.setId(31L);
        item.setEventId(1L);
        item.setContestId(21L);
        item.setContestGroupId(22L);
        item.setSignupType(type);
        item.setGenderScope(gender);
        item.setItemName("甲级");
        item.setMaxAthletesPerUnit(quota);
        return item;
    }

    private static Request individual() {
        return new Request(List.of(new Subject(null, "小明", false)), 21L, 22L, "甲级", "individual", "male", null);
    }

    static User user(String type, Long unitId) {
        var user = new User();
        user.setId(6L);
        user.setRole("user");
        user.setUserType(type);
        user.setEnabled(1);
        user.setUnitId(unitId);
        return user;
    }

    static Event event() {
        var event = new Event();
        event.setId(1L);
        event.setRegistrationMode("STANDARD");
        event.setAuditStatus("approved");
        event.setSignupStart(LocalDateTime.parse("2020-01-01T08:00"));
        event.setSignupEnd(LocalDateTime.parse("2099-12-31T18:00"));
        return event;
    }

    private static Athlete athlete(Long id, Long unitId, String name, String gender, String birthdate) {
        var athlete = new Athlete();
        athlete.setId(id);
        athlete.setUnitId(unitId);
        athlete.setName(name);
        athlete.setGender(gender);
        athlete.setBirthdate(LocalDate.parse(birthdate));
        athlete.setStatus("active");
        return athlete;
    }
}
