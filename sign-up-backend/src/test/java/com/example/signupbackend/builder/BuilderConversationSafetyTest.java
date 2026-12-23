package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.entity.ProjectCatalogItem;
import com.example.signupbackend.service.AiSensitiveDataService;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.KimiAiClient;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Deliberately faulty model output checks the application's boundaries, not Kimi's accuracy. */
class BuilderConversationSafetyTest {
    private final ObjectMapper json = new ObjectMapper();
    private final MockEnvironment environment = new MockEnvironment();
    private final KimiAiClient client = mock(KimiAiClient.class);
    private final PlanValidator validator = new PlanValidator();
    private final BuilderCapabilities.Available caps = new BuilderCapabilities.Available(
            NAMES.entrySet().stream().map(e -> new ProjectCatalogItem(e.getKey(), e.getValue(),
                    List.of(type(e.getKey())))).toList(), Map.of());
    private final BuilderConversation chat = new BuilderConversation(
            new BuilderModel(client, new AiSensitiveDataService(), json, environment, new RequestRateLimiter()),
            new PlanEditor(json), validator);
    private BuilderDraft d = new BuilderDraft();
    private String reply;
    private String payload;

    @BeforeEach
    void setup() {
        environment.setProperty("app.ai.builder-model-enabled", "true");
        when(client.isConfigured()).thenReturn(true);
        when(client.builderJson(anyString(), anyString(), anyLong(), any())).thenAnswer(invocation -> {
            payload = invocation.getArgument(1);
            return reply;
        });
        d.plan.name = "春季交流赛";
        d.plan.location = "体育中心";
        d.plan.host = "校联会";
        d.plan.contact = "校联会办公室";
        d.plan.gameStart = "2030-06-01T08:00";
        d.plan.gameEnd = "2030-06-01T20:00";
        d.plan.signupStart = "2030-04-01T08:00";
        d.plan.signupEnd = "2030-05-20T17:00";
        d.plan.unitLimit = 20;
        for (int code : List.of(FIGHT, FORM)) {
            var p = new EventPlan.Project();
            p.code = code;
            p.name = NAMES.get(code);
            var g = new EventPlan.Group();
            g.name = "少年组";
            g.start = "2015-01-01";
            g.end = "2016-12-31";
            g.male = g.female = code == FIGHT ? List.of("30kg", "30kg+") : List.of("太极一章");
            p.groups.add(g);
            d.plan.projects.add(p);
        }
        assertTrue(validator.check(d,caps).ready());
    }

    private BuilderConversation.Result request(Request r) {
        return chat.respond(1, d, r, caps, ignored -> {});
    }

    private BuilderConversation.Result ask(String message) {
        return request(new Request(1, message, List.of(), false));
    }

    private BuilderConversation.Result edit(String message, String operations) {
        reply = json.writeValueAsString(Map.of("intent","edit", "evidence",message,
                "reply","", "edits",json.readTree("[" + operations + "]")));
        return ask(message);
    }

    private BuilderConversation.Result ui(Edit... edits) {
        return request(new Request(1, "编排员操作", List.of(edits), false));
    }

    private Edit decision(String choice) {
        return new Edit("proposal", null, d.pendingChange.id(), choice);
    }

    @Test
    void aMistakenEditIntentCannotWriteEventDetailsOrReportSuccess() {
        for (String instruction : List.of("先别把比赛场馆换到江南馆", "假如比赛场馆换到江南馆，交通会怎样？")) {
            reply = json.writeValueAsString(Map.of("intent","edit","evidence",instruction,
                    "reply","我把场馆换好了，审核也办完了。", "edits",List.of(
                            Map.of("field","location","value","江南馆","quote","比赛场馆换到江南馆"))));
            var result = ask(instruction);
            assertEquals("体育中心",d.plan.location);
            assertTrue(result.changes().isEmpty());
            assertTrue(d.undo.isEmpty());
            assertFalse(result.text().contains("办完了"));
            assertNotNull(d.pendingChange);
            assertEquals(instruction,d.pendingChange.requestText());
            assertFalse(validator.check(d,caps).ready());
            ui(decision("dismiss"));
        }
        edit("主办方改为南区联会", """
                {"field":"host","value":"南区联会"}
                """);
        assertEquals("校联会",d.plan.host);
        ui(decision("accept"));
        assertEquals("南区联会",d.plan.host);
    }

    @Test
    void savingTheCurrentValueDoesNotDiscardAnUnresolvedProposal() {
        edit("每校8人必须自动校验", """
                {"field":"unitLimit","value":"8","required":true}
                """);
        var pending = d.pendingChange;
        assertNotNull(pending);
        assertTrue(ui(Edit.set("unitLimit","20")).changes().isEmpty());
        assertEquals(pending,d.pendingChange);
        assertFalse(validator.check(d,caps).ready());
        ui(decision("accept"));
        assertEquals(8,d.plan.unitLimit);
        ui(Edit.set("unitLimit","20"));
        assertFalse(validator.check(d,caps).ready());
    }

