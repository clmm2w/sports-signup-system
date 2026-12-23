package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Edit;
import com.example.signupbackend.builder.BuilderDraft.Origin;
import com.example.signupbackend.builder.BuilderDraft.Request;
import com.example.signupbackend.builder.BuilderDraft.View;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import com.example.signupbackend.entity.EventDelegationRule;
import com.example.signupbackend.service.EventUnitParticipationService;
import com.example.signupbackend.service.KimiAiClient;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Status;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Subject;
import com.example.signupbackend.service.SignupConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Simulate only the provider response. The dialogue, revisions, persistence and signup services are real. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
class BuilderDialogueExecutionIntegrationTest extends BuilderDatabaseFixture {
    @MockitoBean KimiAiClient provider;
    @Autowired MiniappAiEligibilityBusinessService eligibility;
    @Autowired EventUnitParticipationService participation;

    @DynamicPropertySource
    static void enableDialogue(DynamicPropertyRegistry properties) {
        properties.add("app.ai.builder-model-enabled", () -> true);
    }

    private String response;
    private JsonNode sent;

    @BeforeEach
    void simulateProvider() {
        when(provider.isConfigured()).thenReturn(true);
        when(provider.builderJson(anyString(), anyString(), eq(user.getId()), any())).thenAnswer(call -> {
            sent = json.readTree((String) call.getArgument(1));
            return response;
        });
    }

    private View seed(String label) throws Exception {
        var d = new BuilderDraft();
        var p = d.plan;
        p.name = label + suffix;
        p.contact = "本地联系人";
        p.host = "合成测试组委会";
        p.location = "模拟场馆";
        p.signupStart = "2029-03-01T08:00";
        p.signupEnd = "2029-03-31T16:00";
        p.gameStart = "2029-04-10T08:00";
        p.gameEnd = "2029-04-10T18:00";
        p.unitLimit = 4;
        for (int code : List.of(FORM, FIGHT)) {
            var project = new EventPlan.Project();
            project.code = code;
            project.name = NAMES.get(code);
            project.multiple = code == FORM;
            var group = new EventPlan.Group();
            group.name = "少年组";
            group.start = "2014-01-01";
            group.end = "2015-12-31";
            group.male = group.female = code == FORM ? List.of("太极四章", "太极五章") : List.of("32kg", "32kg+");
            project.groups.add(group);
            p.projects.add(project);
        }
        var file = ProspectiveControlIntegrationTest.file("模拟测试。已确认个人竞技和个人品势，原定每单位限四名运动员。");
        var draft = store.insert(user.getId(), "规程.docx", file, d);
        var view = builder.load(user.getId(), draft.id());
        assertTrue(view.check().ready(), view.check().toString());
        return view;
    }

    private View chat(View view, String message, String operations) {
        response = json.writeValueAsString(Map.of("intent","edit", "reply","", "evidence",message,
                "edits", json.readTree("[" + operations + "]")));
        sent = null;
        var next = builder.turn(user.getId(), view.id(), new Request(view.revision(), message, List.of(), false), s -> {});
        assertNotNull(sent);
        assertEquals(message, sent.path("message").asString());
        assertEquals(json.valueToTree(view.plan()), json.valueToTree(next.plan()), "模型不得静默修改准入设置");
        var last = next.history().get(next.history().size() - 1);
        assertTrue(last.changes().isEmpty());
        if (last.origin() == Origin.KIMI && next.pendingChange() != null)
            assertEquals(message, next.pendingChange().requestText());
        return next;
    }

    private View page(View view, Edit... edits) {
        String message = "proposal".equals(edits[0].field()) ? "采纳这组修改" : edits[0].code() == null
                ? "编辑基本信息" : "编辑" + SHORT.get(edits[0].code());
        return builder.turn(user.getId(), view.id(), new Request(view.revision(), message, List.of(edits), false), s -> {});
    }

    private Edit accept(View view) {
        return new Edit("proposal", null, view.pendingChange().id(), "accept");
    }

