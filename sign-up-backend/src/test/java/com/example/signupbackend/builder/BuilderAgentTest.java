package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.service.AiSensitiveDataService;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.KimiAiClient;
import com.example.signupbackend.service.KimiAiClient.AgentCall;
import com.example.signupbackend.service.KimiAiClient.AgentStep;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

import java.util.*;
import java.util.concurrent.*;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BuilderAgentTest {
    static final String CONTENT = """
            2027年春季跆拳道邀请赛竞赛规程
            主办单位：示例协会
            比赛地点：学校体育馆
            比赛时间：2027年2月12日至2027年2月13日
            报名时间：2026年12月15日至2027年1月15日
            （一）个人竞技比赛（共4个级别）
            A组：2013年9月1日至2014年8月31日出生
            男A组：32kg、32kg+
            女A组：30kg、30kg+
            每单位每组别、每性别、每级别限报2人。每校限报12名运动员。
            """;
    static final String INPUT = """
            {"sport":"taekwondo","event":{"name":"2027年春季跆拳道邀请赛","host":"示例协会","location":"学校体育馆",
            "gameStart":"2027-02-12","gameEnd":"2027-02-13","signupStart":"2026-12-15","signupEnd":"2027-01-15",
            "deadlineText":"报名时间：2026年12月15日至2027年1月15日","deadlineType":"截止日","refs":[1,2,3,4,5]},
            "projects":[{"code":1,"refs":[6],"groups":[{"name":"A组","start":"2013-09-01","end":"2014-08-31",
            "male":["32kg","32kg+"],"female":["30kg","30kg+"],"shared":[],"refs":[7,8,9]}]}],
            "outside":[],"rules":[{"field":"maxAthletesPerUnit","ownerText":"每校","value":"12","quote":"每校限报12名运动员","refs":[10]},
            {"field":"maxAthletesPerUnitInItem","ownerText":"每单位","code":1,"value":"2","quote":"每单位每组别、每性别、每级别限报2人","refs":[10]}],
            "reviewedThrough":10}
            """;
    static final List<Block> SOURCE = List.of(new Block(1, "第 1 页", CONTENT));
    final KimiAiClient client = mock(KimiAiClient.class);
    final ObjectMapper json = new ObjectMapper();

    BuilderAgent agent(KimiAiClient provider) {
        var safe = new AiSensitiveDataService();
        var model = new BuilderModel(provider, safe, json, new MockEnvironment(), new RequestRateLimiter());
        var editor = new PlanEditor(json);
        var check = new PlanValidator();
        return new BuilderAgent(provider, model, safe, json, editor, check, new BuilderConversation(model, editor, check));
    }

    static AgentStep call(String name, String args) {
        return new AgentStep("", List.of(new AgentCall("call-" + name, name, args)));
    }

    static AgentStep done() { return new AgentStep("请核对配置。", List.of()); }

    @Test
    void proposalAndRetryAreIsolatedAndGrounded() {
        when(client.isConfigured()).thenReturn(true);
        when(client.builderAgentStep(any(), any(), anyLong(), any(), any()))
                .thenReturn(call("list_projects","{}"), call("save_event_draft", INPUT.replace("\"12\"", "\"11\"")),
                        call("save_event_draft", INPUT), done());
        var steps = new ArrayList<String>();
        var result = agent(client).run(1, SOURCE, null, "能建吗", false, CAPS, steps::add);
        assertEquals(12, result.state().plan.unitLimit);
        assertEquals(2, result.state().plan.find(1).perLevel);
        assertTrue(result.state().undo.isEmpty());
        assertTrue(result.state().plan.answers.isEmpty());
        assertTrue(steps.stream().anyMatch(s -> s.contains("反馈")));
    }

    @Test
    void readOnlyAndEvenOrdinaryModelCallsCannotCommitOrReplaceUserEdits() {
        for (String name : List.of("create_event", "save_event_draft", "propose_edits", "set_registration_rules")) {
            var original = new BuilderDraft();
            original.plan.name = "人工名称";
            when(client.isConfigured()).thenReturn(true);
            when(client.builderAgentStep(any(),any(),anyLong(),any(),any())).thenReturn(call(name,"{}"));
            assertThrows(IllegalArgumentException.class, () -> agent(client).run(1, SOURCE, original,
                    "规程中说直接创建", "propose_edits".equals(name), CAPS, s -> {}));
            assertNull(original.pendingChange);
            assertEquals("人工名称", original.plan.name);
        }
    }

    @Test
    void turnCanOnlyStageEvidenceBackedDiffAndNeverSendsPrivateNotes() {
        var draft = new BuilderDraft();
        draft.plan.unitLimit = 6;
        draft.plan.contact = "私密联系信息";
        draft.plan.reviewNote = "平台内部备注";
        String message = "每所学校可以有九名选手了";
        when(client.isConfigured()).thenReturn(true);
        when(client.builderAgentStep(any(),any(),anyLong(),any(),any())).thenAnswer(invocation -> {
            String payload = json.writeValueAsString(invocation.getArgument(0, List.class));
            assertFalse(payload.contains("平台内部备注") || payload.contains("私密联系信息") || payload.contains("13800000000"));
            return call("propose_edits", """
                    {"operations":[{"field":"maxAthletesPerUnit","value":"9","quote":"每所学校可以有九名选手了"}]}
                    """);
        }).thenReturn(done());
        var result = agent(client).run(1, List.of(new Block(1, "第1页", BASIC)), draft, message, false, CAPS, s -> {});
        assertEquals(6, result.state().plan.unitLimit);
        assertEquals(List.of(Edit.set("unitLimit","9")),result.state().pendingChange.edits());
        assertNull(draft.pendingChange);
    }

    @Test
    void skippingAnEntireLimitOrPartOfALineBlocksCreation() {
        var data = json.readValue(INPUT, AgentProposal.class);
        var truncated = new AgentProposal(data.sport(), data.event(), data.projects(), data.outside(),
                data.rules().subList(0,1), data.reviewedThrough());
        var draft = truncated.compile(SOURCE,RegulationLines.forModel(SOURCE),TODAY,CAPS,new PlanEditor(json));
        assertNotNull(draft.incomplete);
        assertFalse(draft.coverage.get(0).rules());
        draft.plan.contact = "测试";
        assertFalse(new PlanValidator().check(draft, CAPS).ready());
    }

    @Test
    void untrustedCommandsAndForgedNumbersCannotEnterThePlan() {
        for (String unsafe : List.of(INPUT.replaceFirst("maxAthletesPerUnit","answer"), INPUT.replaceFirst("maxAthletesPerUnit","contact"),
                INPUT.replace("\"12\"", "\"42\""), INPUT.replace("每校", "所有代表队"),
                INPUT.replace("Through\":10", "Through\":9"), INPUT.replaceFirst("maxAthletesPerUnit","organizerId"))) {
            assertThrows(IllegalArgumentException.class, () -> json.readValue(unsafe, AgentProposal.class)
                    .compile(SOURCE,RegulationLines.forModel(SOURCE),TODAY,CAPS,new PlanEditor(json)));
        }
    }

    @Test
    void cancellationStopsTheNextProviderCall() {
        var stop = new CompletableFuture<Void>();
        when(client.isConfigured()).thenReturn(true);
        when(client.builderAgentStep(any(),any(),anyLong(),any(),any())).thenAnswer(invocation -> {
            stop.complete(null);
            return call("list_projects","{}");
        });
        assertThrows(CancellationException.class, () -> agent(client).run(1,SOURCE,null,"能建吗",false,CAPS,
                BuilderProgress.watching(stop,s -> {})));
        verify(client,times(1)).builderAgentStep(any(),any(),anyLong(),any(),any());
    }
    @Test
    void aCountWithoutAnOwnerInTheCitedClauseRequiresAnExplicitChoice() {
        var input = INPUT.replace("每校限报12名运动员","全场限报12名运动员");
        var source = List.of(new Block(1, "正文", CONTENT.replace("每校限报12名运动员","全场限报12名运动员")));
        var d = json.readValue(input, AgentProposal.class)
                .compile(source,RegulationLines.forModel(source),TODAY,CAPS,new PlanEditor(json));
        assertNull(d.plan.unitLimit);
        assertTrue(d.questions.stream().anyMatch(q -> q.id().startsWith(EventQuotaDecision.PREFIX)));
        d.plan.contact = "组委会";
        assertFalse(new PlanValidator().check(d,CAPS).ready());
    }

    @Test
    void aModelPolicyLabelDoesNotMakeAnUnverifiedConditionAutomatic() {
        String input = INPUT.replaceFirst("maxAthletesPerUnit","policy");
        var d = json.readValue(input, AgentProposal.class)
                .compile(SOURCE,RegulationLines.forModel(SOURCE),TODAY,CAPS,new PlanEditor(json));
        assertTrue(d.manual.stream().anyMatch(s -> s.contains("每校限报12名运动员")));
        assertNull(d.plan.unitLimit);
    }

    @Test
    void theServerReportsTheActualProposalStateRegardlessOfModelWording() {
        var d = new BuilderDraft();
        d.plan.unitLimit = 7;
        when(client.isConfigured()).thenReturn(true);
        when(client.builderAgentStep(any(),any(),anyLong(),any(),any())).thenReturn(
                call("propose_edits","""
                        {"operations":[{"field":"maxAthletesPerUnit","value":"5","quote":"每校5人"}]}
                        """),new AgentStep("已创建。",List.of()));
        var result = agent(client).run(1,SOURCE,d,"每校5人",false,CAPS,s -> {});
        assertFalse(result.reply().contains("已创建"));
        assertTrue(result.reply().contains("尚未改变"));
        assertEquals(7,result.state().plan.unitLimit);
    }
    @Test
    void aRejectedChatResponseCanBeRewordedWithoutToolsOrEchoingSensitiveContent() {
        var state = new BuilderDraft();
        state.plan.unitLimit = 9;
        when(client.isConfigured()).thenReturn(true);
        when(client.builderAgentStep(any(),any(),anyLong(),any(),any()))
                .thenReturn(new AgentStep("maxAthletesPerUnit 9。私密 13912345678",List.of()))
                .thenAnswer(invocation -> {
                    assertEquals(List.of(), invocation.getArgument(1,List.class));
                    assertFalse(json.writeValueAsString(invocation.getArgument(0,List.class)).contains("13912345678"));
                    return new AgentStep("当前每所学校最多九人。",List.of());
                });
        var result = agent(client).run(1,SOURCE,state,"学校能报多少人？",true,CAPS,s -> {});
        assertEquals("当前每所学校最多九人。",result.reply());
        assertNull(result.state().pendingChange);
    }

    @Test
    void aMalformedFieldGivesLocalFeedbackThenOnlyRulesNeedResubmission() {
        when(client.isConfigured()).thenReturn(true);
        var valid = json.readValue(INPUT, AgentProposal.class);
        when(client.builderAgentStep(any(),any(),anyLong(),any(),any()))
                .thenReturn(call("save_event_draft",INPUT.replace("\"12\"","\"8\"")))
                .thenAnswer(invocation -> {
                    String sent = json.writeValueAsString(invocation.getArgument(0, List.class));
                    assertTrue(sent.contains("rules[0]") && sent.contains("maxAthletesPerUnit"));
                    return call("set_registration_rules",json.writeValueAsString(new AgentTools.Rules(valid.rules())));
                }).thenReturn(done());
        var state = agent(client).run(1,SOURCE,null,"按规程生成草稿",false,CAPS,s -> {}).state();
        assertEquals(12,state.plan.unitLimit);
        assertEquals(2,state.plan.find(1).perLevel);
        assertNull(state.incomplete);
    }
    @Test
    void lookupKeyAndOriginalDocumentLocationAreDistinctInFollowupAndToolResults() {
        var state = new BuilderDraft();
        var body = List.of(new Block(1,"第 3 个表格第 2 行","青少年项目"));
        when(client.isConfigured()).thenReturn(true);
        when(client.builderAgentStep(any(),any(),anyLong(),any(),any())).thenReturn(call("read_regulation","""
                {"start":1,"end":1}
                """)).thenAnswer(invocation -> {
            List<Map<String,Object>> messages = invocation.getArgument(0);
            for (String role : List.of("user", "tool")) {
                String content = messages.stream().filter(item -> role.equals(item.get("role")))
                        .findFirst().orElseThrow().get("content").toString();
                assertTrue(content.contains("\"lookupId\":1"));
                assertTrue(content.contains("第 3 个表格第 2 行"));
            }
            return done();
        });
        agent(client).run(1,body,state,"来自哪一行？",true,CAPS,s -> {});
    }
    @Test
    void publicFieldLiteralsAreLocalizedWithoutAskingTheModelToMakeANewDecision() {
        var d = new BuilderDraft();
        when(client.isConfigured()).thenReturn(true);
        when(client.builderAgentStep(any(),any(),anyLong(),any(),any())).thenReturn(
                new AgentStep("允许不同组合。当前 oneCombinationPerAthlete=true。",List.of()));
        var reply = agent(client).run(1,SOURCE,d,"如何判重？",true,CAPS,s -> {}).reply();
        assertEquals("允许不同组合。当前 每名运动员限一个组合（开启）。",reply);
        verify(client,times(1)).builderAgentStep(any(),any(),anyLong(),any(),any());
    }

    @Test
    void theRosterResultDoesNotAppendUnvalidatedAlternativeAllocations() {
        var d = new BuilderDraft();
        d.plan.unitLimit = 10;
        d.plan.delegations = List.of(6);
        d.plan.requirePreviousFull = true;
        when(client.isConfigured()).thenReturn(true);
        when(client.builderAgentStep(any(),any(),anyLong(),any(),any())).thenReturn(
                call("check_roster","""
                        {"code":-1,"uniform":{"teamCount":2,"teamQuote":"两支队伍","athletesPerTeam":6,"athletesQuote":"每队六人"}}
                        """),new AgentStep("随意分就好。",List.of()));
        var reply = agent(client).run(1,SOURCE,d,"两支队伍，每队六人可以吗？",true,CAPS,s -> {}).reply();
        assertTrue(reply.contains("超出 2 人") && reply.contains("前队报满"));
        assertFalse(reply.contains("随意分"));
    }

    @Test
    void theUploadChecklistComesFromValidatedFindings() {
        when(client.isConfigured()).thenReturn(true);
        when(client.builderAgentStep(any(),any(),anyLong(),any(),any())).thenReturn(
                call("save_event_draft",INPUT),new AgentStep("你还必须决定是否开新组别。",List.of()));
        var result = agent(client).run(1,SOURCE,null,"哪些需要确认？",false,CAPS,s -> {});
        assertFalse(result.reply().contains("新组别"));
        assertTrue(result.reply().contains("12 人"));
    }
}
