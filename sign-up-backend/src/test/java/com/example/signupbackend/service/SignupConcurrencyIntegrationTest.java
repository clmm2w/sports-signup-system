package com.example.signupbackend.service;

import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupAmendment;
import com.example.signupbackend.entity.SignupSubmissionRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.service.impl.EventAthleteUnitClaimServiceImpl;
import com.example.signupbackend.service.impl.EventDelegationRuleServiceImpl;
import com.example.signupbackend.service.impl.SignupParticipantServiceImpl;
import com.example.signupbackend.service.impl.SignupDetailServiceImpl;
import com.example.signupbackend.service.impl.SignupServiceImpl;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/** Opt-in: migrations/writes are permitted ONLY on an isolated local test database. */
@EnabledIfSystemProperty(named = "signup.lock-test.url",
        matches = "jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/signup_lock_test(?:\\?.*)?")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Timeout(30)
class SignupConcurrencyIntegrationTest {
    private static final String DB_USER = System.getenv().getOrDefault("SIGNUP_LOCK_TEST_DB_USER", "root");
    private static final String DB_PASSWORD = System.getenv().getOrDefault("SIGNUP_LOCK_TEST_DB_PASSWORD", "");
    private static final AtomicLong IDS = new AtomicLong(System.currentTimeMillis() % 100000000);
    private AnnotationConfigApplicationContext context;
    private JdbcTemplate jdbc;
    private SignupService service;
    private TransactionTemplate transaction;
    private ExecutorService workers;
    private long eventId;

