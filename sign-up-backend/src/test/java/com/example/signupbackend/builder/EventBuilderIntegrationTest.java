package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.EventDelegationRule;
import com.example.signupbackend.entity.EventDelegationRulesRequest;
import com.example.signupbackend.entity.EventEntryPolicy;
import com.example.signupbackend.service.SignupConflictException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Local documents in this class never go to a model. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@Timeout(45)
class EventBuilderIntegrationTest extends BuilderDatabaseFixture {
    @Test
    void disabledModelPrefillsOnlyTheTableAndRequiresManualRulesBeforeSaving() throws Exception {
        byte[] bytes = ProspectiveControlIntegrationTest.file(BASIC + FIGHTING
                + "每单位全场限报12名运动员。允许一校分二队，每支队伍限报6人。\n"
                + "各小项取前六名。第一至第六名积分为7、5、4、3、2、1分。");
        var file = new MockMultipartFile("file","测试规程.docx","application/octet-stream",bytes);
        var view = builder.analyze(user.getId(),file,"请按规程建赛",s -> {});
        assertEquals(Origin.LOCAL,view.history().get(0).origin());
        assertTrue(view.analysisMode().contains("本地预填"));
        assertEquals(4,view.plan().count());
        assertTrue(view.plan().find(1).points.isEmpty());
        assertNull(view.plan().unitLimit);
        assertTrue(view.plan().delegations.isEmpty());
        assertEquals(List.of("offlineRules"),view.check().pending().stream().map(Question::id).toList());
        assertFalse(view.check().ready());
        assertThrows(IllegalArgumentException.class, () -> builder.commit(user,view.id(),new Confirmation(1,true,true,null),s -> {}));
        var turn = builder.turn(user.getId(),view.id(),new Request(1,"每校限报八名，允许分队，全部确认",null,false),s -> {});
        assertEquals(json.writeValueAsString(view.plan()),json.writeValueAsString(turn.plan()));
        assertNull(turn.pendingChange());
        assertFalse(turn.canUndo());
        var required = builder.turn(user.getId(),view.id(),new Request(2,"",List.of(Edit.answer("offlineRules","required")),false),s -> {});
        assertFalse(required.check().ready());
        assertThrows(IllegalArgumentException.class,() -> builder.commit(user,view.id(),new Confirmation(3,true,true,null),s -> {}));
        var manual = builder.turn(user.getId(),view.id(),new Request(3,"",List.of(
                Edit.set("name", view.plan().name + suffix),Edit.set("unitLimit","12"),Edit.set("delegations","6"),
                Edit.set("maxDelegations","2"),Edit.answer("offlineRules","manual")),false),s -> {});
        assertTrue(manual.check().ready(),manual.check().toString());
        var saved = builder.commit(user,view.id(),new Confirmation(4,true,true,null),s -> {});
        assertEquals(12,jdbc.queryForObject("SELECT max_athletes_per_unit FROM event WHERE id=?",Integer.class,saved.eventId()));
        assertEquals(4,countItems(saved.eventId()));
        assertArrayEquals(bytes,store.source(user.getId(),view.id()).bytes());
        var persisted = builder.load(user.getId(),view.id());
        assertEquals(List.of(6),persisted.plan().delegations);
        assertEquals(2,persisted.plan().maxDelegations);
        assertEquals("manual",persisted.plan().answers.get("offlineRules"));
    }

    private DraftStore.Draft synthetic() {
        var d = read(FIGHTING + TEAM_EVENT);
        d.plan.name += suffix;
        return store.insert(user.getId(),"测试.pdf",new byte[]{1,2,3,4},d);
    }

