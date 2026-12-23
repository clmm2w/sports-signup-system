package com.example.signupbackend.service.impl;

import com.example.signupbackend.config.JwtAuthenticationFilter;
import com.example.signupbackend.service.BadgeExportTaskService;
import com.example.signupbackend.service.SignupParticipantNumberService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// Run only on a disposable loopback MySQL instance with an empty wechat_auth_test schema.
@EnabledIfSystemProperty(named = "wechat.test.url", matches = "jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/wechat_auth_test")
@SpringBootTest(properties = {
        "spring.config.import=", "spring.flyway.enabled=true", "spring.sql.init.mode=never",
        "spring.datasource.url=${wechat.test.url}", "spring.datasource.username=root", "spring.datasource.password=",
        "app.jwt.secret=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "app.ai.api-key=", "aliyun.oss.access-key-id=", "aliyun.oss.access-key-secret=",
        "aliyun.sms.access-key-id=", "aliyun.sms.access-key-secret=", "WECHAT_MINI_APP_SECRET="
})
class WechatLoginIntegrationTest {
    @MockitoBean SignupParticipantNumberService participantNumbers;
    @MockitoBean BadgeExportTaskService badgeExportTasks;
    @MockitoBean(name = "taskScheduler") TaskScheduler taskScheduler;
    @Autowired WebApplicationContext context;
    @Autowired JwtAuthenticationFilter filter;
    @Autowired JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();
    private MockMvc mvc;

    @TestConfiguration
    static class LocalWechat {
        @Bean @Primary
        WechatClient testWechatClient() {
            return new WechatClient("local-only", "") {
                @Override String openId(String code) { return code; }
                @Override String phone(String code) { return code; }
            };
        }
    }

    @Test
    void registerLoginUnbindAndRebindPreserveTheSameUnitAndUser() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(filter).build();
        String wx = UUID.randomUUID().toString();
        String phone = "138" + ThreadLocalRandom.current().nextInt(10000000, 100000000);
        String password = UUID.randomUUID().toString();
        String ticket = request("wechat/login", Map.of("code", wx)).required("ticket").asText();
        JsonNode verified = request("wechat/phone", Map.of("code", phone, "ticket", ticket));
        assertFalse(verified.required("exists").asBoolean());
        var form = Map.of("ticket", verified.required("ticket").asText(), "phone", "13900000000",
                "password", password, "realName", "测试老师", "unitName", "测试单位-" + wx,
                "area", "测试地区", "address", "测试地址");
        var created = request("wechat/register", form);
        var user = created.required("user");
        long uid = user.required("id").asLong();
        long unitId = created.required("unit").required("id").asLong();
        assertEquals(phone, user.required("username").asText());
        assertEquals("unit_admin", user.required("userType").asText());
        assertFalse(user.has("password"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM user_unit_binding WHERE user_id=? AND unit_id=? AND status='active'", Integer.class, uid, unitId));
        request("wechat/register", form, null, 400);
        var login = request("wechat/login", Map.of("code", wx));
        assertEquals(uid, login.at("/user/id").asLong());
        var credentials = Map.of("username", phone, "password", password);
        assertEquals(unitId, request("login", credentials).at("/unit/id").asLong());
        String token = login.required("token").asText();
        request("wechat/unbind", Map.of("password", "wrong"), token, 400);
        assertEquals(uid, request("wechat/login", Map.of("code", wx)).at("/user/id").asLong());
        request("wechat/unbind", Map.of("password", password), token, 200);
        assertEquals(uid, request("login", credentials).at("/user/id").asLong());
        String next = request("wechat/login", Map.of("code", wx)).required("ticket").asText();
        JsonNode old = request("wechat/phone", Map.of("code", phone, "ticket", next));
        assertTrue(old.required("exists").asBoolean());
        String bindTicket = old.required("ticket").asText();
        request("wechat/bind", Map.of("ticket", bindTicket, "username", phone, "password", "wrong"), null, 400);
        var bound = request("wechat/bind", Map.of("ticket", bindTicket, "username", phone, "password", password));
        assertEquals(uid, bound.at("/user/id").asLong());
        assertEquals(unitId, request("wechat/login", Map.of("code", wx)).at("/unit/id").asLong());
    }

    private JsonNode request(String path, Map<String, String> body) throws Exception {
        return request(path, body, null, 200);
    }

    private JsonNode request(String path, Map<String, String> body, String token, int expected) throws Exception {
        var req = post("/api/user/" + path).contextPath("/api")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        if (token != null) req.header("Authorization", "Bearer " + token);
        var response = mvc.perform(req).andReturn().getResponse();
        JsonNode result = json.readTree(response.getContentAsByteArray());
        assertEquals(expected, result.required("code").asInt(), () -> path + " " + result.path("message").asText());
        return result.path("data");
    }
}