    @BeforeAll
    void openIsolatedDatabase() {
        Flyway.configure().dataSource(url(), DB_USER, DB_PASSWORD).load().migrate();
        context = new AnnotationConfigApplicationContext(Config.class);
        jdbc = context.getBean(JdbcTemplate.class);
        service = context.getBean(SignupService.class);
        transaction = new TransactionTemplate(context.getBean(DataSourceTransactionManager.class));
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @BeforeEach
    void seedEvent() {
        workers = Executors.newFixedThreadPool(8);
        eventId = IDS.incrementAndGet();
        jdbc.update("INSERT INTO `user` (id,username,password,nickname,role) VALUES (?,?,?,?,?)",
                eventId, "lock-test-" + eventId, "unused", "测试管理员", "admin");
        jdbc.update("INSERT INTO event (id,name,date,location,status,host,signup_start,signup_end,"
                        + "game_start,game_end,contact,creator_id,audit_status) "
                        + "VALUES (?, '并发测试',DATE_ADD(CURRENT_DATE,INTERVAL 2 DAY),'测试','open','测试',NOW(),"
                        + "DATE_ADD(NOW(),INTERVAL 1 DAY),DATE_ADD(NOW(),INTERVAL 2 DAY),"
                        + "DATE_ADD(NOW(),INTERVAL 3 DAY),'测试',?,'approved')", eventId, eventId);
        jdbc.update("INSERT INTO contest (id,event_id,name) VALUES (?,?,'测试项目')", eventId, eventId);
        jdbc.update("INSERT INTO contest_group (id,contest_id,event_id,name,years,male_items,female_items) "
                + "VALUES (?,?,?,'不限年龄','-','测试项','测试项')", eventId, eventId, eventId);
        jdbc.update("INSERT INTO contest_group_item (contest_group_id,signup_type,gender_scope,item_name) "
                + "VALUES (?,'individual','all','测试项')", eventId);
    }

    @AfterEach
    void stopWorkers() throws Exception {
        workers.shutdownNow();
        assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS));
    }

    @AfterAll
    void closeContext() {
        if (context != null) context.close();
    }

    @Test
    void projectLimitCountsDistinctAthletesAcrossDelegationsAndAllowsDifferentItems() {
        var contests = context.getBean(com.example.signupbackend.mapper.ContestMapper.class);
        var contest = contests.findById(eventId);
        assertFalse(contest.getAllowMultipleItems());
        assertNull(contest.getMaxAthletesPerUnit());
        jdbc.update("INSERT INTO event_delegation_rule(event_id,delegation_no,max_athletes) VALUES (?,1,30)", eventId);
        jdbc.update("INSERT INTO contest_group_item (contest_group_id,signup_type,gender_scope,item_name) "
                + "VALUES (?,'individual','all','第二项')", eventId);
        var request = request("project-first");
        var first = request.getItems().get(0);
        var extra = item(first.getAthleteIds().get(0));
        extra.setItem("第二项");
        var second = item(addAthlete(request.getUnitId(), "project-second"));
        second.setDelegationNo(2);
        request.setItems(List.of(first, extra));
        assertThrows(IllegalArgumentException.class, () -> service.saveFullSignup(request, admin()));
        contest.setMaxAthletesPerUnit(2);
        contest.setAllowMultipleItems(true);
        contests.update(contest);
        request.setItems(List.of(first, second));
        service.saveFullSignup(request, admin());
        var eligibility = context.getBean(com.example.signupbackend.mapper.MiniappAiEligibilityMapper.class);
        assertTrue(eligibility.alreadyRegistered(eventId, request.getUnitId(), eventId, "individual",
                first.getAthleteIds(), 1, first.getItem()));
        assertFalse(eligibility.alreadyRegistered(eventId, request.getUnitId(), eventId, "individual",
                first.getAthleteIds(), 1, extra.getItem()));
        assertEquals(2, eligibility.projectAthleteIds(eventId, request.getUnitId(), eventId).size());
        request.setItems(List.of(extra));
        service.appendOrCreateFullSignup(request, admin());
        assertThrows(IllegalArgumentException.class, () -> service.appendOrCreateFullSignup(request, admin()));
        request.setItems(List.of(item(addAthlete(request.getUnitId(), "project-third"))));
        var error = assertThrows(IllegalArgumentException.class, () -> service.appendOrCreateFullSignup(request, admin()));
        assertTrue(error.getMessage().contains("每单位最多可报 2 名运动员"), error.getMessage());
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM signup_detail d JOIN signup s ON s.id=d.signup_id "
                + "WHERE s.event_id=?", Integer.class, eventId));
    }

    @Test
    void appendHonorsUnitAndDelegationLimitsAndDoesNotLeavePartialMembers() {
        jdbc.update("UPDATE event SET max_athletes_per_unit=3, max_delegations=2, require_previous_full=1 WHERE id=?", eventId);
        jdbc.update("INSERT INTO event_delegation_rule(event_id,delegation_no,max_athletes) VALUES (?,1,2)", eventId);
        jdbc.update("UPDATE contest SET max_athletes_per_delegation=2 WHERE id=?", eventId);
        var request = request("quota-first");
        long unit = request.getUnitId();
        service.saveFullSignup(request, admin());
        var second = item(addAthlete(unit, "quota-second"));
        var third = item(addAthlete(unit, "quota-third"));
        third.setDelegationNo(2);
        request.setItems(List.of(third));
        var shortTeam = assertThrows(IllegalArgumentException.class, () -> service.appendOrCreateFullSignup(request, admin()));
        assertTrue(shortTeam.getMessage().contains("报满"), shortTeam.getMessage());
        request.setItems(List.of(second, third));
        service.appendOrCreateFullSignup(request, admin());
        var fourth = item(addAthlete(unit, "quota-fourth"));
        fourth.setDelegationNo(2);
        request.setItems(List.of(fourth));
        var full = assertThrows(IllegalArgumentException.class, () -> service.appendOrCreateFullSignup(request, admin()));
        assertTrue(full.getMessage().contains("每单位最多可报 3"), full.getMessage());
        assertEquals(3, count("signup_participant"));
        assertEquals(3, count("event_athlete_unit_claim"));
    }

    @Test
    void projectQuotaAndExclusiveGroupApplyToAppendsAgainstExistingEntries() {
        jdbc.update("INSERT INTO event_delegation_rule(event_id,delegation_no,max_athletes) VALUES (?,1,30)", eventId);
        jdbc.update("UPDATE contest SET max_athletes_per_delegation=1, exclusive_group='不可兼报' WHERE id=?", eventId);
        long other = IDS.incrementAndGet();
        jdbc.update("INSERT INTO contest(id,event_id,name,exclusive_group) VALUES (?,?,'另一个项目','不可兼报')", other, eventId);
        jdbc.update("INSERT INTO contest_group(id,contest_id,event_id,name,years,male_items,female_items) "
                + "VALUES (?,?,?,'不限年龄','-','测试项','测试项')", other, other, eventId);
        jdbc.update("INSERT INTO contest_group_item(contest_group_id,signup_type,gender_scope,item_name) "
                + "VALUES (?,'individual','all','测试项')", other);
        var request = request("exclusive-first");
        var firstId = request.getItems().get(0).getAthleteIds().get(0);
        service.saveFullSignup(request, admin());
        var eligibility = context.getBean(com.example.signupbackend.mapper.MiniappAiEligibilityMapper.class);
        assertTrue(eligibility.hasExclusiveConflict(eventId, request.getUnitId(), other, "不可兼报", List.of(firstId)));
        assertFalse(eligibility.hasExclusiveConflict(eventId, request.getUnitId(), eventId, "不可兼报", List.of(firstId)));
        assertFalse(eligibility.hasExclusiveConflict(eventId, request.getUnitId(), other, "另一组", List.of(firstId)));
        assertEquals(List.of(firstId), eligibility.delegationProjectAthleteIds(eventId, request.getUnitId(), eventId, 1));
        assertTrue(eligibility.delegationProjectAthleteIds(eventId, request.getUnitId(), eventId, 2).isEmpty());
        var otherProject = item(firstId);
        otherProject.setContestGroupId(other);
        request.setItems(List.of(otherProject));
        var exclusive = assertThrows(IllegalArgumentException.class, () -> service.appendOrCreateFullSignup(request, admin()));
        assertTrue(exclusive.getMessage().contains("不得兼报"), exclusive.getMessage());
        var second = item(addAthlete(request.getUnitId(), "exclusive-second"));
        request.setItems(List.of(second));
        var full = assertThrows(IllegalArgumentException.class, () -> service.appendOrCreateFullSignup(request, admin()));
        assertTrue(full.getMessage().contains("每支代表队最多可报 1"), full.getMessage());
        assertEquals(1, count("signup_participant"));
        assertEquals(1, count("event_athlete_unit_claim"));
        second.setDelegationNo(2);
        service.appendOrCreateFullSignup(request, admin());
        assertEquals(2, count("signup_participant"));
    }

    @Test
    void individualLimitCountsExistingEntriesAndRollsBackAnOverLimitAppend() {
        jdbc.update("UPDATE contest_group_item SET gender_scope='male', max_athletes_per_unit=1 "
                + "WHERE contest_group_id=?", eventId);
        SignupSubmissionRequest request = request("limit-individual-first");
        Signup saved = service.saveFullSignup(request, admin());
        long second = addAthlete(request.getUnitId(), "limit-individual-second");
        request.setItems(List.of(item(second)));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.appendOrCreateFullSignup(request, admin()));
        assertTrue(error.getMessage().contains("每单位最多可报 1 名运动员"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM signup_detail WHERE signup_id=?",
                Integer.class, saved.getId()));
        assertEquals(1, count("signup_participant"));
        assertEquals("pending", service.getSignupById(saved.getId()).getStatus());
    }

    @Test
    void teamLimitCountsAcrossLevelsAndKeepsMaleAndFemaleCountsSeparate() {
        jdbc.update("UPDATE contest_group SET max_male_teams_per_unit=1, max_female_teams_per_unit=1 WHERE id=?",
                eventId);
        jdbc.update("INSERT INTO contest_group_item (contest_group_id,signup_type,gender_scope,item_name,min_members,max_members) "
                + "VALUES (?,'team','male','男子甲项',3,5),(?,'team','male','男子乙项',3,5),"
                + "(?,'team','female','女子项',3,5)", eventId, eventId, eventId);

        SignupSubmissionRequest request = request("limit-team-unused");
        request.setItems(List.of(
                teamItem(request.getUnitId(), "男子甲项", "男"),
                teamItem(request.getUnitId(), "女子项", "女")));
        Signup saved = service.saveFullSignup(request, admin());
        var eligibility = context.getBean(com.example.signupbackend.mapper.MiniappAiEligibilityMapper.class);
        assertEquals(6, eligibility.delegationProjectAthleteIds(eventId, request.getUnitId(), eventId, 1).size());
        var changed = teamItem(request.getUnitId(), "男子乙项", "男");
        var roster = new ArrayList<>(changed.getAthleteIds());
        roster.set(0, request.getItems().get(0).getAthleteIds().get(0));
        assertFalse(eligibility.alreadyRegistered(eventId, request.getUnitId(), eventId, "team", roster, 3, "男子乙项"));
        jdbc.update("UPDATE contest SET deduplicate_by_member=1 WHERE id=?", eventId);
        assertTrue(eligibility.alreadyRegistered(eventId, request.getUnitId(), eventId, "team", roster, 3, "男子乙项"));
        request.setItems(List.of(changed));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.appendOrCreateFullSignup(request, admin()));
        assertTrue(error.getMessage().contains("男子不限年龄团体：每单位最多可报 1 支队伍"));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM signup_detail WHERE signup_id=?",
                Integer.class, saved.getId()));
        assertEquals(2, count("signup_participant"));
    }

    @Test
    void differentUnitsCompleteWhileAnotherRegistrationTransactionIsStillOpen() throws Exception {
        SignupSubmissionRequest first = request("identity-a");
        SignupSubmissionRequest second = request("identity-b");
        CountDownLatch saved = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<Signup> held = holdSubmission(first, saved, release, false);
        try {
            awaitSaved(saved, held);
            Signup independent = workers.submit(() -> service.saveFullSignup(second, admin())).get(5, TimeUnit.SECONDS);
            assertEquals("pending", independent.getStatus());
            assertFalse(held.isDone(), "independent registration must finish before the first commits");
        } finally {
            release.countDown();
        }
        held.get(5, TimeUnit.SECONDS);
        assertEquals(2, count("signup"));
        assertEquals(2, count("signup_participant"));
    }

    @Test
    void sameUnitWaitsThenRejectsDuplicateSubmission() throws Exception {
        SignupSubmissionRequest request = request("same-unit");
        CountDownLatch saved = new CountDownLatch(1), release = new CountDownLatch(1);
        Future<Signup> held = holdSubmission(request, saved, release, false);
        Future<Signup> duplicate;
        try {
            awaitSaved(saved, held);
            duplicate = workers.submit(() -> service.saveFullSignup(request, admin()));
            assertThrows(TimeoutException.class, () -> duplicate.get(300, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        held.get(5, TimeUnit.SECONDS);
        ExecutionException error = assertThrows(ExecutionException.class, () -> duplicate.get(5, TimeUnit.SECONDS));
        assertInstanceOf(IllegalArgumentException.class, error.getCause());
        assertTrue(error.getCause().getMessage().contains("待审核报名"));
        assertEquals(1, count("signup"));
    }

    @Test
    void sharedIdentityWaitsThenRejectsOtherUnitWithoutPartialWrites() throws Exception {
        SignupSubmissionRequest first = request("shared-identity");
        SignupSubmissionRequest second = request("shared-identity");
        CountDownLatch saved = new CountDownLatch(1), release = new CountDownLatch(1);
        Future<Signup> held = holdSubmission(first, saved, release, false);
        Future<Signup> competing;
        try {
            awaitSaved(saved, held);
            competing = workers.submit(() -> service.saveFullSignup(second, admin()));
            assertThrows(TimeoutException.class, () -> competing.get(300, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        held.get(5, TimeUnit.SECONDS);
        ExecutionException error = assertThrows(ExecutionException.class, () -> competing.get(5, TimeUnit.SECONDS));
        assertTrue(error.getCause().getMessage().contains("代表其他单位"));
        assertEquals(1, count("signup"));
        assertEquals(1, count("signup_participant"));
        assertEquals(1, count("event_athlete_unit_claim"));
    }

    @Test
    void rollbackReleasesIdentityAndDoesNotReuseAllocatedNumber() throws Exception {
        SignupSubmissionRequest first = request("rollback-identity");
        SignupSubmissionRequest second = request("rollback-identity");
        CountDownLatch saved = new CountDownLatch(1), release = new CountDownLatch(1);
        Future<Signup> held = holdSubmission(first, saved, release, true);
        Future<Signup> competing;
        try {
            awaitSaved(saved, held);
            competing = workers.submit(() -> service.saveFullSignup(second, admin()));
            assertThrows(TimeoutException.class, () -> competing.get(300, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        held.get(5, TimeUnit.SECONDS);
        competing.get(5, TimeUnit.SECONDS);
        assertEquals(1, count("signup"));
        assertEquals("002", jdbc.queryForObject("SELECT participant_number FROM signup_participant WHERE event_id=?",
                String.class, eventId));
    }

    @Test
    void concurrentUnitsReceiveUniqueNumbers() throws Exception {
        List<SignupSubmissionRequest> requests = new ArrayList<>();
        for (int i = 0; i < 20; i++) requests.add(request("parallel-" + i));
        List<Future<Signup>> results = new ArrayList<>();
        for (var request : requests) results.add(workers.submit(() -> service.saveFullSignup(request, admin())));
        for (var result : results) result.get(15, TimeUnit.SECONDS);
        assertEquals(20, count("signup"));
        assertEquals(20, jdbc.queryForObject("SELECT COUNT(DISTINCT participant_number) "
                + "FROM signup_participant WHERE event_id=?", Integer.class, eventId));
    }

    @Test
    void exhaustedRegistrationPoolDoesNotStarveNumberAllocations() throws Exception {
        CyclicBarrier allConnectionsInUse = new CyclicBarrier(4);
        var numbers = context.getBean(SignupParticipantNumberService.class);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            results.add(workers.submit(() -> transaction.execute(status -> {
                jdbc.queryForObject("SELECT 1", Integer.class);
                try {
                    allConnectionsInUse.await(5, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                return numbers.nextNumber(eventId);
            })));
        }
        for (var result : results) assertNotNull(result.get(10, TimeUnit.SECONDS));
        assertEquals(4L, jdbc.queryForObject("SELECT last_number FROM signup_participant_sequence WHERE event_id=?",
                Long.class, eventId));
    }

    @Test
    void exclusiveEventWriterWaitsForRegistrationToCommit() throws Exception {
        CountDownLatch saved = new CountDownLatch(1), release = new CountDownLatch(1);
        Future<Signup> held = holdSubmission(request("rule-writer"), saved, release, false);
        Future<?> writer;
        try {
            awaitSaved(saved, held);
            writer = workers.submit(() -> transaction.execute(status ->
                    context.getBean(EventMapper.class).findByIdForUpdate(eventId)));
            assertThrows(TimeoutException.class, () -> writer.get(300, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        held.get(5, TimeUnit.SECONDS);
        assertNotNull(writer.get(5, TimeUnit.SECONDS));
    }

    @Test
    void withdrawalReleasesClaimAndOtherUnitCanThenRegister() {
        Signup first = service.saveFullSignup(request("withdraw-identity"), admin());
        service.withdrawSignup(first.getId());
        assertEquals(0, count("event_athlete_unit_claim"));
        service.saveFullSignup(request("withdraw-identity"), admin());
        assertEquals(1, count("event_athlete_unit_claim"));
    }

    @Test
    void amendmentPreservesApprovalAndClaimsUntilAnIdempotentReplacementCommits() {
        SignupSubmissionRequest replacement = request("original-identity");
        long unitId = replacement.getUnitId();
        long originalAthleteId = replacement.getItems().get(0).getAthleteIds().get(0);
        Signup original = service.saveFullSignup(replacement, admin());
        service.auditStatus(original.getId(), "approved", null, eventId);
        Signup approved = service.getSignupById(original.getId());
        User unitAdmin = unitAdmin(unitId);
        jdbc.update("INSERT INTO event_unit_participation(event_id, unit_id, status, confirmed_by, confirmed_at) "
                + "VALUES (?, ?, 'confirmed', ?, NOW())", eventId, unitId, unitAdmin.getId());

        SignupAmendment.View initial = service.getAmendment(approved.getId(), unitAdmin);
        assertEquals("approved", initial.signup().getStatus());
        assertEquals(originalAthleteId, initial.details().get(0).getAthleteId());
        assertNull(initial.draft());
        assertThrows(SecurityException.class, () -> service.getAmendment(approved.getId(), unitAdmin(unitId + 1)));

        long newAthleteId = addAthlete(unitId, "new-identity");
        long extraAthleteId = addAthlete(unitId, "extra-identity");
        replacement.setExistingDetailsLoaded(true);
        replacement.setItems(List.of(item(newAthleteId), item(extraAthleteId)));
        SignupAmendment.Draft draft = service.saveAmendment(approved.getId(),
                new SignupAmendment.DraftWrite(approved.getRevision(), 0L, replacement), unitAdmin);
        assertEquals(1L, draft.draftRevision());
        assertEquals("amendment", service.getDraftSummaries(eventId, unitAdmin).get(0).kind());
        assertFalse(service.getDraftSummaries(eventId, unitAdmin).get(0).stale());
        assertEquals(1, count("event_athlete_unit_claim"));

        jdbc.update("UPDATE contest_group_item SET max_athletes_per_unit=1 WHERE contest_group_id=?", eventId);
        assertThrows(IllegalArgumentException.class, () -> service.resubmitAmendment(approved.getId(),
                new SignupAmendment.Submit(approved.getRevision(), draft.draftRevision(), "test-failed-0001", replacement), unitAdmin));
        assertEquals("approved", service.getSignupById(approved.getId()).getStatus());
        assertEquals(approved.getRevision(), service.getSignupById(approved.getId()).getRevision());
        assertEquals(originalAthleteId, service.getAmendment(approved.getId(), unitAdmin).details().get(0).getAthleteId());
        assertEquals("original-identity", jdbc.queryForObject(
                "SELECT identity_key FROM event_athlete_unit_claim WHERE event_id=?", String.class, eventId));
        assertNotNull(service.getAmendment(approved.getId(), unitAdmin).draft());

        replacement.setItems(List.of(item(newAthleteId)));
        var submit = new SignupAmendment.Submit(approved.getRevision(), draft.draftRevision(), "test-success-0001", replacement);
        assertThrows(SignupConflictException.class, () -> service.resubmitAmendment(approved.getId(),
                new SignupAmendment.Submit(approved.getRevision(), 0L, "test-stale-draft-0001", replacement), unitAdmin));
        Signup saved = service.resubmitAmendment(approved.getId(), submit, unitAdmin);
        assertEquals(approved.getId(), saved.getId());
        assertEquals("pending", saved.getStatus());
        assertNull(saved.getAuditedAt());
        assertTrue(saved.getRevision() > approved.getRevision());
        assertEquals("new-identity", jdbc.queryForObject(
                "SELECT identity_key FROM event_athlete_unit_claim WHERE event_id=?", String.class, eventId));
        assertEquals(saved.getRevision(), service.resubmitAmendment(approved.getId(), submit, unitAdmin).getRevision());
        assertEquals(newAthleteId, service.getAmendment(approved.getId(), unitAdmin).details().get(0).getAthleteId());
        assertNull(service.getAmendment(approved.getId(), unitAdmin).draft());
        assertThrows(SignupConflictException.class,
                () -> service.auditStatus(saved.getId(), "approved", null, eventId, approved.getRevision()));
        assertThrows(SignupConflictException.class,
                () -> service.approveBatch(List.of(saved.getId()), eventId));
        service.approveBatch(List.of(saved.getId()), eventId, java.util.Map.of(saved.getId(), saved.getRevision()));
        assertEquals("approved", service.getSignupById(saved.getId()).getStatus());
    }

    @Test
    void standardDraftAndSubmissionDoNotOverwriteAnotherDevicesDraft() {
        SignupSubmissionRequest request = request("draft-identity");
        User unitAdmin = unitAdmin(request.getUnitId());
        request.setExpectedDraftHash("");
        var first = service.saveDraftSignup(request, unitAdmin);
        SignupAmendment.Summary summary = service.getDraftSummaries(eventId, unitAdmin).get(0);
        assertEquals("standard", summary.kind());
        assertNull(summary.signupId());

        request.setExpectedDraftHash(first.getContentHash());
        request.setDraftState(java.util.Map.of("currentStep", 4));
        var updated = service.saveDraftSignup(request, unitAdmin);
        assertNotEquals(first.getContentHash(), updated.getContentHash());

        request.setExpectedDraftHash(first.getContentHash());
        request.setDraftState(java.util.Map.of("currentStep", 5));
        assertThrows(SignupConflictException.class, () -> service.saveDraftSignup(request, unitAdmin));
        request.setExpectedDraftHash(first.getContentHash());
        assertThrows(SignupConflictException.class, () -> service.saveFullSignup(request, unitAdmin));
        assertEquals(updated.getContentHash(), service.getDraftSignup(eventId, request.getUnitId(), unitAdmin).getContentHash());
        assertEquals(0, count("signup"));
    }

    @Test
    void delegationLimitIsStillEnforced() {
        jdbc.update("INSERT INTO event_delegation_rule(event_id,delegation_no,max_athletes) VALUES (?,1,1)", eventId);
        SignupSubmissionRequest request = request("limit-a");
        long athleteId = addAthlete(request.getUnitId(), "limit-b");
        List<SignupSubmissionRequest.Item> items = new ArrayList<>(request.getItems());
        items.add(item(athleteId));
        request.setItems(items);
        assertThrows(IllegalArgumentException.class, () -> service.saveFullSignup(request, admin()));
        assertEquals(0, count("signup"));
        assertEquals(0, count("event_athlete_unit_claim"));
    }

    @Test
    void oppositeRosterOrdersDoNotDeadlockOrAllowCrossUnitRepresentation() throws Exception {
        SignupSubmissionRequest first = request("overlap-a");
        first.setItems(List.of(first.getItems().get(0), item(addAthlete(first.getUnitId(), "overlap-b"))));
        SignupSubmissionRequest second = request("overlap-b");
        second.setItems(List.of(second.getItems().get(0), item(addAthlete(second.getUnitId(), "overlap-a"))));
        CyclicBarrier start = new CyclicBarrier(2);
        List<Future<Boolean>> results = new ArrayList<>();
        for (var request : List.of(first, second)) {
            results.add(workers.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                try {
                    service.saveFullSignup(request, admin());
                    return true;
                } catch (IllegalArgumentException expected) {
                    assertTrue(expected.getMessage().contains("代表其他单位"));
                    return false;
                }
            }));
        }
        int successes = 0;
        for (var result : results) if (result.get(10, TimeUnit.SECONDS)) successes++;
        assertEquals(1, successes);
        assertEquals(1, count("signup"));
        assertEquals(2, count("event_athlete_unit_claim"));
    }

    @Test
    void ruleChangeWaitsThenValidatesTheJustCommittedRoster() throws Exception {
        SignupSubmissionRequest request = request("rule-a");
        request.setItems(List.of(request.getItems().get(0), item(addAthlete(request.getUnitId(), "rule-b"))));
        CountDownLatch saved = new CountDownLatch(1), release = new CountDownLatch(1);
        Future<Signup> held = holdSubmission(request, saved, release, false);
        var rule = new com.example.signupbackend.entity.EventDelegationRule();
        rule.setDelegationNo(1); rule.setMaxAthletes(1);
        Future<?> writer;
        try {
            awaitSaved(saved, held);
            writer = workers.submit(() -> context.getBean(EventDelegationRuleService.class)
                    .replaceRules(eventId, List.of(rule)));
            assertThrows(TimeoutException.class, () -> writer.get(300, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        held.get(5, TimeUnit.SECONDS);
        ExecutionException error = assertThrows(ExecutionException.class, () -> writer.get(5, TimeUnit.SECONDS));
        assertInstanceOf(IllegalArgumentException.class, error.getCause());
        assertTrue(error.getCause().getMessage().contains("不能将上限调整"));
        assertEquals(1, count("signup"));
    }

    private Future<Signup> holdSubmission(SignupSubmissionRequest request, CountDownLatch saved,
                                          CountDownLatch release, boolean rollback) {
        return workers.submit(() -> transaction.execute(status -> {
            Signup result = service.saveFullSignup(request, admin());
            saved.countDown();
            try {
                if (!release.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("test release timed out");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            if (rollback) status.setRollbackOnly();
            return result;
        }));
    }

    private void awaitSaved(CountDownLatch saved, Future<?> held) throws Exception {
        if (!saved.await(5, TimeUnit.SECONDS)) {
            held.get(1, TimeUnit.SECONDS);
            fail("first submission did not reach its hold point");
        }
    }

    private SignupSubmissionRequest request(String identity) {
        long unit = IDS.incrementAndGet();
        jdbc.update("INSERT INTO unit(id,name,type,contact_person,contact_phone,address) "
                + "VALUES (?,?,'测试','测试','00000000000','测试')", unit, "测试单位-" + unit);
        long athlete = addAthlete(unit, identity);
        SignupSubmissionRequest request = new SignupSubmissionRequest();
        request.setEventId(eventId);
        request.setUnitId(unit);
        request.setCoachIds(List.of());
        request.setItems(List.of(item(athlete)));
        return request;
    }

    private long addAthlete(long unit, String identity) {
        long id = IDS.incrementAndGet();
        jdbc.update("INSERT INTO athlete(id,unit_id,name,identity_type,issuing_country,id_card,gender,birthdate) "
                + "VALUES (?,?,'测试运动员','other','CN',?,'男','2010-01-01')", id, unit, identity);
        return id;
    }

    private SignupSubmissionRequest.Item item(long athlete) {
        var item = new SignupSubmissionRequest.Item();
        item.setSignupType("individual");
        item.setAthleteIds(List.of(athlete));
        item.setContestGroupId(eventId);
        item.setItem("测试项");
        return item;
    }

    private SignupSubmissionRequest.Item teamItem(long unit, String level, String gender) {
        List<Long> members = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            long athlete = addAthlete(unit, "team-member-" + IDS.incrementAndGet());
            jdbc.update("UPDATE athlete SET gender=? WHERE id=?", gender, athlete);
            members.add(athlete);
        }
        var item = new SignupSubmissionRequest.Item();
        item.setSignupType("team");
        item.setContestGroupId(eventId);
        item.setItem(level);
        item.setAthleteIds(members);
        return item;
    }

    private User admin() {
        User user = new User();
        user.setId(eventId);
        user.setRole("admin");
        user.setEnabled(1);
        return user;
    }

    private User unitAdmin(long unitId) {
        User user = new User();
        user.setId(eventId);
        user.setRole("user");
        user.setUnitId(unitId);
        user.setEnabled(1);
        return user;
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE event_id=?", Integer.class, eventId);
    }

    private static String url() { return System.getProperty("signup.lock-test.url"); }

    @TestConfiguration
    @EnableTransactionManagement
    @MapperScan("com.example.signupbackend.mapper")
    static class Config {
        @Bean(destroyMethod = "close") HikariDataSource dataSource() {
            HikariDataSource ds = new HikariDataSource();
            ds.setJdbcUrl(url()); ds.setUsername(DB_USER); ds.setPassword(DB_PASSWORD);
            ds.setMaximumPoolSize(4); ds.setMinimumIdle(0);
            return ds;
        }
        @Bean JdbcTemplate jdbcTemplate(HikariDataSource ds) { return new JdbcTemplate(ds); }
        @Bean DataSourceTransactionManager transactionManager(HikariDataSource ds) {
            return new DataSourceTransactionManager(ds);
        }
        @Bean SqlSessionFactory sqlSessionFactory(HikariDataSource ds) throws Exception {
            SqlSessionFactoryBean bean = new SqlSessionFactoryBean(); bean.setDataSource(ds);
            var config = new org.apache.ibatis.session.Configuration(); config.setMapUnderscoreToCamelCase(true);
            bean.setConfiguration(config); return bean.getObject();
        }
        @Bean SignupService signupService() { return new SignupServiceImpl(); }
        @Bean SignupDetailService signupDetailService() { return new SignupDetailServiceImpl(); }
        @Bean SignupBirthdateOverride signupBirthdateOverride() {
            return new SignupBirthdateOverride();
        }
        @Bean SignupParticipantService participantService() { return new SignupParticipantServiceImpl(); }
        @Bean EventAthleteUnitClaimService claimService() { return new EventAthleteUnitClaimServiceImpl(); }
        @Bean SignupEntryLimitService entryLimitService(com.example.signupbackend.mapper.SignupEntryLimitMapper mapper) {
            return new SignupEntryLimitService(mapper);
        }
        @Bean EventDelegationRuleService delegationService(com.example.signupbackend.mapper.EventDelegationRuleMapper rules,
                                                         EventMapper events) {
            return new EventDelegationRuleServiceImpl(rules, events);
        }
        @Bean ProjectCatalogService projectCatalogService() { return mock(ProjectCatalogService.class); }
        @Bean(destroyMethod = "close") SignupParticipantNumberService numberService() {
            return new SignupParticipantNumberService(url(), DB_USER, DB_PASSWORD);
        }
    }
}
