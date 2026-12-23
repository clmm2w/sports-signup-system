package com.example.signupbackend.builder;

import com.example.signupbackend.service.AiSensitiveDataService;
import com.example.signupbackend.service.EventRegulationDocumentService;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.KimiAiClient;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BuilderSectionsTest {
    private final ObjectMapper json = new ObjectMapper();
    private final KimiAiClient client = mock(KimiAiClient.class);
    private final PlanValidator validator = new PlanValidator();
    private final BuilderModel model = new BuilderModel(client,new AiSensitiveDataService(),json,
            new MockEnvironment().withProperty("app.ai.builder-model-enabled","true"),new RequestRateLimiter());

    private static final String START = """
            {"sport":"taekwondo","outside":[],"eligibility":[],"staff":[],"tiebreaks":[],
             "limitRefs":[],"limitFacts":[],"executionFacts":[],"event":{"name":"2027年春季跆拳道邀请赛","host":"示例协会","location":"学校体育馆",
             "signupStart":"2026-12-15","signupEnd":"2027-01-15","gameStart":"2027-02-12","gameEnd":"2027-02-13",
             "deadlineText":"报名时间：2026年12月15日至2027年1月15日","deadlineType":"截止日","refs":[1,2,4,5,6]},"projects":[{"code":1,"refs":[7],"groups":[{"name":"A组",
             "start":"2013-09-01","end":"2014-08-31","male":["32kg","32kg+"],"refs":[8,9]}]}]}
            """;
    private static final String CONTINUE = """
            {"sport":"taekwondo","outside":[],"eligibility":[],"staff":[],"tiebreaks":[],
             "limitRefs":[],"limitFacts":[],"executionFacts":[],"projects":[{"code":1,"refs":[%d],"groups":[{"name":"A组",
              "female":["30kg","30kg+"],"refs":[%d]}]}]}
            """;
    private static final String RULES = """
            {"delegations":[],"quotas":%s,"teamQuotas":[],"across":[],"within":[],
             "memberOnce":[],"younger":[],"points":[],"declared":[],
             "manual":[],"policies":[],"automatic":[]}
            """;
    private static final String LIMIT = "全场每校可派十六名运动员。";

    private List<Block> pages() {
        var text = new ArrayList<Block>();
        text.add(new Block(1, "第 1 页", BASIC + FIGHTING.substring(0,FIGHTING.indexOf("女A组"))));
        for (int i = 2; i<58; i++)
            text.add(new Block(i, "第 " + i + " 页","记录".repeat(535) + i + "。"));
        text.add(new Block(58,"第 58 页","女A组：30kg、30kg+\n" + LIMIT));
        return text;
    }

    private BuilderDraft run(boolean failLast) {
        when(client.isConfigured()).thenReturn(true);
        var blocks = pages();
        var doc = model.document(blocks);
        int last = doc.lines().size()-1;
        assertEquals(2,doc.sections().size());
        when(client.builderPlanJson(anyString(),anyString(),anyLong(),any())).thenReturn(
                START,CONTINUE.formatted(last,last),RULES.formatted("[]"),
                failLast ? "{}" : RULES.formatted("[{\"quote\":\""+LIMIT+"\",\"measure\":\"运动员名额\",\"code\":-1,\"n\":16,\"ownerText\":\"每校\",\"owner\":\"单位\",\"partition\":\"合计\",\"force\":\"硬性\"}]"));
        var steps = new ArrayList<String>();
        var service = new EventBuilderService(null,null,new TaekwondoReader(),null,validator,null,model,null);
        var d = service.propose(4,blocks,TODAY,CAPS,steps::add);
        verify(client,times(4)).builderPlanJson(anyString(),anyString(),anyLong(),any());
        verify(client,times(2)).builderPlanJson(anyString(),contains(LIMIT),anyLong(),any());
        assertTrue(steps.stream().anyMatch(step -> step.contains("第 58 页")));
        return d;
    }

    @Test
    void theConflictingLimitsAreInDifferentModelInputsAndOnlyAppearOnce() throws Exception {
        when(client.isConfigured()).thenReturn(true);
        var blocks = new EventRegulationDocumentService(null).extractDraft("附件.docx",LiveBuilderSectionsTest.document(true));
        var source = model.document(blocks);
        assertEquals(2,source.sections().size());
        var body = source.passage(source.sections().get(0));
        var annex = source.passage(source.sections().get(1));
        assertTrue(body.contains("六人") && !body.contains("四名运动员"));
        assertTrue(annex.contains("四名运动员") && !annex.contains("六人"));
        assertTrue(annex.contains("男子体重级别") && annex.contains("34kg+"));
    }

    @Test
    void realWordFixtureSpansTwoInputsWithTheWeightTableHeadingAndFinalAttachment() throws Exception {
        when(client.isConfigured()).thenReturn(true);
        var blocks = new EventRegulationDocumentService(null).extractDraft("交流赛规程.docx",LiveBuilderSectionsTest.document());
        var source = model.document(blocks);
        assertEquals(2,source.sections().size());
        var start = source.sections().get(0);
        var end = source.sections().get(1);
        assertTrue(start.label().contains("个表格第"),start.label());
        assertTrue(end.label().contains("个表格第"),end.label());
        assertTrue(source.passage(start).contains("男子体重级别"));
        assertTrue(source.passage(end).contains("女子体重级别"));
        assertFalse(source.passage(start).contains("四名运动员"));
        assertTrue(source.passage(end).contains("四名运动员"));
        assertTrue(source.passage(end).contains("34kg+"));
    }

    @Test
    void assemblesSplitRowsAndAppliesTheOnlyLimitFoundOnTheLastPage() {
        var d = run(false);
        assertEquals("Kimi 生成 · 本地校验",d.analysisMode);
        assertEquals(4,d.plan.count());
        assertEquals(16,d.plan.unitLimit);
        assertTrue(d.sources.stream().anyMatch(s -> "第 58 页".equals(s.location()) && s.quote().equals(LIMIT)));
        assertTrue(validator.check(d,CAPS).ready(), () -> validator.check(d,CAPS).toString());
    }

    @Test
    void losingOneSectionNeverTurnsPartialRulesIntoAnUnrestrictedEvent() {
        var d = run(true);
        assertEquals(4,d.plan.count());
        assertNull(d.plan.unitLimit);
        assertFalse(validator.check(d,CAPS).ready());
        assertTrue(validator.check(d,CAPS).errors().stream().anyMatch(text -> text.contains("片段")));
    }

    @Test
    void retainsTableHeadingAndRejectsReferencesNotInTheSuppliedWindow() {
        var rows = new ArrayList<RegulationLines.Line>();
        for (int i=1;i<=120;i++)
            rows.add(new RegulationLines.Line("第 1 个表格第 " + i + " 行",i == 1 ? "出生日期及级别" : "比赛".repeat(330),""));
        var doc = new RegulationSections(rows);
        var second = doc.sections().get(1);
        assertTrue(second.context().contains(0));
        assertTrue(doc.passage(second).contains("出生日期及级别"));
        assertThrows(IllegalArgumentException.class,() -> doc.checkReferences(second,json.readValue(START, RegulationProposal.class)));
        int from = 0;
        for (var part : doc.sections()) {
            assertEquals(from, part.from());
            from = part.until();
        }
        assertEquals(rows.size(),from);
    }

    @Test
    void retainsBothAlternativesWhenAnAppendixContradictsTheBody() {
        var first = json.readValue(START,RegulationProposal.class);
        var other = json.readValue(START.replace("示例协会","学生联合会")
                .replace("2013-09-01","2013-01-01"),RegulationProposal.class);
        var pending = new ArrayList<String>();
        var proposal = new ProposalJoin(pending).projects(List.of(first,other));
        assertEquals(1,proposal.projects().size());
        assertEquals(1,proposal.projects().get(0).groups().size());
        assertTrue(pending.stream().anyMatch(m -> m.contains("示例协会") && m.contains("学生联合会")));
        assertTrue(pending.stream().anyMatch(m -> m.contains("2013-09-01") && m.contains("2013-01-01")));
    }
}