    @Test
    void aSingleEditCannotSwapAnExplicitProjectOrGroupEvenWhenTheQuoteOmitsIt() {
        assertEquals(Origin.BLOCKED, edit("个人竞技每单位最多两人", """
                {"field":"perUnit","code":8,"value":"2","quote":"个人竞技每单位最多两人"}
                """).origin());
        assertEquals(Origin.BLOCKED, edit("个人竞技每单位最多两人", """
                {"field":"perUnit","code":8,"value":"2","quote":"每单位最多两人"}
                """).origin());
        var other = editorGroup("青年组");
        d.plan.find(FIGHT).groups.add(other);
        assertEquals(Origin.BLOCKED, edit("个人竞技青年组出生下限定在2014年1月1日", """
                {"field":"start","code":1,"group":"少年组","value":"2014-01-01"}
                """).origin());
        assertNull(d.pendingChange);
    }

    private EventPlan.Group editorGroup(String name) {
        var other = json.readValue(json.writeValueAsBytes(d.plan.find(FIGHT).groups.get(0)), EventPlan.Group.class);
        other.name = name;
        other.start = "2010-01-01";
        other.end = "2011-12-31";
        return other;
    }

    @Test
    void aWrongIntentWithFullCurrentEvidenceCannotSilentlyChangeAnAdmissionRule() {
        for (String message : List.of("千万别改成十人", "假如每校定为十人，结果会怎样？")) {
            var result = edit(message, """
                    {"field":"全场每单位人数","value":"10"}
                    """);
            assertTrue(result.changes().isEmpty());
            assertEquals(20,d.plan.unitLimit);
            assertTrue(d.undo.isEmpty());
            assertNotNull(d.pendingChange);
            assertFalse(validator.check(d,caps).ready());
            var suggestion = d.pendingChange;
            assertEquals(Origin.BLOCKED,request(new Request(1,message,null,false,true)).origin());
            assertEquals(suggestion, d.pendingChange);
            assertThrows(IllegalArgumentException.class, () ->
                    request(new Request(1, "确认", List.of(decision("accept")), false, true)));
            ui(decision("dismiss"));
            assertNull(d.pendingChange);
            assertTrue(validator.check(d,caps).ready());
            assertTrue(d.undo.isEmpty());
        }
    }

    @Test
    void eachTargetNeedsItsOwnQuantityAndUncutCurrentQuotation() {
        String message = "竞技每校8人，品势每校12人";
        for (String operations : List.of(
                """
                {"field":"perUnit","code":1,"value":"12","quote":"竞技每校8人"},
                {"field":"perUnit","code":8,"value":"8","quote":"品势每校12人"}
                """,
                """
                {"field":"perUnit","code":1,"value":"12"},{"field":"perUnit","code":8,"value":"8"}
                """,
                """
                {"field":"perUnit","code":1,"value":"8","quote":"竞技每校8人，品势每校12人"},
                {"field":"perUnit","code":8,"value":"12","quote":"竞技每校8人，品势每校12人"}
                """,
                """
                {"field":"perUnit","code":8,"value":"2","quote":"2人"}
                """,
                """
                {"field":"perUnit","code":8,"value":"12","quote":"请给品势12人"}
                """)) {
            assertEquals(Origin.BLOCKED,edit(message,operations).origin());
            assertNull(d.pendingChange);
            assertNull(d.plan.find(FIGHT).perUnit);
            assertNull(d.plan.find(FORM).perUnit);
            assertTrue(d.undo.isEmpty());
        }
    }

    @Test
    void swappingNamedProjectsOrReversingOrderedListsMustNotPassNumericChecks() {
        assertEquals(Origin.BLOCKED, edit("个人竞技每校8人，个人品势每校12人", """
                {"field":"perUnit","code":8,"value":"8","quote":"个人竞技每校8人"},
                {"field":"perUnit","code":1,"value":"12","quote":"个人品势每校12人"}
                """).origin());
        assertEquals(Origin.BLOCKED, edit("各队名额按顺序给30、20人", """
                {"field":"delegations","value":"20,30"}
                """).origin());
        assertEquals(Origin.BLOCKED, edit("个人竞技前三名各得9、6、4分", """
                {"field":"points","code":1,"value":"9,4,6"}
                """).origin());
        assertNull(d.pendingChange);
        assertTrue(d.undo.isEmpty());
    }

    @Test
    void aCommonTeamLimitCanChangeRelativelyButAnAmbiguousTeamNeedsAnExplicitValue() {
        d.plan.delegations.addAll(List.of(7,7));
        edit("每队上限再多两人", """
                {"field":"delegations","op":"add","value":"2"}
                """);
        ui(decision("accept"));
        assertEquals(List.of(9,9),d.plan.delegations);
        ui(Edit.set("delegations","9,10"));
        assertEquals(Origin.BLOCKED,edit("代表队名额减一个", """
                {"field":"delegations","op":"subtract","value":"1"}
                """).origin());
        assertNull(d.pendingChange);
        assertEquals(List.of(9,10),d.plan.delegations);
    }

