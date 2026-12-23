package com.example.signupbackend.service;

import com.example.signupbackend.config.ApiResponseMetricsAdvice;
import com.example.signupbackend.config.GlobalExceptionHandler;
import com.example.signupbackend.config.JwtAuthenticationFilter;
import com.example.signupbackend.config.MiniappAiRequestMetricsFilter;
import com.example.signupbackend.controller.AiAssistantController;
import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventDelegationRulesVO;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.AiChatLogMapper;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.EventAthleteUnitClaimMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.MiniappAiEligibilityMapper;
import com.example.signupbackend.mapper.MiniappAiEligibilityMapper.PersonEntry;
import com.example.signupbackend.mapper.MiniappAiRosterMapper;
import com.example.signupbackend.mapper.MiniappAiRosterMapper.AthleteProject;
import com.example.signupbackend.mapper.MiniappAiRosterMapper.Scope;
import com.example.signupbackend.mapper.SignupEntryLimitMapper;
import com.example.signupbackend.mapper.SignupIntentionMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.sportsmeet.MeetIntegrationService;
import com.example.signupbackend.sportsmeet.MeetService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.JwtUtils;
import com.example.signupbackend.utils.RequestRateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** In-memory dependencies for real HTTP controllers, JWT, routing, policy and eligibility evaluation. */
final class MiniappAiReleaseFixture implements AutoCloseable {
    static final long EVENT = 10;
    static final long PRIOR_EDITION = 9;
    static final long MEET = 12;
    static final long FAULTY_MEET = 13;
    static final long OTHER_SIGNUP = 72;
    static final long OWN_SIGNUP = 71;
    static final String ATHLETE = "fixture-athlete";
    static final String ADMIN = "fixture-unit-admin";
    static final String OTHER_ADMIN = "fixture-other-unit";
    static final String OWN_PERSON = "合成甲";
    static final String OTHER_PERSON = "外单位合成运动员";

    final KimiAiClient model = mock(KimiAiClient.class);
    final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    final User administrator = user(1, 80, ADMIN, "unit_admin");
    private final User athlete = user(2, 80, ATHLETE, "athlete");
    private final User otherAdministrator = user(3, 81, OTHER_ADMIN, "unit_admin");
    private final JwtUtils jwt = testJwt();
    private final UserMapper users = mock(UserMapper.class);
    private final AiKnowledgeService knowledge = mock(AiKnowledgeService.class);
    private final AiSensitiveDataService sensitive = new AiSensitiveDataService();
    private final AiAssistantService shared = new AiAssistantService(knowledge, mock(AiBusinessContextService.class),
            sensitive, model, mock(AiChatLogMapper.class), new RequestRateLimiter(), 80, 100, true, 90_000, 1);
    private final MiniappAiEventAnswers eventAnswers;
    private final MiniappAiRosterService rosters;
    private final MiniappAiGuidanceService guidance;

