package com.example.signupbackend.service;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.EventStaffMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "event-staff.test.url",
        matches = "jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/event_staff_test(?:\\?.*)?")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Timeout(30)
class EventStaffIntegrationTest {
    private static final String OSS_BASE = "https://images.example.test";
    private static final AtomicLong IDS = new AtomicLong(System.currentTimeMillis() % 100000000);
    private static final User ADMIN = user(1L, "admin", 1);
    private static final User ASSIGNED = user(21L, "organizer", 1);
    private static final User CREATOR = user(22L, "organizer", 1);

    private AnnotationConfigApplicationContext context;
    private JdbcTemplate jdbc;
    private EventStaffService service;
    private long eventId;
    private long otherEventId;

    @BeforeAll
    void migrateIsolatedDatabase() {
        Flyway.configure().dataSource(url(), "root", "").load().migrate();
        context = new AnnotationConfigApplicationContext(Config.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        service = context.getBean(EventStaffService.class);
    }

    @BeforeEach
    void seedEvents() {
        eventId = insertEvent("STANDARD");
        otherEventId = insertEvent("SPORTS_MEET");
    }

    @AfterEach
    void deleteEvents() {
        jdbc.update("DELETE FROM event WHERE id IN (?,?)", eventId, otherEventId);
    }

    @AfterAll
    void closeContext() {
        if (context != null) context.close();
    }

    @Test
    void allowsAdminAndEventManagersAndScopesRolesToTheEvent() {
        var role = service.saveRole(eventId, null, "　裁判长 ", ASSIGNED);
        assertEquals("裁判长", role.getName());
        assertEquals(role, service.getRoster(eventId, ADMIN).roles().get(0));
        assertEquals(role, service.getRoster(eventId, CREATOR).roles().get(0));
        assertThrows(SecurityException.class, () -> service.getRoster(eventId, user(99L, "organizer", 1)));
        assertThrows(SecurityException.class, () -> service.getRoster(eventId, user(21L, "user", 1)));
        assertThrows(SecurityException.class, () -> service.getRoster(eventId, user(1L, "admin", 0)));
        assertThrows(IllegalArgumentException.class, () -> service.getRoster(otherEventId, ADMIN));
        assertThrows(EventStaffService.ConflictException.class,
                () -> service.saveRole(eventId, null, "裁判长", ADMIN));
        assertThrows(IllegalArgumentException.class, () -> service.saveRole(eventId, null, "长".repeat(21), ADMIN));

        jdbc.update("UPDATE event SET registration_mode = 'STANDARD' WHERE id = ?", otherEventId);
        assertEquals("裁判长", service.saveRole(otherEventId, null, "裁判长", ADMIN).getName());
        var input = new EventStaffService.MemberInput("张三", role.getId(), null);
        assertThrows(IllegalArgumentException.class, () -> service.saveMember(otherEventId, null, input, ADMIN));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO event_staff_member(event_id,role_id,name) VALUES (?,?,?)", otherEventId, role.getId(), "张三"));
    }

    @Test
    void updatesRosterAndCascadesEventDeletion() {
        var role = service.saveRole(eventId, null, "检录员", ADMIN);
        String keySuffix = "/2026/11/123-468b54a2-7f39-4f81-89cc-8c286afc83fd.jpg";
        var wrongPhoto = new EventStaffService.MemberInput("张三", role.getId(),
                OSS_BASE + "/event-staff/" + otherEventId + keySuffix);
        assertThrows(IllegalArgumentException.class, () -> service.saveMember(eventId, null, wrongPhoto, ASSIGNED));
        String photo = OSS_BASE + "/event-staff/" + eventId + keySuffix;
        var member = service.saveMember(eventId, null, new EventStaffService.MemberInput(" 张三 ", role.getId(), photo), ASSIGNED);
        assertEquals("张三", member.getName());
        assertEquals(photo, service.getRoster(eventId, CREATOR).members().get(0).getPhotoUrl());
        assertThrows(EventStaffService.ConflictException.class, () -> service.deleteRole(eventId, role.getId(), ADMIN));

        service.saveRole(eventId, role.getId(), "副检录长", CREATOR);
        assertEquals("副检录长", service.getRoster(eventId, ADMIN).members().get(0).getRoleName());
        var replacement = service.saveRole(eventId, null, "裁判长", ADMIN);
        service.saveMember(eventId, member.getId(), new EventStaffService.MemberInput("张三", replacement.getId(), null), ADMIN);
        service.deleteRole(eventId, role.getId(), CREATOR);
        assertEquals(replacement.getId(), service.getRoster(eventId, ADMIN).members().get(0).getRoleId());

        jdbc.update("DELETE FROM event WHERE id = ?", eventId);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM event_staff_role WHERE event_id = ?", Integer.class, eventId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM event_staff_member WHERE event_id = ?", Integer.class, eventId));
    }

    @Test
    void roleDeletionWaitsForConcurrentAssignmentAndPreservesTheMember() throws Exception {
        var role = service.saveRole(eventId, null, "检录员", ADMIN);
        TransactionTemplate transaction = new TransactionTemplate(context.getBean(DataSourceTransactionManager.class));
        CountDownLatch assigned = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<?> writer = workers.submit(() -> transaction.executeWithoutResult(status -> {
                service.saveMember(eventId, null, new EventStaffService.MemberInput("张三", role.getId(), null), ASSIGNED);
                assigned.countDown();
                await(release);
            }));
            Future<?> deleting;
            try {
                assertTrue(assigned.await(5, TimeUnit.SECONDS));
                deleting = workers.submit(() -> service.deleteRole(eventId, role.getId(), ADMIN));
                assertThrows(TimeoutException.class, () -> deleting.get(300, TimeUnit.MILLISECONDS));
            } finally {
                release.countDown();
            }
            writer.get(5, TimeUnit.SECONDS);
            ExecutionException error = assertThrows(ExecutionException.class, () -> deleting.get(5, TimeUnit.SECONDS));
            assertInstanceOf(EventStaffService.ConflictException.class, error.getCause());
        } finally {
            workers.shutdownNow();
        }
        var member = service.getRoster(eventId, ADMIN).members().get(0);
        service.deleteMember(eventId, member.getId(), ASSIGNED);
        service.deleteRole(eventId, role.getId(), ADMIN);
        assertTrue(service.getRoster(eventId, ADMIN).roles().isEmpty());
    }

    private long insertEvent(String mode) {
        long id = IDS.incrementAndGet();
        jdbc.update("""
                INSERT INTO event (id, registration_mode, name, date, location, status, host, signup_start,
                    signup_end, game_start, game_end, contact, organizer_id, creator_id, audit_status)
                VALUES (?, ?, '人员测试', DATE_ADD(CURRENT_DATE, INTERVAL 2 DAY), '测试', 'open', '测试', NOW(),
                    DATE_ADD(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 2 DAY),
                    DATE_ADD(NOW(), INTERVAL 3 DAY), '测试', ?, ?, 'approved')
                """, id, mode, ASSIGNED.getId(), CREATOR.getId());
        return id;
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private static String url() {
        return System.getProperty("event-staff.test.url");
    }

    private static User user(long id, String role, int enabled) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setEnabled(enabled);
        return user;
    }

    @TestConfiguration
    @EnableTransactionManagement
    static class Config {
        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(url(), "root", "");
        }

        @Bean
        DataSourceTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
            var mybatis = new org.apache.ibatis.session.Configuration();
            mybatis.setMapUnderscoreToCamelCase(true);
            mybatis.addMapper(EventMapper.class);
            mybatis.addMapper(EventStaffMapper.class);
            var factory = new SqlSessionFactoryBean();
            factory.setDataSource(dataSource);
            factory.setConfiguration(mybatis);
            return factory.getObject();
        }

        @Bean
        EventStaffService staffService(SqlSessionFactory factory) {
            SqlSessionTemplate session = new SqlSessionTemplate(factory);
            return new EventStaffService(session.getMapper(EventMapper.class), session.getMapper(EventStaffMapper.class), OSS_BASE);
        }
    }
}