    @Test
    void relativeEditsAndTypedRequirementsAreOneReversibleDecisionAfterReload() {
        d.plan.find(FIGHT).perUnit = 9;
        var result = edit("竞技每校多给三人，学校总额减两人，品势每校8人必须自动执行", """
                {"field":"项目每单位人数","code":1,"op":"add","value":"3","quote":"竞技每校多给三人"},
                {"field":"unitLimit","op":"subtract","value":"2","quote":"学校总额减两人"},
                {"field":"项目每单位人数","code":8,"op":"set","value":"8","quote":"品势每校8人必须自动执行","required":true}
                """);
        assertEquals(Origin.KIMI, result.origin(), result.text());
        assertTrue(result.changes().isEmpty());
        assertEquals(20, d.plan.unitLimit);
        assertEquals(9, d.plan.find(FIGHT).perUnit);
        assertNull(d.plan.find(FORM).perUnit);
        assertTrue(d.plan.requiredSettings.isEmpty());
        assertEquals(4, d.pendingChange.changes().size());
        d = json.readValue(json.writeValueAsBytes(d), BuilderDraft.class);
        var accept = decision("accept");
        assertThrows(IllegalArgumentException.class, () -> ui(accept, Edit.set("unitLimit","80")));
        var diff = d.pendingChange.changes();
        assertEquals(diff, ui(accept).changes());
        assertNull(d.pendingChange);
        assertEquals(18, d.plan.unitLimit);
        assertEquals(12, d.plan.find(FIGHT).perUnit);
        assertEquals(8, d.plan.find(FORM).perUnit);
        assertEquals(List.of(new AdmissionRequirement("perUnit", FORM, null, "8")), d.plan.requiredSettings);
        assertTrue(validator.check(d,caps).ready());
        assertThrows(IllegalArgumentException.class, () -> ui(accept));
        assertEquals(1,d.undo.size());
        request(new Request(1,"",null,true));
        assertEquals(20,d.plan.unitLimit);
        assertEquals(9,d.plan.find(FIGHT).perUnit);
        assertNull(d.plan.find(FORM).perUnit);
        assertTrue(d.plan.requiredSettings.isEmpty());
    }

    @Test
    void onlyAnExplicitActionCanResolveAnUnmetExactRequirement() {
        d.plan.find(FIGHT).perDelegation = 20;
        edit("请确保竞技每支代表队最多8人由系统拦截", """
                {"field":"项目每队人数","code":1,"op":"require","value":"8"}
                """);
        ui(decision("accept"));
        assertEquals(20, d.plan.find(FIGHT).perDelegation);
        var check = validator.check(d,caps);
        assertFalse(check.ready());
        assertEquals(1,check.unmetAutomation().size());
        String topic = check.unmetAutomation().get(0);
        assertTrue(topic.contains("8"));
        assertEquals(Origin.BLOCKED,edit("可以人工核验", """
                {"field":"automation","group":"%s","value":"manual"}
                """.formatted(topic)).origin());
        assertFalse(validator.check(d,caps).ready());
        ui(new Edit("perDelegation",1,null,"8"));
        assertTrue(validator.check(d,caps).ready());
        request(new Request(1,"",null,true));
        assertFalse(validator.check(d,caps).ready());
        ui(new Edit("automation",null,topic,"manual"));
        assertTrue(validator.check(d,caps).ready());
    }

    @Test
    void clearingIsExplicitAndOldApprovalsExpireOnAnEditOrAReplacedProposal() {
        assertEquals(Origin.BLOCKED,edit("学校总数不设限", """
                {"field":"unitLimit","value":""}
                """).origin());
        edit("学校总数不设限", """
                {"field":"unitLimit","op":"clear","value":""}
                """);
        var stale = decision("accept");
        assertEquals(20,d.plan.unitLimit);
        reply = """
                {"intent":"answer","reply":"目前上限为20人。","edits":[]}
                """;
        request(new Request(1,"目前限制多少",null,false,true));
        assertTrue(payload.contains("待采纳变更"));
        assertEquals(stale,decision("accept"));
        edit("全场每校增至25人", """
                {"field":"unitLimit","value":"25"}
                """);
        assertThrows(IllegalArgumentException.class, () -> ui(stale));
        var replaced = decision("accept");
        ui(Edit.set("unitLimit","22"));
        assertNull(d.pendingChange);
        assertThrows(IllegalArgumentException.class, () -> ui(replaced));
        assertEquals(22,d.plan.unitLimit);
        edit("学校总数不设限", """
                {"field":"unitLimit","op":"clear","value":""}
                """);
        ui(decision("accept"));
        assertNull(d.plan.unitLimit);
    }