    private View approve(View pending) {
        var reloaded = builder.load(user.getId(), pending.id());
        assertNotNull(reloaded.pendingChange(), reloaded.history().toString());
        assertEquals(pending.pendingChange(), reloaded.pendingChange());
        var accepted = page(reloaded, accept(reloaded));
        assertNull(accepted.pendingChange());
        assertEquals(pending.pendingChange().changes(), accepted.history().get(accepted.history().size() - 1).changes());
        return accepted;
    }

    private long commit(View view) {
        return builder.commit(user, view.id(), new Confirmation(view.revision(), true, true, null), s -> {}).eventId();
    }

    @Test
    void approvedDialogueAndExplicitPageEditsProduceTheSameFiveAdmissionRules() throws Exception {
        var initial = seed("对话");
        var pending = chat(initial, "本场每单位总人数再加一位。一队最多三人，二队人数不限。每家最多两支代表队。报满前一队再开下一队。", """
                {"field":"全场每单位人数","op":"add","value":"1","quote":"本场每单位总人数再加一位"},
                {"field":"分队人数上限","op":"set","value":"3,不限","quote":"一队最多三人，二队人数不限"},
                {"field":"代表队数上限","op":"set","value":"2","quote":"每家最多两支代表队"},
                {"field":"前队报满再开队","op":"set","value":"true","quote":"报满前一队再开下一队"}
                """);
        assertNotNull(pending.pendingChange(), pending.history().toString());
        assertEquals(4, pending.pendingChange().evidence().size());
        assertFalse(pending.check().ready());
        assertThrows(IllegalArgumentException.class, () -> commit(pending));
        assertNull(builder.load(user.getId(), pending.id()).eventId());

        // Even a model that fabricates an approval with an otherwise valid id cannot adopt the batch.
        var implicit = chat(pending, "那就照这个方案办", """
                {"field":"proposal","group":"%s","value":"accept","quote":"那就照这个方案办"}
                """.formatted(pending.pendingChange().id()));
        assertFalse(sent.toString().contains(pending.pendingChange().id()));
        assertEquals(Origin.BLOCKED, implicit.history().get(1).origin());
        assertEquals(pending.pendingChange(), implicit.pendingChange());
        var first = approve(implicit);
        assertEquals(5, first.plan().unitLimit);

        var next = chat(first, "个人品势每支代表队限一位。个人品势与个人竞技不能兼报。", """
                {"field":"项目每队人数","code":8,"value":"1","quote":"个人品势每支代表队限一位"},
                {"field":"互斥组","code":8,"value":"二选一","quote":"个人品势与个人竞技不能兼报"},
                {"field":"互斥组","code":1,"value":"二选一","quote":"个人品势与个人竞技不能兼报"}
                """);
        assertEquals(5, sent.path("plan").path("整场限额").path("全场每单位运动员总人数上限").asInt());
        var approved = approve(next);
        // The preview sends one dialog at a time. An incomplete exclusion group cannot be committed.
        var basic = page(seed("界面"), Edit.set("unitLimit", "5"), Edit.set("maxDelegations", "2"),
                Edit.set("requirePreviousFull", "true"), Edit.set("delegations", "3、不限"));
        var single = page(basic, new Edit("perDelegation", FORM, null, "1"),
                new Edit("exclusiveGroup", FORM, null, "二选一"));
        assertFalse(single.check().ready());
        assertThrows(IllegalArgumentException.class, () -> commit(single));
        var manual = page(single, new Edit("exclusiveGroup", FIGHT, null, "二选一"));
        assertEquals(json.valueToTree(manual.plan().projects), json.valueToTree(approved.plan().projects));
        assertEquals(manual.plan().entryPolicy(), approved.plan().entryPolicy());
        assertEquals(manual.plan().delegations, approved.plan().delegations);
        assertEquals(manual.check(), approved.check());
        verify(provider, times(3)).builderJson(anyString(), anyString(), eq(user.getId()), any());
        for (var ready : List.of(approved, manual)) {
            assertTrue(ready.check().ready(), ready.check().toString());
            long id = commit(ready);
            assertEquals(id, builder.load(user.getId(), ready.id()).eventId());
            assertEquals("pending", events.findById(id).getAuditStatus());
            assertEquals(ready.plan().entryPolicy(), events.findById(id).entryPolicy());
            assertEquals(Arrays.asList(3, null), delegations.findByEventId(id).getRules().stream()
                    .map(EventDelegationRule::getMaxAthletes).toList());
            var projects = contests.findByEventId(id);
            assertEquals(2, projects.size());
            for (var project : projects) {
                assertEquals("二选一", project.getExclusiveGroup());
                assertEquals(project.getProjectCode() == FORM ? Integer.valueOf(1) : null, project.getMaxAthletesPerDelegation());
            }
            new Registration(id).exercise();
        }
    }