    MiniappAiReleaseFixture() {
        var events = mock(EventService.class);
        var contests = mock(ContestMapper.class);
        var groups = mock(ContestGroupMapper.class);
        var items = mock(ContestGroupItemMapper.class);
        var meetIntegration = mock(MeetIntegrationService.class);
        var meetService = mock(MeetService.class);
        var units = mock(UnitMapper.class);
        var signups = mock(SignupMapper.class);
        var participation = mock(EventUnitParticipationMapper.class);
        var signupService = mock(SignupService.class);
        Event regular = event(EVENT, "冬季报名演练赛", "城北体育馆", "2099-12-16T09:00:00", "2099-12-07T16:00:00", false);
        Event priorEdition = event(PRIOR_EDITION, "青少年公开赛", "城北体育馆", "2025-12-16T09:00:00", "2025-12-07T16:00:00", false);
        regular.setRegulationFileName("合成规程.pdf");
        regular.setRegulationObjectKey("event-regulations/10/local-fixture.pdf");
        regular.setRegulationUploadedAt(LocalDateTime.parse("2025-12-01T08:00:00"));
        Event other = event(11, "秋季邀请赛", "城南体育馆", "2025-12-17T09:00:00", "2025-12-10T18:00:00", false);
        Event meet = event(MEET, "校园运动会", "校田径场", "2025-12-18T09:00:00", "2025-12-11T18:00:00", true);
        Event unavailable = event(FAULTY_MEET, "备用运动会", "分校田径场", "2025-12-19T09:00:00", "2025-12-11T18:00:00", true);
        var published = List.of(regular, priorEdition, other, meet, unavailable);
        when(events.findApproved()).thenReturn(published);
        published.forEach(event -> when(events.findById(event.getId())).thenReturn(event));
        when(events.findById(14L)).thenThrow(new DataAccessResourceFailureException("local database fault"));
        when(meetIntegration.publicResultsForAssistant(eq(MEET), eq(1), eq(100), anyString(), anyString()))
                .thenReturn(Map.of("status", "AVAILABLE", "total", 3, "page", 1, "pageSize", 100,
                        "items", List.of(score("男子100m", "预赛", "预赛甲", "11.93"),
                                score("男子100m", "决赛", "决赛甲", "11.68"),
                                score("男子4×100m接力", "决赛", "接力队甲", "51.23"))));
        when(meetIntegration.publicResultsForAssistant(eq(FAULTY_MEET), eq(1), eq(100), anyString(), anyString()))
                .thenThrow(new IllegalStateException("local track upstream fault"));

        Contest project = new Contest();
        project.setId(20L);
        project.setEventId(EVENT);
        project.setName("品势");
        ContestGroup youth = group(30, "少年组");
        youth.setYears("2012-09-16 至 2015-12-31");
        ContestGroup team = group(31, "团体组");
        ContestGroup individual = group(32, "个人组");
        ContestGroupItem level = new ContestGroupItem();
        level.setId(41L);
        level.setEventId(EVENT);
        level.setContestId(20L);
        level.setContestGroupId(30L);
        level.setItemName("初级");
        level.setSignupType("individual");
        level.setGenderScope("male");
        level.setMaxAthletesPerUnit(3);
        when(contests.findByEventId(EVENT)).thenReturn(List.of(project));
        when(contests.findById(20L)).thenReturn(project);
        when(groups.findByEventId(EVENT)).thenReturn(List.of(youth, team, individual));
        when(groups.findById(30L)).thenReturn(youth);
        when(items.findByContestGroupIds(List.of(30L))).thenReturn(List.of(level));

        Signup ours = signup(OWN_SIGNUP, 80, "pending");
        Signup foreign = signup(OTHER_SIGNUP, 81, "rejected");
        foreign.setRejectReason(OTHER_PERSON + "审核意见");
        when(units.findById(80L)).thenReturn(new Unit());
        when(units.findById(81L)).thenReturn(new Unit());
        when(signups.findById(OWN_SIGNUP)).thenReturn(ours);
        when(signups.findById(OTHER_SIGNUP)).thenReturn(foreign);
        when(signups.findByEventIdAndUnitId(EVENT, 80L)).thenReturn(ours);
        when(signups.findByEventIdAndUnitId(EVENT, 81L)).thenReturn(foreign);
        var roster = mock(MiniappAiRosterMapper.class);
        when(roster.findAthleteProjects(new Scope(EVENT, OWN_SIGNUP, 80L, "pending", null, List.of(), List.of())))
                .thenReturn(List.of(new AthleteProject(50L, OWN_PERSON, "品势"), new AthleteProject(51L, "合成乙", "品势")));
        when(roster.countAthletes(new Scope(EVENT, OWN_SIGNUP, 80L, "pending", null, List.of(), List.of())))
                .thenReturn(2);
        when(roster.findAthleteProjects(new Scope(EVENT, OWN_SIGNUP, 80L, "pending", null, List.of(), List.of(31L))))
                .thenReturn(List.of(new AthleteProject(51L, "合成乙", "品势")));
        when(roster.countAthletes(new Scope(EVENT, OWN_SIGNUP, 80L, "pending", null, List.of(), List.of(32L))))
                .thenReturn(2);
        var athletes = mock(AthleteMapper.class);
        when(athletes.countByConditions(80L, null, null)).thenReturn(6);
        when(athletes.countByConditions(81L, null, null)).thenReturn(8);
        rosters = new MiniappAiRosterService(events, signups, signupService, units, contests, groups, roster, athletes);

        var eligibilityData = mock(MiniappAiEligibilityMapper.class);
        var limits = mock(SignupEntryLimitMapper.class);
        var delegations = mock(EventDelegationRuleService.class);
        var athleteProfile = new Athlete();
        athleteProfile.setId(50L);
        athleteProfile.setUnitId(80L);
        athleteProfile.setStatus("active");
        athleteProfile.setName(OWN_PERSON);
        athleteProfile.setGender("男");
        athleteProfile.setBirthdate(LocalDate.parse("2012-09-17"));
        when(eligibilityData.findUnitAthletes(80L, null, OWN_PERSON)).thenReturn(List.of(athleteProfile));
        when(eligibilityData.findUnitAthletes(80L, 50L, null)).thenReturn(List.of(athleteProfile));
        when(eligibilityData.findOwnBoundAthletes(2L, 80L)).thenReturn(List.of(athleteProfile));
        when(eligibilityData.findEffectiveEntries(EVENT, 80L, List.of(50L)))
                .thenReturn(List.of(new PersonEntry(50L, "竞技", "少年组", "初级", "individual", "pending")));
        when(limits.countIndividualUsed(EVENT, 80L, 41L)).thenReturn(2);
        var confirmed = new EventUnitParticipation();
        confirmed.setStatus("confirmed");
        when(participation.findByEventAndUnit(EVENT, 80L)).thenReturn(confirmed);
        var delegationRules = new EventDelegationRulesVO();
        delegationRules.setRules(List.of());
        when(delegations.findByEventId(EVENT)).thenReturn(delegationRules);

        var documents = mock(EventRegulationDocumentService.class);
        when(documents.load(regular)).thenReturn(new EventRegulationDocumentService.Document(EVENT,
                EventRegulationDocumentService.versionFor(regular), regular.getRegulationFileName(),
                regular.getRegulationUploadedAt(), EventRegulationDocumentService.Status.AVAILABLE,
                List.of(new EventRegulationDocumentService.Block(2, "第 2 页",
                        "项目：品势\n少年组：出生日期在2012年9月16日至2015年12月31日（含首尾）。"))));
        var business = new MiniappAiEligibilityBusinessService(eligibilityData, limits, units, contests, groups, items,
                participation, mock(EventAthleteUnitClaimMapper.class), mock(SignupIntentionMapper.class),
                new SignupBirthdateOverride(), mock(ProjectCatalogService.class), delegations,
                mock(MiniappAiMeetEligibility.class), false, false);
        var eligibility = new MiniappAiEligibilityService(events, contests, groups, items, documents,
                new MiniappAiRegulationEvidence(), business);

        Clock clock = Clock.fixed(Instant.parse("2025-12-06T04:00:00Z"), MeetService.ZONE);
        var publicEvents = new MiniappAiPublicEventService(events, mock(ContestService.class), mock(ContestGroupService.class),
                items, meetIntegration, clock);
        var privateEvents = new MiniappAiPrivateEventService(events, units, signups, participation, contests, groups,
                items, meetService, sensitive, clock);
        eventAnswers = new MiniappAiEventAnswers(publicEvents, privateEvents, events, eligibility);
        guidance = mock(MiniappAiGuidanceService.class);
        when(guidance.build(any(), any(), anyString())).thenReturn(new MiniappAiGuidanceService.Guidance(
                "请提供赛事和报名问题。", List.of(), null, true));
        for (User account : List.of(administrator, athlete, otherAdministrator)) {
            when(users.findByUsernameOrPhone(account.getUsername())).thenReturn(account);
        }
    }