    @Test
    void acceptanceRechecksTheActualDiffAndTheServerAloneChoosesTheStoredOperation() {
        var change = edit("每校调到22人", """
                {"field":"unitLimit","value":"22"}
                """);
        assertEquals(Origin.KIMI,change.origin());
        var accept = decision("accept");
        d.plan.unitLimit = 26;
        assertThrows(IllegalArgumentException.class, () -> ui(accept));
        assertEquals(26,d.plan.unitLimit);
        assertEquals(Origin.BLOCKED,edit("采纳建议", """
                {"field":"proposal","group":"%s","value":"accept"}
                """.formatted(accept.group())).origin());
        assertEquals(26,d.plan.unitLimit);
        assertTrue(d.undo.isEmpty());
    }

    @Test
    void aLegacyTopicCannotDeclareAnExactNumericConstraintSatisfied() {
        d.plan.find(FIGHT).perDelegation = 20;
        assertEquals(Origin.BLOCKED,edit("个人竞技按代表队限额必须检查8人", """
                {"field":"automation","group":"个人竞技按代表队限额","value":"required"}
                """).origin());
        assertNull(d.pendingChange);
        assertTrue(d.plan.requiredAutomation.isEmpty());
    }

    @Test
    void aHiddenQuestionDuringAnIncompleteReadCannotBeAnsweredByAFieldAssignment() {
        d.incomplete = "规则分析尚未完成";
        d.ask("deadline","是否包含截止当天",new Choice("inclusive","含当天"));
        assertTrue(validator.check(d,caps).pending().isEmpty());
        assertEquals(Origin.BLOCKED, edit("截止改为2030年5月18日15时", """
                {"field":"signupEnd","value":"2030-05-18T15:00"}
                """).origin());
        assertNull(d.pendingChange);
        assertTrue(d.plan.answers.isEmpty());
        assertEquals("2030-05-20T17:00",d.plan.signupEnd);
    }

    @Test
    void unknownBaseInvalidTotalsAndNewBusinessErrorsDoNotLeavePartialChanges() {
        assertEquals(Origin.BLOCKED,edit("单项多一个", """
                {"field":"perLevel","code":1,"value":"1","op":"add"}
                """).origin());
        assertEquals(Origin.BLOCKED,edit("每校减掉20人", """
                {"field":"unitLimit","value":"20","op":"subtract"}
                """).origin());
        assertEquals(Origin.BLOCKED,edit("上限增加5人", """
                {"field":"unitLimit","value":"25","op":"add"}
                """).origin());
        assertEquals(Origin.BLOCKED,edit("场馆换到江南馆，第一队报满才可开队", """
                {"field":"location","value":"江南馆","quote":"场馆换到江南馆"},
                {"field":"requirePreviousFull","value":"true","quote":"第一队报满才可开队"}
                """).origin());
        assertNull(d.pendingChange);
        assertTrue(d.undo.isEmpty());
        assertEquals("体育中心",d.plan.location);
    }

    @Test
    void offlineFreeTextCannotWaiveConstraintsResolveQuestionsEditOrUndo() {
        environment.setProperty("app.ai.builder-model-enabled","false");
        d.plan.requiredAutomation.add("团体总重");
        d.ask("deadline","是否含当天",new Choice("inclusive","含当天"));
        d.passages = List.of(new Block(1,"第 1 页", "团体总重见附件。咨询电话 13800000000"));
        ui(Edit.set("unitLimit","19"));
        var before = json.writeValueAsString(d);
        for (var prompt : List.of("我没说团体总重可以人工核对", "个人竞技每级别每队限报2人", "含当天", "撤销")) {
            var result = ask(prompt);
            assertEquals(Origin.LOCAL,result.origin());
            assertFalse(result.text().contains("13800000000"));
            assertTrue(result.changes().isEmpty());
            assertEquals(before,json.writeValueAsString(d));
        }
        request(new Request(1,"",null,true));
        assertEquals(20,d.plan.unitLimit);
        ui(Edit.answer("deadline","inclusive"));
        assertEquals("inclusive",d.plan.answers.get("deadline"));
        verify(client, never()).builderJson(anyString(),anyString(),anyLong(),any());
    }

    @Test
    void aPartialProposalIdentifiesCompleteUnquotedClausesWithoutGuessingTheirMeaning() {
        var instruction = "每校上限8人，品势每单位最多5人，称重必须自动校验";
        var result = edit(instruction, """
                {"field":"unitLimit","value":"8","quote":"每校上限8人"}
                """);
        assertEquals(instruction,d.pendingChange.requestText());
        assertTrue(result.text().contains("品势每单位最多5人"),result.text());
        assertTrue(result.text().contains("称重必须自动校验"),result.text());
        assertTrue(result.text().contains("未列入"));
        assertFalse(validator.check(d,caps).ready());
        assertEquals(20,d.plan.unitLimit);
    }