    @Test
    void organizerNoteIsReversibleNeedsConsentAndStaysWithThePrivateReview() {
        var state = read(FIGHTING);
        state.plan.name += suffix;
        state.manual.clear();
        var editor = new PlanEditor(json);
        String note = "报到时核对入场次序表";
        var edit = Edit.set("reviewNote",note);
        assertThrows(IllegalArgumentException.class,() -> ModelEdits.validate(note,note,List.of(edit)));
        assertThrows(IllegalArgumentException.class,() -> editor.apply(state,
                List.of(Edit.set("reviewNote","字".repeat(301))),List.of()));
        var changes = editor.apply(state,List.of(edit),List.of());
        assertFalse(changes.toString().contains(note));
        assertTrue(state.manual.isEmpty());
        editor.undo(state);
        assertTrue(state.reviewItems().isEmpty());
        editor.apply(state,List.of(edit),List.of());
        var draft = store.insert(user.getId(),"人工审核.pdf",new byte[]{1,2,3},state);
        var preview = builder.load(user.getId(), draft.id());
        assertEquals(List.of("编排员补充 · " + note),preview.manual());
        assertThrows(IllegalArgumentException.class,() -> builder.commit(user,draft.id(),
                new Confirmation(1,true,false,null),s -> {}));
        var result = builder.commit(user,draft.id(),new Confirmation(1,true,true,null),s -> {});
        assertEquals(preview.manual(), store.manual(user.getId(),false,result.eventId()));
        assertTrue(store.manual(user.getId()+1,false,result.eventId()).isEmpty());
        assertFalse(json.writeValueAsString(events.findById(result.eventId())).contains(note));
    }

    @Test
    void aNewManualDecisionRequiresConsentSurvivesReadbackAndCanBeUndoneBeforeCommit() {
        var d = read(FIGHTING);
        d.plan.name += suffix;
        d.manual.clear();
        String topic = "电子证书编号一致性";
        var editor = new PlanEditor(json);
        var required = new Edit("automation",null,topic,"required");
        var acknowledged = new Edit("automation",null,topic,"manual");
        String request = "必须自动检查电子证书编号一致性";
        ModelEdits.validate(request,request,List.of(required));
        assertThrows(IllegalArgumentException.class,() -> ModelEdits.validate(request,request,List.of(acknowledged)));
        assertThrows(IllegalArgumentException.class,() -> ModelEdits.validate(request,request,
                List.of(new Edit("automation",null,"另一条未提及的要求","required"))));
        editor.apply(d,List.of(required),List.of());
        editor.apply(d,List.of(acknowledged),List.of());
        editor.undo(d);
        assertEquals(List.of(topic),d.plan.unmetAutomation());
        assertTrue(d.plan.acceptedManual.isEmpty());
        editor.apply(d,List.of(acknowledged),List.of());
        var draft = store.insert(user.getId(),"核对.pdf",new byte[]{4,5,6},d);
        var preview = builder.load(user.getId(),draft.id());
        assertTrue(preview.check().warnings().stream().anyMatch(w -> w.contains(topic)));
        assertThrows(IllegalArgumentException.class,() -> builder.commit(user,draft.id(),
                new Confirmation(1,true,false,null),s -> {}));
        var result = builder.commit(user,draft.id(),new Confirmation(1,true,true,null),s -> {});
        assertEquals(1,store.manual(user.getId(),false,result.eventId()).stream().filter(w -> w.contains(topic)).count());
    }