    @ParameterizedTest
    @CsvSource({"赛事名称,name,春季模拟赛","主办单位,host,合成训练中心","比赛场馆,location,青瓦体育馆"})
    void evenSingleBasicFieldsRequireExplicitApproval(String label, String field, String value) throws Exception {
        var initial = seed("基础信息");
        String message = label + "改为" + value;
        var suggestion = chat(initial, message, """
                {"field":"%s","value":"%s","quote":"%s"}
                """.formatted(label, value, message));
        assertNotNull(suggestion.pendingChange());
        assertEquals(List.of(Edit.set(field, value)), suggestion.pendingChange().edits());
        assertFalse(suggestion.canUndo());
        assertThrows(IllegalArgumentException.class, () -> commit(suggestion));
        var adopted = approve(suggestion);
        assertEquals(value, json.valueToTree(adopted.plan()).path(field).asString());
        assertTrue(adopted.canUndo());
    }

    @Test
    void quoteNamingOneProjectCannotProposeChangingAnother() throws Exception {
        var mismatch = chat(seed("错位引文"), "个人竞技每单位最多两人", """
                {"field":"项目每单位人数","code":8,"value":"2","quote":"个人竞技每单位最多两人"}
                """);
        assertNull(mismatch.pendingChange(), "模型把个人竞技的限额套给了个人品势");
        assertEquals(Origin.BLOCKED, mismatch.history().get(0).origin());
        assertFalse(mismatch.canUndo());
        assertNull(mismatch.eventId());
    }

    @Test
    void anotherOwnerAnOldRevisionAndASupersededIdCannotAdoptAnEdit() throws Exception {
        var pending = chat(seed("权限"), "每家最多三人", """
                {"field":"全场每单位人数","value":"3","quote":"每家最多三人"}
                """);
        String username = "second-" + suffix;
        jdbc.update("INSERT INTO user(username,nickname,password,role) VALUES (?,?,'unused','organizer')", username, "另一编排员");
        var other = jdbc.queryForObject("SELECT id FROM user WHERE username=?", Long.class, username);
        var decision = new Request(pending.revision(), "", List.of(accept(pending)), false);
        assertThrows(SecurityException.class, () -> builder.turn(other, pending.id(), decision, s -> {}));
        assertEquals(pending.revision(), builder.load(user.getId(), pending.id()).revision());

        var replaced = chat(pending, "更正，每家最多六人", """
                {"field":"全场每单位人数","value":"6","quote":"每家最多六人"}
                """);
        assertNotEquals(pending.pendingChange().id(), replaced.pendingChange().id());
        assertThrows(SignupConflictException.class, () -> builder.turn(user.getId(), replaced.id(), decision, s -> {}));
        assertThrows(IllegalArgumentException.class, () -> page(replaced, accept(pending)));
        var saved = builder.load(user.getId(), replaced.id());
        assertEquals(replaced.revision(), saved.revision());
        assertEquals(replaced.pendingChange(), saved.pendingChange());
        assertEquals(4, saved.plan().unitLimit);
        assertFalse(saved.canUndo());
        assertNull(saved.eventId());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM event WHERE creator_id IN (?,?)", Integer.class, user.getId(), other));
    }