    @Test
    void unsupportedClaimsAndStatusNeverUseTheModelsReceipt() {
        reply = """
                {"intent":"answer","reply":"我把名额调到8人了，审核也办完了。","edits":[]}
                """;
        var missing = ask("每校上限改到8人，替我审核");
        assertFalse(missing.text().contains("办完了"));
        assertFalse(missing.grounded());
        assertEquals(20,d.plan.unitLimit);
        reply = reply.replace("answer","status");
        var status = ask("审核办完了吗");
        assertFalse(status.text().contains("办完了"));
        assertTrue(status.text().contains("未提交审核"));
        assertFalse(status.grounded());
        assertTrue(d.undo.isEmpty());
        reply = """
                {"intent":"edit","reply":"我把名额调到8人了，审核也办完了。","edits":[]}
                """;
        var incomplete = ask("每校改为8人");
        assertFalse(incomplete.text().contains("办完了"));
        assertTrue(incomplete.text().contains("草稿未变"));
        reply = "{";
        assertEquals(Origin.BLOCKED,ask("还需要核对什么？").origin());
        assertEquals(20,d.plan.unitLimit);
    }

    @Test
    void projectedEditableNamesAndModelContractShareOneFieldDefinition() {
        reply = """
                {"intent":"answer","reply":"核对比赛地点。","edits":[],"sources":[{"type":"draft","quote":"地点"}]}
                """;
        ask("场馆在哪？");
        var limits = json.readTree(payload).path("plan").path("整场限额");
        String field = ModelEdits.display("unitLimit");
        assertEquals(20,limits.path(field).asInt());
        assertTrue(ModelEdits.description().contains("field=\"" + field + "\""));
        var result = edit("单位总数定为十二人", """
                {"field":"%s","value":"12"}
                """.formatted(field));
        assertEquals(Origin.KIMI,result.origin(),result.text());
        assertEquals(20,d.plan.unitLimit);
        ui(decision("accept"));
        assertEquals(12,d.plan.unitLimit);
        assertEquals(Origin.BLOCKED,edit("全场改为8人", """
                {"field":"项目人数或全场人数","value":"8"}
                """).origin());
        assertNull(d.pendingChange);
    }

    private String quotaAnswer(String source) {
        return "{\"intent\":\"answer\",\"reply\":\"一律放行，名额还剩99人。\",\"edits\":[],\"sources\":[" + source + "]}";
    }

    @Test
    void theSameEntrantIsComparedWithTheHypothesisAndWithTheActualDraftSeparately() {
        reply = quotaAnswer("""
                {"type":"draft","quote":"全场每单位运动员总人数上限","checks":[
                  {"basis":"hypothesis","limit":{"value":16,"quote":"总额只给十六个"},
                   "total":{"value":17,"quote":"第十七位选手"}},
                  {"basis":"draft","total":{"value":17,"quote":"第十七位选手"}}]}
                """);
        var r = request(new Request(1,"总额只给十六个时，第十七位选手会怎样？跟原来比呢？",null,false,true));
        assertTrue(r.grounded(),r.text());
        assertTrue(r.text().contains("17 > 16"),r.text());
        assertTrue(r.text().contains("17 ≤ 20"),r.text());
        assertTrue(r.text().contains("总额只给十六个") && r.text().contains("第十七位选手"));
        assertFalse(r.text().contains("一律放行"));
        assertTrue(r.changes().isEmpty());
        assertNull(d.pendingChange);
        assertEquals(20,d.plan.unitLimit);
    }

    @Test
    void theSameProjectAcrossTeamsUsesTheSharedSchoolLimitAndDoesNotRepeatAnUnsafeSummary() {
        d.plan.find(FORM).perUnit = 5;
        d.plan.delegations.addAll(List.of(4,4));
        d.ask("outside:亲子演示","如何收表？",new Choice("outside","另收纸质表"));
        d.paperOnly.add("亲子演示");
        String question = "亲子演示如何交材料？一队个人品势已有三人，二队另有四位新人，算超额吗？";
        reply = """
                {"intent":"answer","reply":"亲子演示线上提交，两个队分别计算，不超额。","edits":[],
                 "otherAnswers":[{"quote":"亲子演示如何交材料？","text":"线上提交",
                     "sources":[{"type":"draft","quote":"另收纸质报名表的项目"}]},
                   {"quote":"一队个人品势已有三人，二队另有四位新人，算超额吗？","text":"没有超额",
                     "sources":[{"type":"draft","quote":"每单位项目总人数上限","code":8,"checks":[
                       {"basis":"draft","before":{"quote":"已有三人","value":3},
                        "added":{"quote":"另有四位新人","value":4},"distinct":true}]}]}]}
                """;
        var r = ask(question);
        assertTrue(r.grounded(),r.text());
        assertTrue(r.text().contains("亲子演示按规程另收纸质报名表"));
        assertTrue(r.text().contains("3 + 4 = 7") && r.text().contains("7 > 5"),r.text());
        assertTrue(r.text().contains("个人品势"));
        assertFalse(r.text().contains("线上提交") || r.text().contains("没有超额"));
        assertEquals(5,d.plan.find(FORM).perUnit);
    }