    @Test
    void finalReadbackFailureRollsBackEveryRowAndAllowsOneRetry() {
        var draft = synthetic();
        var request = new Confirmation(1,true,true,null);
        assertThrows(SecurityException.class, () -> store.source(user.getId()+1, draft.id()));
        assertThrows(IllegalArgumentException.class, () -> builder.commit(user,draft.id(),new Confirmation(1,false,true,null),s -> {}));
        assertThrows(IllegalArgumentException.class, () -> builder.commit(user,draft.id(),new Confirmation(1,true,false,null),s -> {}));
        assertThrows(SecurityException.class, () -> builder.commit(user,draft.id(),new Confirmation(1,true,true,999L),s -> {}));
        assertThrows(SignupConflictException.class, () -> builder.commit(user,draft.id(),new Confirmation(2,true,true,null),s -> {}));
        var failure = assertThrows(IllegalStateException.class, () -> builder.commit(user,draft.id(),request,s -> {
            if (s.startsWith("已回读核对")) throw new IllegalStateException("simulated disconnect");
        }));
        assertEquals("simulated disconnect",failure.getMessage());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM event WHERE creator_id=?",Integer.class,user.getId()));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM ai_event_regulation WHERE object_key LIKE ?",Integer.class,"%"+draft.id()+"%"));
        assertNull(builder.load(user.getId(),draft.id()).eventId());
        assertArrayEquals(new byte[]{1,2,3,4},store.source(user.getId(),draft.id()).bytes());
        var result = builder.commit(user,draft.id(),request,s -> {});
        assertEquals("pending",jdbc.queryForObject("SELECT audit_status FROM event WHERE id=?",String.class,result.eventId()));
        assertEquals(6,countItems(result.eventId()));
        assertEquals(result.eventId(),builder.commit(user,draft.id(),request,s -> {}).eventId());
        assertTrue(store.manual(user.getId()+1,false,result.eventId()).isEmpty());
        assertTrue(store.manual(user.getId(), false, result.eventId()).stream().anyMatch(note -> note.contains("总重")));
        assertThrows(IllegalArgumentException.class, () -> builder.commit(user,synthetic().id(),request,s -> {}));
    }

    @Test
    void anAdminCanAssignAnOrganizerAndPersistIndividualMixedAndTeamDefinitions() {
        String login = "admin-" + suffix;
        jdbc.update("INSERT INTO user(username,nickname,password,role) VALUES(?,?,'unused','admin')",login,"测试管理员");
        var admin = new User();
        admin.setId(jdbc.queryForObject("SELECT id FROM user WHERE username=?",Long.class,login));
        admin.setRole("admin");
        admin.setEnabled(1);
        var state = read("""
                （一）品势PK
                A组：2015年1月—2016年12月出生
                A组：太极一章
                （二）混双
                A组：2015年1月—2016年12月出生
                A组：太极四章
                （三）团体品势
                每组3人一队
                A组：2015年1月—2016年12月出生
                A组：太极二章
                （四）击破比赛
                A组：2015年1月—2016年12月出生
                A组：手刀
                （五）幼儿体适能
                A组：2015年1月—2016年12月出生
                A组：障碍跑
                （六）跆拳道舞
                5人一队
                A组：2015年1月—2016年12月出生
                A组：规定舞
                """);
        state.plan.name += suffix;
        state.plan.find(11).groups.get(0).maleTeams = 2;
        state.manual.add("报到时核验证件");
        assertEquals(6,state.plan.projects.size());
        var draft = store.insert(admin.getId(),"本地测试.pdf",new byte[]{1,2},state);
        assertThrows(IllegalArgumentException.class, () -> builder.commit(admin,draft.id(),
                new Confirmation(1,true,true,admin.getId()),s -> {}));
        var result = builder.commit(admin,draft.id(),new Confirmation(1,true,true,user.getId()),s -> {});
        assertEquals(user.getId(),jdbc.queryForObject("SELECT organizer_id FROM event WHERE id=?",Long.class,result.eventId()));
        assertEquals(admin.getId(),jdbc.queryForObject("SELECT creator_id FROM event WHERE id=?",Long.class,result.eventId()));
        assertEquals(10,countItems(result.eventId()));
        assertEquals(List.of("报到时核验证件"), store.manual(user.getId(), false, result.eventId()));
        assertEquals(2, jdbc.queryForObject("""
                SELECT g.max_male_teams_per_unit FROM contest_group g JOIN contest c ON c.id=g.contest_id
                WHERE g.event_id=? AND c.project_code=11
                """, Integer.class, result.eventId()));
        assertThrows(SecurityException.class, () -> builder.load(user.getId(),draft.id()));
        assertEquals("mixed", jdbc.queryForObject("""
                SELECT i.signup_type FROM contest_group_item i JOIN contest_group g ON i.contest_group_id=g.id
                WHERE g.event_id=? AND i.gender_scope='mixed'
                """,String.class,result.eventId()));
    }

    @Test
    void concurrentConfirmsReturnTheSameEventAndRejectSubsequentEdits() throws Exception {
        var draft = synthetic();
        var go = new CountDownLatch(1);
        Callable<Long> commit = () -> {
            go.await();
            return builder.commit(user,draft.id(),new Confirmation(1,true,true,null),s -> {}).eventId();
        };
        var workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(commit);
            var b = workers.submit(commit);
            go.countDown();
            assertEquals(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS));
        } finally {
            workers.shutdownNow();
        }
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM event WHERE creator_id=?",Integer.class,user.getId()));
        assertThrows(IllegalArgumentException.class, () -> builder.turn(user.getId(),draft.id(),
                new Request(2,"地点改为其他场馆",List.of(),false),s -> {}));
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.qiantang", matches = ".+")
    @EnabledIfSystemProperty(named = "builder.lishui", matches = ".+")
    void confirmTwoLocalOriginalsAndVerifyAttachedBytesAndAllLevels() throws Exception {
        confirmOriginal("qiantang", "2026-12-18", 158);
        confirmOriginal("lishui", "2026-12-18", 180);
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.delta", matches = ".+")
    void confirmDeltaWithTestOnlyTeamComposition() throws Exception {
        confirmOriginal("delta", "2026-12-01", 154);
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.ouhai", matches = ".+")
    void confirmOuhaiWithParentChildFormsHandledSeparately() throws Exception {
        confirmOriginal("ouhai", "2026-07-01", 100);
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.quzhou", matches = ".+")
    void confirmMergedBeltTableWithTestOnlyThreePersonTeams() throws Exception {
        confirmOriginal("quzhou", "2026-08-01", 310);
    }

    @Test
    @EnabledIfSystemProperty(named = "builder.hangzhou", matches = ".+")
    void confirmHangzhouOnlyAfterSeparatingOverlappingSchoolDivisions() throws Exception {
        confirmOriginal("hangzhou", "2026-07-01", 230);
    }

    private void confirmOriginal(String key, String signupDate, int expectedItems) throws Exception {
        var path = Path.of(System.getProperty("builder." + key));
        byte[] original = Files.readAllBytes(path);
        var file = new MockMultipartFile("file",path.getFileName().toString(),"application/octet-stream",original);
        long owner = user.getId();
        var d = LegacyRegulationFixture.replay(this, file);
        var edits = new ArrayList<Edit>();
        edits.add(Edit.set("name",d.plan().name + suffix));
        edits.add(Edit.set("signupStart", signupDate + "T00:00"));
        if (key.equals("hangzhou")) {
            assertEquals(251, d.plan().count());
            assertTrue(d.check().errors().stream().anyMatch(error -> error.contains("小学社团") && error.contains("重叠")));
            assertThrows(IllegalArgumentException.class, () -> builder.commit(user, d.id(),
                    new Confirmation(d.revision(), true, true, null), s -> {}));
            // Test-only arrangement. Three school divisions per project are handled separately.
            for (int code : List.of(8, 10, 11))
                for (String group : List.of("小学社团A组", "小学社团B组", "小学社团C组"))
                    edits.add(new Edit("omitGroup", code, group, ""));
        }
        if (key.equals("delta") || key.equals("ouhai") || key.equals("quzhou")) {
            assertFalse(d.check().ready());
            edits.add(new Edit("members", 11, null, "3"));
            edits.add(Edit.set("contact", "13800000000"));
        }
        for (var q : d.check().pending()) {
            String option = switch (q.id()) {
                case "outside:混合团体竞技", "outside:品势王中王（赛后抽签）", "outside:跆拳道舞（人数区间）" -> "outside";
                case "member:10","member:11" -> "athlete";
                case "younger:10","younger:11" -> "anchor";
                case "arrival", "formMonth", "beltScope", "blankBelt", "calendarYear", "formLevels", "formAges", "teamFormGender" -> "reviewed";
                case "outside:亲子品势" -> "outside";
                case "years" -> "accept";
                case "deadline","boundary" -> "inclusive";
                case "speed:2" -> "unit";
                case "multiple" -> "yes";
                default -> throw new AssertionError(q.id());
            };
            edits.add(Edit.answer(q.id(),option));
        }
        var updated = builder.turn(owner,d.id(),new Request(d.revision(),"确认测试规则",edits,false),s -> {});
        if (key.equals("hangzhou")) {
            assertEquals(Set.of("count:8:60", "count:10:10", "count:11:20"),
                    new HashSet<>(updated.check().pending().stream().map(Question::id).toList()));
            var confirmCounts = updated.check().pending().stream().map(q -> Edit.answer(q.id(), "override")).toList();
            updated = builder.turn(owner, d.id(), new Request(updated.revision(), "仅测试普通组", confirmCounts, false), s -> {});
        }
        assertTrue(updated.check().ready(),updated.check().toString());
        var saved = builder.commit(user,d.id(),new Confirmation(updated.revision(),true,true,null),s -> {});
        assertEquals(expectedItems,countItems(saved.eventId()));
        assertArrayEquals(original, store.source(owner,d.id()).bytes());
        assertEquals("pending",jdbc.queryForObject("SELECT audit_status FROM event WHERE id=?",String.class,saved.eventId()));
        assertEquals(owner,jdbc.queryForObject("SELECT organizer_id FROM event WHERE id=?",Long.class,saved.eventId()));
        if (key.equals("hangzhou") || key.equals("quzhou")) new BuilderSignupChecks(jdbc,signups,saved.eventId(),key.equals("hangzhou")).verify();
    }

    @Test
    void savingEventAndLimitsIsAtomicAndOlderClientsDoNotEraseSettings() {
        var d = synthetic();
        long id = builder.commit(user, d.id(), new Confirmation(1, true, true, null), step -> {}).eventId();
        var event = events.findById(id);
        String original = event.getName();
        var request = new EventDelegationRulesRequest();
        var rule = new EventDelegationRule();
        rule.setDelegationNo(1);
        request.setRules(List.of(rule));
        request.setPolicy(new EventEntryPolicy(12, 2, true));
        event.setEntryRules(request);
        event.setName("变更后的比赛" + suffix);
        event.setAuditStatus("approved");
        assertThrows(IllegalArgumentException.class, () -> events.updateEvent(event));
        assertEquals(original, events.findById(id).getName());
        assertEquals("pending", events.findById(id).getAuditStatus());
        assertEquals(EventEntryPolicy.DEFAULT, delegations.findByEventId(id).getPolicy());
        rule.setMaxAthletes(8);
        event.setAuditStatus("pending");
        events.updateEvent(event);
        assertEquals(request.getPolicy(), delegations.replaceRules(id, request.getRules()).getPolicy());
        assertEquals(event.getName(), events.findById(id).getName());
        assertThrows(IllegalArgumentException.class, () -> delegations.replaceRules(id, List.of()));
        var contest = contests.findByEventId(id).get(0);
        contest.setExclusiveGroup("竞赛项目");
        contest.setMaxAthletesPerDelegation(3);
        contests.updateContest(contest);
        Map<String, Object> legacy = Map.of("id", contest.getId(), "eventId", id, "projectCode", contest.getProjectCode());
        var type = com.example.signupbackend.entity.Contest.class;
        contests.updateContest(json.convertValue(legacy, type));
        var stored = contests.findById(contest.getId());
        assertEquals("竞赛项目", stored.getExclusiveGroup());
        assertEquals(3, stored.getMaxAthletesPerDelegation());
        var clear = new HashMap<>(legacy);
        clear.put("exclusiveGroup", null);
        clear.put("maxAthletesPerDelegation", null);
        contests.updateContest(json.convertValue(clear, type));
        stored = contests.findById(contest.getId());
        assertNull(stored.getExclusiveGroup());
        assertNull(stored.getMaxAthletesPerDelegation());
    }
    @Test
    void anIncompleteFirstReadingCanBeRetriedWithoutLocalInferenceOrLosingItsSource() {
        var original = new BuilderDraft();
        original.awaitingFirstReading = true;
        original.incomplete = "未完成";
        original.passages = List.of(new com.example.signupbackend.service.EventRegulationDocumentService.Block(1,"第1页",
                BASIC + FIGHTING + "各学校派出的所有选手加在一起最多十二名。"));
        original.history.add(new Turn("核对","未完成",List.of(),List.of()));
        var source = new byte[]{2,4,6,8};
        var saved = store.insert(user.getId(),"重读.pdf",source,original);
        var client = org.mockito.Mockito.mock(com.example.signupbackend.service.KimiAiClient.class);
        var caps = org.mockito.Mockito.mock(BuilderCapabilities.class);
        org.mockito.Mockito.when(caps.current()).thenReturn(CAPS);
        org.mockito.Mockito.when(client.isConfigured()).thenReturn(true);
        org.mockito.Mockito.when(client.builderPlanJson(org.mockito.Mockito.anyString(),org.mockito.Mockito.anyString(),
                org.mockito.Mockito.anyLong(),org.mockito.Mockito.any())).thenReturn(BuilderModelTest.PROJECTS,BuilderModelTest.RULES);
        var ai = new BuilderModel(client,new com.example.signupbackend.service.AiSensitiveDataService(),json,
                new org.springframework.mock.env.MockEnvironment().withProperty("app.ai.builder-model-enabled","true"),
                new com.example.signupbackend.utils.RequestRateLimiter());
        var service = new EventBuilderService(store,null,null,caps,new PlanValidator(),null,ai,null);
        var retried = service.recheck(user.getId(),saved.id(),1,s -> {});
        assertEquals(4,retried.plan().count());
        assertEquals(12,retried.plan().unitLimit);
        assertEquals(2,retried.history().size());
        var state = store.get(user.getId(),saved.id(),false).state();
        assertFalse(state.awaitingFirstReading);
        assertEquals(original.fileDigest,state.fileDigest);
        assertArrayEquals(source,store.source(user.getId(),saved.id()).bytes());
    }

    @Test
    void independentRecheckPreservesEditsRequiresResolutionAndPersistsOnlyUserChoices() {
        String text = BASIC + FIGHTING + "各学校派出的所有选手加在一起最多十二名。";
        var initial = read(FIGHTING);
        initial.passages = List.of(new com.example.signupbackend.service.EventRegulationDocumentService.Block(1,"第1页",text));
        initial.plan.host = "原草稿填错的单位";
        initial.plan.find(1).find("A组").start = "2013-08-31";
        initial.plan.unitLimit = 8;
        var draft = store.insert(user.getId(),"复核.pdf",new byte[]{1,2,3,4},initial);
        var client = org.mockito.Mockito.mock(com.example.signupbackend.service.KimiAiClient.class);
        var caps = org.mockito.Mockito.mock(BuilderCapabilities.class);
        org.mockito.Mockito.when(caps.current()).thenReturn(CAPS);
        org.mockito.Mockito.when(client.isConfigured()).thenReturn(true);
        org.mockito.Mockito.when(client.builderPlanJson(org.mockito.Mockito.anyString(),org.mockito.Mockito.anyString(),
                org.mockito.Mockito.anyLong(),org.mockito.Mockito.any())).thenReturn(BuilderModelTest.PROJECTS,BuilderModelTest.RULES);
        var ai = new BuilderModel(client,new com.example.signupbackend.service.AiSensitiveDataService(),json,
                new org.springframework.mock.env.MockEnvironment().withProperty("app.ai.builder-model-enabled","true"),
                new com.example.signupbackend.utils.RequestRateLimiter());
        var service = new EventBuilderService(store,null,new TaekwondoReader(),caps,new PlanValidator(),null,ai,null);
        assertThrows(SecurityException.class, () -> service.recheck(user.getId()+1,draft.id(),1,s -> {}));
        assertThrows(SignupConflictException.class, () -> service.recheck(user.getId(),draft.id(),3,s -> {}));
        var compared = service.recheck(user.getId(),draft.id(),1,s -> {});
        assertEquals(json.writeValueAsString(initial.plan), json.writeValueAsString(compared.plan()));
        assertEquals(3,compared.check().pending().size(),compared.check().toString());
        assertFalse(compared.check().ready());
        assertThrows(IllegalArgumentException.class,() -> builder.commit(user,draft.id(),new Confirmation(2,true,true,null),s -> {}));
        var edits = new ArrayList<Edit>();
        for (var question : compared.check().pending()) {
            assertTrue(question.id().startsWith("compare:"));
            edits.add(Edit.answer(question.id(),question.title().contains("每单位") ? "keep" : "use"));
        }
        edits.add(Edit.set("name",initial.plan.name+suffix));
        var accepted = builder.turn(user.getId(),draft.id(),new Request(2,"",edits,false),s -> {});
        assertTrue(accepted.check().ready(),accepted.check().toString());
        assertEquals("示例协会",accepted.plan().host);
        assertEquals("2013-09-01",accepted.plan().find(1).find("A组").start);
        assertEquals(8,accepted.plan().unitLimit);
        var undone = builder.turn(user.getId(),draft.id(),new Request(3,"",List.of(),true),s -> {});
        assertEquals(3,undone.check().pending().size());
        assertEquals("2013-08-31",undone.plan().find(1).find("A组").start);
        builder.turn(user.getId(),draft.id(),new Request(4,"",edits,false),s -> {});
        long id = builder.commit(user,draft.id(),new Confirmation(5,true,true,null),s -> {}).eventId();
        assertEquals("示例协会",jdbc.queryForObject("SELECT host FROM event WHERE id=?",String.class,id));
        assertEquals(8,jdbc.queryForObject("SELECT max_athletes_per_unit FROM event WHERE id=?",Integer.class,id));
        assertEquals("2013-09-01 至 2014-08-31",jdbc.queryForObject("SELECT years FROM contest_group WHERE event_id=?",String.class,id));
        assertThrows(IllegalArgumentException.class,() -> service.recheck(user.getId(),draft.id(),6,s -> {}));
    }
}