    @Test
    void confirmedAutomaticQuotaSurvivesManualEditsReloadAndUndo() throws Exception {
        var proposed = chat(seed("自动上限"), "个人品势每队限三人，报名系统必须自动执行", """
                {"field":"项目每队人数","code":8,"value":"3","required":true,"quote":"个人品势每队限三人，报名系统必须自动执行"}
                """);
        var accepted = approve(proposed);
        var changed = page(accepted, new Edit("perDelegation", FORM, null, "4"));
        var reloaded = builder.load(user.getId(), changed.id());
        assertEquals(1, reloaded.check().unmetAutomation().size());
        assertThrows(IllegalArgumentException.class, () -> commit(reloaded));
        var undo = builder.turn(user.getId(), changed.id(), new Request(changed.revision(), "", List.of(), true), s -> {});
        assertTrue(undo.check().ready(), undo.check().toString());
        assertEquals(3, undo.plan().find(FORM).perDelegation);
        assertEquals(accepted.plan().requiredSettings, undo.plan().requiredSettings);
    }

    private class Registration extends BuilderSignupFixture {
        Registration(long id) {
            super(jdbc, signups, id);
            openTestWindow();
            unit();
            participation.confirm(event, actor.getUnitId(), actor);
        }

        long boy() { return athlete("男", "2014-09-01"); }

        void exercise() {
            long a = boy(), b = boy(), c = boy(), d = boy(), e = boy();
            attempt(a, FORM, "太极四章", 1, null);
            attempt(a, FORM, "太极五章", 1, null);
            attempt(a, FIGHT, "32kg", 1, "兼报");
            attempt(b, FORM, "太极四章", 1, "每支代表队最多可报 1");
            attempt(b, FIGHT, "32kg", 2, "报满");
            attempt(b, FIGHT, "32kg", 1, null);
            attempt(c, FIGHT, "32kg", 1, null);
            attempt(d, FORM, "太极四章", 2, null);
            attempt(e, FIGHT, "32kg", 3, "最多可报 2 支");
            attempt(e, FIGHT, "32kg", 2, null);
            attempt(boy(), FIGHT, "32kg", 2, "每单位最多可报 5");
        }

        void attempt(long athlete, int code, String level, int team, String reason) {
            entries.clear();
            add(code, "少年组", level, team, athlete);
            var check = new MiniappAiEligibilityBusinessService.Request(List.of(new Subject(athlete, null, false)),
                    null, entries.get(0).getContestGroupId(), level, "individual", "男", null, team);
            var before = rows();
            var assessment = eligibility.assess(events.findById(event), actor, check);
            assertEquals(before, rows());
            if (reason == null) {
                assertEquals(Status.VERIFIED, assessment.status(), assessment.reason());
                assertEquals("pending", signups.appendOrCreateFullSignup(request(), actor).getStatus());
                assertEquals(before.size() + 1, rows().size());
            } else {
                assertEquals(Status.INELIGIBLE, assessment.status(), assessment.reason());
                assertTrue(assessment.reason().contains(reason), assessment.reason());
                var rejected = assertThrows(IllegalArgumentException.class, () -> signups.appendOrCreateFullSignup(request(), actor));
                assertTrue(rejected.getMessage().contains(reason), rejected.getMessage());
                assertEquals(before, rows());
            }
        }

        private List<Map<String,Object>> rows() {
            return db.queryForList("""
                    SELECT s.id, s.revision, s.status, d.id AS detail_id, d.participant_id, d.item, d.athlete_id
                    FROM signup s LEFT JOIN signup_detail d ON d.signup_id=s.id
                    WHERE s.event_id=? ORDER BY s.id, d.id
                    """, event);
        }
    }
}