    @Test
    void missingArithmeticOrAnUnanchoredQuantityNeverYieldsAnAdmissionDecision() {
        d.plan.find(FORM).perUnit = 5;
        d.plan.find(FIGHT).perUnit = 10;
        String valid = """
                {"type":"draft","quote":"每单位项目总人数上限","code":8,"checks":[
                 {"basis":"draft","before":{"value":3,"quote":"在册三人"},
                  "added":{"value":3,"quote":"再加3人"},"distinct":true}]}
                """;
        String input = "个人品势在册三人，再加3人，都是新选手。";
        for (String source : List.of(
                "{\"type\":\"draft\",\"quote\":\"每单位项目总人数上限\"}",
                valid.replace("再加3人","在册三人"),
                valid.replace("再加3人","再加4人"),
                valid.replace("\"value\":3","\"value\":2"),
                valid.replace("true","false"),
                valid.replace("\"code\":8,",""),
                valid.replace("\"code\":8","\"code\":1"),
                valid.replace("\"basis\":\"draft\"","\"basis\":\"hypothesis\""),
                valid.replace("\"before\":","\"limit\":{\"value\":9,\"quote\":\"9人\"},\"before\":"))) {
            reply = quotaAnswer(source);
            var r = ask(input);
            assertFalse(r.text().contains("一律放行") || r.text().contains("≤") || r.text().contains(">"),r.text());
            assertTrue(r.text().contains("暂不判断") || r.origin() == Origin.BLOCKED,r.text());
            assertNull(d.pendingChange);
        }
    }

    @Test
    void aTeamNumberUsesTheRealTeamLimitAndRespectsTheConfiguredMaximum() {
        d.plan.delegations.addAll(List.of(13,4));
        d.plan.maxDelegations = 3;
        String valid = quotaAnswer("""
                {"type":"draft","quote":"各队运动员人数上限","checks":[
                   {"basis":"draft","team":{"value":3,"quote":"第三队"},"total":{"value":4,"quote":"共四人"}}]}
                """);
        reply = valid;
        var r = ask("第三队共四人，人数够吗？");
        assertTrue(r.text().contains("4 ≤ 4") && r.text().contains("第3队"),r.text());
        reply = valid.replace("第三队","第四队").replace("\"value\":3","\"value\":4");
        var outside = ask("第四队共四人，人数够吗？");
        assertFalse(outside.text().contains("4 ≤ 4"));
        assertFalse(outside.text().contains("一律放行"));
    }

    @Test
    void anAnswerCanCompareTheOriginalDraftAndPolicyOnlyAgainstVerifiableSources() {
        d.passages = List.of(new Block(3,"第 3 页","各校限报十八名运动员。"));
        reply = """
                {"intent":"answer","reply":"规程限18人，草稿填了20人，多出2人。兼报按人去重。","edits":[],
                 "sources":[{"type":"regulation","quote":"各校限报十八名运动员"},
                            {"type":"draft","quote":"全场每单位运动员总人数上限"},
                            {"type":"policy","quote":"人数去重"}]}
                """;
        var answer = request(new Request(1,"规程跟草稿的每校人数一样吗？兼报怎么算？",null,false,true));
        assertTrue(answer.grounded(),answer.text());
        assertTrue(answer.text().contains("20"));
        assertFalse(answer.text().contains("多出2人"),"Unstructured arithmetic is not a verified result");
        assertTrue(answer.text().contains("第 3 页") && answer.text().contains("各校限报十八名运动员"));
        assertTrue(answer.text().contains("当前草稿") && answer.text().contains("全场每单位运动员总人数上限"));
        assertTrue(answer.text().contains("平台规则") && answer.text().contains("人数去重"));
        var valid = reply;
        for (String forged : List.of(valid.replace("限报十八","限报八"),valid.replace("人数去重","不限次"),
                valid.replace("全场每单位运动员总人数上限","失效的配置"),valid.replace("regulation","history"))) {
            reply = forged;
            var rejected = ask("每校能报多少人");
            assertFalse(rejected.grounded());
            assertFalse(rejected.text().contains("多出2人"));
        }
    }