    MockMvc http() {
        var filter = new JwtAuthenticationFilter();
        ReflectionTestUtils.setField(filter, "jwtUtils", jwt);
        ReflectionTestUtils.setField(filter, "userMapper", users);
        var assistant = new MiniappAiAssistantService(shared, guidance, rosters, eventAnswers,
                new MiniappAiConversationStore(), sensitive, model, metrics);
        return MockMvcBuilders.standaloneSetup(new AiAssistantController(shared, assistant, knowledge,
                        new AuthUserResolver(), new RequestRateLimiter()))
                .setControllerAdvice(new GlobalExceptionHandler(), new ApiResponseMetricsAdvice(metrics))
                .addFilters(new MiniappAiRequestMetricsFilter(metrics), filter)
                .build();
    }

    String token(String name) {
        return jwt.generateToken(name, "user");
    }

    @Override
    public void close() {
        shared.shutdown();
        metrics.close();
    }

    private static Event event(long id, String name, String location, String start, String deadline, boolean meet) {
        var event = new Event();
        event.setId(id);
        event.setName(name);
        event.setLocation(location);
        event.setAuditStatus("approved");
        event.setStatus("open");
        event.setRegistrationMode(meet ? "SPORTS_MEET" : "STANDARD");
        event.setGameStart(LocalDateTime.parse(start));
        event.setSignupStart(LocalDateTime.parse("2025-12-01T09:00:00"));
        event.setSignupEnd(LocalDateTime.parse(deadline));
        return event;
    }

    private static ContestGroup group(long id, String name) {
        var group = new ContestGroup();
        group.setId(id);
        group.setEventId(EVENT);
        group.setContestId(20L);
        group.setName(name);
        return group;
    }

    private static Signup signup(long id, long unitId, String status) {
        var signup = new Signup();
        signup.setId(id);
        signup.setUnitId(unitId);
        signup.setEventId(EVENT);
        signup.setStatus(status);
        return signup;
    }

    private static User user(long id, long unitId, String name, String type) {
        var user = new User();
        user.setId(id);
        user.setUnitId(unitId);
        user.setUsername(name);
        user.setRole("user");
        user.setUserType(type);
        user.setEnabled(1);
        return user;
    }

    private static Map<String, Object> score(String project, String round, String name, String result) {
        return Map.of("eventName", project, "round", round, "group", "1", "name", name, "unit", "合成学校",
                "roundRank", 1, "groupRank", 1, "status", "VALID", "result", result);
    }

    private static JwtUtils testJwt() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return new JwtUtils(Base64.getEncoder().encodeToString(key));
    }
}
