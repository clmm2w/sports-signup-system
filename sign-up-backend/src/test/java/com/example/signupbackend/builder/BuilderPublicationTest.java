package com.example.signupbackend.builder;

import com.example.signupbackend.config.JwtAuthenticationFilter;
import com.example.signupbackend.utils.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

import java.util.List;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Use the HTTP contract and local fixture accounts. Approval releases the event, never the private conversation. */
@EnabledIfSystemProperty(named="builder.mysql.port",matches="[1-9][0-9]{3,4}")
@TestPropertySource(properties="app.ai.builder-enabled=true")
class BuilderPublicationTest extends BuilderDatabaseFixture {
    @Autowired WebApplicationContext context;
    @Autowired JwtAuthenticationFilter filter;
    @Autowired JwtUtils jwt;
    private MockMvc http;
    private String owner, admin, peer, unit;

    @BeforeEach
    void clients() {
        http = MockMvcBuilders.webAppContextSetup(context).addFilter(filter).build();
        owner = jwt.generateToken("test-" + suffix,"organizer");
        admin = createReader("admin");
        peer = createReader("organizer");
        unit = createReader("user");
    }

    private String createReader(String role) {
        String username = role + "-" + suffix;
        jdbc.update("INSERT INTO user(username,nickname,password,role) VALUES(?,?,'unused',?)",
                username,"模拟用户",role);
        return jwt.generateToken(username,role);
    }

    private MockHttpServletResponse read(String resource, String token) throws Exception {
        var request = get("/api" + resource).contextPath("/api");
        if (token != null) request.header("Authorization","Bearer " + token);
        return http.perform(request).andReturn().getResponse();
    }

    private JsonNode data(String resource, String token, int expected) throws Exception {
        var response = read(resource,token);
        var body = json.readTree(response.getContentAsByteArray());
        assertEquals(expected,body.path("code").asInt(), resource);
        return body.path("data");
    }

    @Test
    void eventMetadataIsPrivateThroughReviewAndOriginalDraftStaysPrivateAfterApproval() throws Exception {
        var d = BuilderWorkflowTest.read(FIGHTING + TEAM_EVENT);
        d.plan.name += suffix;
        jdbc.update("UPDATE user SET nickname='' WHERE id=?",user.getId());
        byte[] document = {10,11,12};
        var draft = store.insert(user.getId(),"隔离规程.pdf",document,d);
        long event = builder.commit(user,draft.id(),new EventPlanWriter.Confirmation(1,true,true,null),s -> {}).eventId();
        var contest = jdbc.queryForObject("SELECT MIN(id) FROM contest WHERE event_id=?",Long.class,event);
        var group = jdbc.queryForObject("SELECT MIN(id) FROM contest_group WHERE event_id=?",Long.class,event);
        var details = List.of("/event/detail/" + event, "/event/" + event + "/delegation-rules",
                "/contest/list?eventId=" + event, "/contest/detail/" + contest, "/contest/scoring/" + event,
                "/contest-group/list?eventId=" + event, "/contest-group/detail/" + group,
                "/contest-group-item/list?eventId=" + event);
        var regulation = "/event/" + event + "/regulation";
        for (String path : details) {
            data(path,null,403);
            data(path,unit,403);
            data(path,peer,403);
            data(path,owner,200);
            assertEquals("no-store",read(path,admin).getHeader("Cache-Control"),path);
            data(path,admin,200);
        }
        for (var path : List.of("/contest/list","/contest-group/list","/contest-group-item/list")) {
            assertFalse(containsEvent(data(path,null,200),event));
            assertFalse(containsEvent(data(path,peer,200),event));
            assertTrue(containsEvent(data(path,owner,200),event));
        }
        assertEquals(403,read(regulation,null).getStatus());
        assertArrayEquals(document,read(regulation,admin).getContentAsByteArray());
        data("/event/list/all",unit,403);
        data("/event/list/page",peer,403);
        data("/event/list/all",admin,200);
        data("/event/organizers",unit,403);
        var options = data("/event/organizers",admin,200);
        assertTrue(options.size() >= 2);
        for (var item : options) assertEquals(java.util.Set.of("id","nickname","enabled"),item.propertyNames());
        events.updateAuditStatus(event,"approved",null,jdbc.queryForObject(
                "SELECT id FROM user WHERE username=?",Long.class,"admin-"+suffix));
        for (String path : details) data(path,null,200);
        assertArrayEquals(document,read(regulation,null).getContentAsByteArray());
        var published = data("/event/detail/" + event,null,200);
        assertTrue(published.path("hasRegulation").asBoolean());
        assertFalse(published.toString().contains("test-"+suffix),"登录账号不能替代公开昵称");
        var publishedList = data("/event/list",null,200);
        assertTrue(publishedList.valueStream().anyMatch(row -> row.path("id").asLong()==event));
        assertFalse(publishedList.toString().contains("test-"+suffix));
        for (var field : List.of("creatorId","creatorName","auditedBy","orderBookPath","rejectReason","regulationObjectKey"))
            assertTrue(published.path(field).isNull() || published.path(field).isMissingNode(),field);
        String privatePath = "/ai/event-builder/" + draft.id();
        data(privatePath,unit,403);
        data(privatePath,peer,403);
        data(privatePath,admin,403);
        data(privatePath,owner,200);
        assertFalse(data("/ai/event-builder/manual/" + event,admin,200).isEmpty());
        assertTrue(data("/ai/event-builder/manual/" + event,peer,200).isEmpty());
    }

    private boolean containsEvent(JsonNode rows, long event) {
        return rows.valueStream().anyMatch(row -> row.path("eventId").asLong() == event);
    }
}