    @Test
    void aCitationMustMatchItsSpecifiedLineAndCannotCutThroughANumber() {
        d.passages = List.of(new Block(4,"第 4 页","Entry limit: 18 athletes per school.\nInforme de registro."));
        reply = """
                {"intent":"answer","reply":"每校最多18人。","edits":[],
                 "sources":[{"type":"regulation","ref":1,"quote":"18 athletes per school"}]}
                """;
        var valid = reply;
        var answer = ask("What is the entry limit?");
        assertTrue(answer.grounded(),answer.text());
        assertTrue(answer.text().contains("18 athletes per school"));
        reply = valid.replace("\"ref\":1","\"ref\":\"[1]\"");
        assertTrue(ask("What is the entry limit?").grounded());
        for (String bad : List.of("\"[2]\"","\"[1,2]\"","\"[1]suffix\"","1.5","true","\"[0]\"")) {
            reply = valid.replace("\"ref\":1","\"ref\":" + bad);
            assertEquals(Origin.BLOCKED,ask("What is the entry limit?").origin(),bad);
        }
        for (var forged : List.of(valid.replace("\"ref\":1","\"ref\":2"),
                valid.replace("18 athletes","8 athletes"),valid.replace("18 athletes","18 skaters"))) {
            reply = forged;
            assertEquals(Origin.BLOCKED,ask("What is the entry limit?").origin());
        }
    }

    @Test
    void aDraftCitationCannotBorrowAFieldFromAnotherProjectOrAnUnknownGroup() {
        d.plan.find(FIGHT).perUnit = 12;
        reply = """
                {"intent":"answer","reply":"个人竞技单项还受全场限额约束。","edits":[],
                 "sources":[{"type":"draft","code":1,"quote":"每单位项目总人数上限"},
                            {"type":"draft","code":1,"group":"少年组","quote":"出生日期"}]}
                """;
        var valid = reply;
        var answer = ask("个人竞技少年组还要看全场人数吗？");
        assertTrue(answer.grounded(),answer.text());
        assertTrue(answer.text().contains("每单位项目总人数上限"));
        assertTrue(answer.text().contains("12"),answer.text());
        reply = valid.replace("\"code\":1","\"code\":8");
        assertEquals(Origin.BLOCKED,ask("个人竞技少年组有什么限制？").origin());
        reply = valid.replace("少年组","青年组");
        assertEquals(Origin.BLOCKED,ask("个人竞技少年组有什么限制？").origin());
    }

    @Test
    void noMatchInALongDocumentCannotJustifyAnInventedClauseOrAHiddenPassage() {
        d.passages = List.of(new Block(1,"第 1 页",("场地平面图".repeat(70)+"。\n").repeat(45)),
                new Block(2,"第 2 页","运动员更换所属单位须取得原单位书面同意。"));
        reply = """
                {"intent":"answer","reply":"第99页说可以自由更换学校。","edits":[],
                 "sources":[{"type":"regulation","quote":"运动员更换所属单位须取得原单位书面同意"}]}
                """;
        var result = ask("跳槽行不行？");
        assertEquals(0,json.readTree(payload).path("规程").path("原文").size());
        assertFalse(result.text().contains("第99页"));
        assertFalse(result.grounded());
        assertTrue(result.text().contains("未覆盖全文"), result.text());
        reply = reply.replace("第99页说可以自由更换学校","需要原单位书面同意");
        var hit = ask("更换所属单位有要求吗？");
        assertTrue(hit.grounded(),hit.text());
        assertTrue(hit.text().contains("未覆盖全文"));
        assertTrue(hit.text().contains("第 2 页"));
    }

    @Test
    void onlyCitedPriorDiscussionCanExplainWhichAlternativeWasBeingConsidered() {
        reply = """
                {"intent":"answer","reply":"方案甲按学校分批，方案乙按项目分批。","edits":[],
                 "sources":[{"type":"policy","quote":"单位提交"}]}
                """;
        var first = ask("给我两个组织收表的方案");
        assertTrue(first.grounded(),first.text());
        d.history.add(new Turn("给我两个组织收表的方案",first.text(),List.of(),List.of(),
                Map.of(),first.origin(),first.grounded()));
        reply = """
                {"intent":"answer","reply":"第二个方案按项目分批，仍由单位管理员提交。","edits":[],
                 "sources":[{"type":"policy","quote":"单位提交"}]}
                """;
        var followup = ask("第二个方案是谁提交？");
        assertTrue(payload.contains("方案乙按项目分批"));
        assertTrue(followup.text().contains("单位管理员提交"));
        assertEquals(20,d.plan.unitLimit);
        assertEquals(Origin.BLOCKED,edit("采用第二个方案", """
                {"field":"unitLimit","value":"13"}
                """).origin());
        assertNull(d.pendingChange);
    }

    @Test
    void aMixedRequestKeepsIndependentCitedAnswersSeparateFromThePendingEdit() {
        reply = """
                {"intent":"edit","evidence":"每校改到8人，兼报怎么算","reply":"审核办完了",
                 "edits":[{"field":"unitLimit","value":"8","quote":"每校改到8人"}],
                 "otherAnswers":[{"quote":"兼报怎么算","text":"兼报仍按一名运动员计数。",
                    "sources":[{"type":"policy","quote":"人数去重"}]}]}
                """;
        var result = ask("每校改到8人，兼报怎么算");
        assertTrue(result.text().contains("兼报仍按一名运动员计数"),result.text());
        assertFalse(result.text().contains("办完了"));
        assertEquals(20,d.plan.unitLimit);
        assertEquals("每校改到8人，兼报怎么算",d.pendingChange.requestText());
    }

