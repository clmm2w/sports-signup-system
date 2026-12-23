package com.example.signupbackend.builder;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventDelegationRuleService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.ContestService;
import com.example.signupbackend.service.BadgeExportTaskService;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.TeamScoringService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.UUID;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Uses a disposable local schema and disables external services by default. */
@SpringBootTest(properties = {
        "spring.config.import=", "spring.flyway.enabled=true", "spring.sql.init.mode=never",
        "app.ai.api-key=", "app.ai.builder-model-enabled=false",
        "app.jwt.secret=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "aliyun.oss.access-key-id=", "aliyun.oss.access-key-secret=",
        "aliyun.sms.access-key-id=", "aliyun.sms.access-key-secret="
})
abstract class BuilderDatabaseFixture {
    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry registry) {
        String url = "jdbc:mysql://127.0.0.1:" + Integer.getInteger("builder.mysql.port")
                + "/event_builder_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true";
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "builder");
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("BUILDER_TEST_DB_PASSWORD",""));
    }

    @Autowired SignupService signups;
    @Autowired TeamScoringService scoring;
    @Autowired EventService events;
    @Autowired EventDelegationRuleService delegations;
    @Autowired ContestService contests;
    @Autowired tools.jackson.databind.ObjectMapper json;
    @MockitoBean BadgeExportTaskService exportTasks;
    @MockitoBean(name = "taskScheduler") TaskScheduler scheduler;
    @Autowired JdbcTemplate jdbc;
    @Autowired EventBuilderService builder;
    @Autowired DraftStore store;
    final String suffix = UUID.randomUUID().toString();
    final User user = new User();

    @BeforeEach
    void prepare() {
        assertEquals("event_builder_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
        String username = "test-" + suffix;
        jdbc.update("INSERT INTO user(username,nickname,password,role) VALUES(?,?,'unused','organizer')",username,"测试编排员");
        user.setId(jdbc.queryForObject("SELECT id FROM user WHERE username=?",Long.class,username));
        user.setRole("organizer");
        user.setEnabled(1);
        for (var p : CAPS.projects()) jdbc.update("INSERT IGNORE INTO project_catalog(code,name,signup_type) VALUES (?,?,?)",
                p.getCode(), p.getName(), p.getSignupTypes().get(0));
    }

    int countItems(long eventId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM contest_group_item i
                  JOIN contest_group g ON i.contest_group_id=g.id WHERE g.event_id=?
                """,Integer.class,eventId);
    }
}