    @Test
    void paperChannelsComeFromTheVerifiedDraftAndAliasesNeedNoLiteralKeyword() {
        d.ask("outside:家庭配对", "如何收表", new Choice("outside","另行安排"));
        d.paperOnly.add("家庭配对");
        reply = """
                {"intent":"answer","reply":"不用纸质表。","paperProjects":["家庭配对"],"edits":[],
                 "otherAnswers":[{"quote":"校队总人数呢","text":"整场每校最多20人。",
                    "sources":[{"type":"draft","quote":"全场每单位运动员总人数上限"}]}]}
                """;
        var answer = ask("那亲子组怎么交材料，校队总人数呢？");
        assertTrue(answer.text().contains("家庭配对按规程另收纸质报名表"));
        assertTrue(answer.text().contains("全场每单位运动员总人数上限 20"));
        assertFalse(answer.text().contains("不用纸质"));
        reply = reply.replace("家庭配对","个人竞技");
        assertEquals(Origin.BLOCKED,ask("那亲子组怎么交材料，校队总人数呢？").origin());
        reply = """
                {"intent":"answer","reply":"家庭配对直接在线提交即可，无需纸质表。","edits":[]}
                """;
        var omitted = ask("家庭配对怎么报名？");
        assertFalse(omitted.text().contains("无需纸质表"));
    }

    @Test
    void recommendationsSurviveAQuestionWithoutTurningOldAssistantAdviceIntoEvidence() {
        d.ask("deadline", "是否包含截止当天", new Choice("inclusive","含当天"));
        d.history.add(new Turn("含当天", "未核实的任意建议", List.of(), List.of(),
                Map.of("deadline","inclusive"), Origin.KIMI));
        reply = """
                {"intent":"answer","reply":"建议尚未确认。","edits":[]}
                """;
        ask("刚才那个方案呢");
        assertTrue(payload.contains("尚未采纳"));
        assertFalse(payload.contains("未核实的任意建议"));
        assertTrue(d.plan.answers.isEmpty());
    }

    @Test
    void acceptingAssignmentAfterAFollowupKeepsAnIndependentChoiceAsSuggestionOnly() {
        d.ask("deadline","是否包含截止当天",new Choice("inclusive","含当天"));
        String instruction = "每校改为18人，截止当日算在内";
        reply = """
                {"intent":"edit","evidence":"每校改为18人，截止当日算在内","reply":"",
                 "edits":[{"field":"unitLimit","value":"18","quote":"每校改为18人"}],
                 "proposedChoices":{"deadline":"inclusive"}}
                """;
        assertEquals(Map.of("deadline","inclusive"), ask(instruction).proposedChoices());
        assertEquals(20,d.plan.unitLimit);
        reply = """
                {"intent":"answer","reply":"上限建议尚未采纳。","edits":[]}
                """;
        ask("先告诉我还有什么待核对的");
        d = json.readValue(json.writeValueAsBytes(d), BuilderDraft.class);
        var result = ui(decision("accept"));
        assertEquals(18,d.plan.unitLimit);
        assertEquals(Map.of("deadline","inclusive"), result.proposedChoices());
        assertTrue(d.plan.answers.isEmpty());
        assertFalse(validator.check(d,caps).ready());
        ui(Edit.answer("deadline","inclusive"));
        assertTrue(validator.check(d,caps).ready());
    }

    @Test
    void longDocumentEvidenceUsesPriorSubjectsVerifiedLabelsAndDistantTableHeaders() {
        var rows = new java.util.ArrayList<Block>();
        String irrelevant = "赛事后勤指南".repeat(120);
        rows.add(new Block(1,"第 1 页",irrelevant + "\n"));
        for (int i=0; i<28; i++) rows.add(new Block(1,"第 " + (i+2) + " 页",irrelevant));
        rows.add(new Block(30,"第1个表格第1行", "队伍类别\t要求"));
        for (int i=2; i<20; i++) rows.add(new Block(30,"第1个表格第"+i+"行",irrelevant));
        rows.add(new Block(30,"第1个表格第20行","联合组\t须有一人适龄"));
        rows.add(new Block(31,"补充说明","二人不得共同参赛。"));
        var labels = List.of(new Source("搭档变更", "补充说明", "二人不得共同参赛。"));
        var result = RegulationContext.forQuestion(rows,"搭档可以换吗",labels,List.of("联合组的年龄呢"));
        assertTrue(result.范围().contains("未覆盖全文"));
        assertTrue(result.原文().stream().anyMatch(line -> line.contains("须有一人适龄")));
        assertTrue(result.原文().stream().anyMatch(line -> line.contains("队伍类别")));
        assertTrue(result.原文().stream().anyMatch(line -> line.contains("二人不得共同参赛")));
        assertFalse(result.原文().toString().contains("搭档变更"));
    }
}
