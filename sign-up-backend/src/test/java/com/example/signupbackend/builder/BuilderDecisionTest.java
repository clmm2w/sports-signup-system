package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;

class BuilderDecisionTest {
    private final ObjectMapper json = new ObjectMapper();
    private final PlanEditor editor = new PlanEditor(json);
    private final PlanValidator validator = new PlanValidator();

    private List<Question> pending(BuilderDraft draft) {
        return validator.check(draft,CAPS).pending();
    }

    @Test
    void conflictingPermissionsAcrossProjectsNeedAnExplicitReviewInEitherOrder() {
        String forms = "\n个人品势比赛\nA组：2013年9月1日至2014年8月31日出生，男女分开。\nA组：太极四章\n";
        var allowed = new RegulationProposal.Permission("两个项目可以同时报名",List.of(1,8),true);
        var denied = new RegulationProposal.Permission("竞技和品势只能二选一",List.of(8,1),false);
        for (var permissions : List.of(List.of(allowed,denied),List.of(denied,allowed))) {
            var d = read(FIGHTING + forms);
            assertEquals(2,d.plan.projects.size());
            var source = new RegulationEvidence(List.of(
                    new RegulationLines.Line("第 1 页",allowed.quote(),allowed.quote()),
                    new RegulationLines.Line("第 2 页",denied.quote(),denied.quote())));
            var rule = json.readValue(BuilderModelTest.RULES.replace("\"across\":[]",
                    "\"across\":" + json.writeValueAsString(permissions)).replace("十二名","两人"),RegulationProposal.Conditions.class);
            var proposal = json.readValue(BuilderModelTest.PROJECTS,RegulationProposal.class);
            new ProposalRules(d,source).apply(rule,proposal);
            assertTrue(pending(d).stream().anyMatch(q -> q.title().contains("兼报条款相互矛盾")));
        }
    }

    @Test
    void unsupportedStoredFieldsAreAlsoBlockedAtTheFinalCheck() {
        var d = read(FIGHTING);
        var p = d.plan.find(1);
        p.byMember = true;
        p.groups.get(0).maleTeams = 1;
        var check = validator.check(d,CAPS);
        assertTrue(check.errors().stream().anyMatch(error -> error.contains("组合成员")));
        assertTrue(check.errors().stream().anyMatch(error -> error.contains("队数上限")));
    }

    @Test
    void olderEditorRequestsCanStillSaveAndTheReadOnlySwitchBlocksExplicitChanges() {
        var request = json.readValue("""
                {"revision":1,"message":"编辑","edits":[{"field":"contact","value":"组委会"}],"undo":false}
                """,Request.class);
        assertFalse(request.readOnly());
        var d = read(FIGHTING);
        var chat = new BuilderConversation(org.mockito.Mockito.mock(BuilderModel.class),editor,validator);
        var denied = new Request(1,request.message(),request.edits(),false,true);
        assertThrows(IllegalArgumentException.class, () -> chat.respond(3,d,denied,CAPS,s -> {}));
        assertTrue(d.undo.isEmpty());
        chat.respond(3,d,request,CAPS,s -> {});
        assertEquals("组委会",d.plan.contact);
    }

    @Test
    void applyingAStaleComparisonCannotOverwriteAnInterveningManualDecision() {
        var current = read(FIGHTING);
        var candidate = read(FIGHTING);
        current.plan.unitLimit = 11;
        candidate.plan.unitLimit = 18;
        new ProposalComparison(current,candidate,1).collect();
        String id = pending(current).get(0).id();
        editor.apply(current,List.of(Edit.set("unitLimit","7")),pending(current));
        var stale = assertThrows(IllegalArgumentException.class, () ->
                editor.apply(current,List.of(Edit.answer(id,"use")),pending(current)));
        assertTrue(stale.getMessage().contains("复核后"));
        assertEquals(7,current.plan.unitLimit);
        assertEquals(1,current.undo.size());
        new ProposalComparison(current,candidate,3).collect();
        assertEquals(1,pending(current).size());
        var next = pending(current).get(0);
        assertNotEquals(id,next.id());
        assertTrue(next.title().contains("7"));
        editor.apply(current,List.of(Edit.answer(next.id(),"keep")),pending(current));
        new ProposalComparison(current,candidate,5).collect();
        assertEquals(7,current.plan.unitLimit);
        assertTrue(pending(current).isEmpty());
        editor.undo(current);
        assertEquals(next.id(),pending(current).get(0).id());
    }

    @Test
    void multipleChangesCanBeAdoptedButAnOmittedCapCannotSilentlyDisappear() {
        var current = read(FIGHTING);
        var next = read(FIGHTING);
        current.plan.unitLimit = 10;
        current.plan.requirePreviousFull = true;
        current.plan.delegations.add(7);
        next.plan.delegations.add(8);
        next.plan.find(1).find("A组").female = List.of("32kg","32kg+");
        new ProposalComparison(current,next,1).collect();
        assertEquals(4,pending(current).size());
        assertEquals(2,current.proposedEdits.size());
        var choices = pending(current).stream().map(q -> Edit.answer(q.id(),
                current.proposedEdits.containsKey(q.id()) ? "use" : "manual")).toList();
        editor.apply(current,choices,pending(current));
        assertEquals(List.of(8),current.plan.delegations);
        assertEquals(10,current.plan.unitLimit);
        assertTrue(current.plan.requirePreviousFull);
        assertEquals(List.of("32kg","32kg+"),current.plan.find(1).find("A组").female);
        assertTrue(pending(current).isEmpty());
    }

    @Test
    void independentQuotasNeverAnswerEachOtherOrOverwriteAnExplicitCeiling() {
        var d = read(FIGHTING);
        for (int i : List.of(2,7)) d.ask("quota:1:"+i,"名额口径"+i,
                new Choice("unit","按项目"),new Choice("level","按小项"),new Choice("ignore","不设限"));
        editor.apply(d,List.of(new Edit("perLevel",1,null,"3")),pending(d));
        assertEquals(2,pending(d).size());
        editor.apply(d,List.of(Edit.answer("quota:1:7","unit")),pending(d));
        assertThrows(IllegalArgumentException.class,() ->
                editor.apply(d,List.of(Edit.answer("quota:1:2","level")),pending(d)));
        editor.apply(d,List.of(new Edit("perLevel",1,null,"4")),pending(d));
        assertEquals("unit",d.plan.answers.get("quota:1:7"));
        assertEquals("quota:1:2",pending(d).get(0).id());
        assertEquals(7,d.plan.find(1).perUnit);
        assertEquals(4,d.plan.find(1).perLevel);
        editor.apply(d,List.of(new Edit("perUnit",1,null,"6")),pending(d));
        assertEquals("custom",d.plan.answers.get("quota:1:7"));
        assertEquals(1,pending(d).size());
    }

    @Test
    void invalidScopeAndPartialQuotationsNeverAuthorizeEdits() {
        var d = read(FIGHTING);
        var edit = Edit.set("unitLimit","12");
        assertThrows(IllegalArgumentException.class, () ->
                ModelEdits.validate("先别改到十二人","改到十二人",List.of(edit)));
        for (var wrong : List.of(new Edit("unitLimit",1,null,"12"),new Edit("perUnit",null,null,"12"),
                new Edit("host",null,"A组","十二"),new Edit("start",1,null,"2013-09-01"))) {
            assertThrows(IllegalArgumentException.class,() -> ModelEdits.validate("十二","十二",List.of(wrong)));
        }
        assertThrows(IllegalArgumentException.class,() -> ModelEdits.validateAgainst(d.plan,"报名到1月10日18时",
                List.of(Edit.set("signupEnd","2027-01-10T23:59"))));
        assertDoesNotThrow(() -> ModelEdits.validateAgainst(d.plan,"报名到1月10日18时",
                List.of(Edit.set("signupEnd","2027-01-10T18:00"))));
        assertThrows(IllegalArgumentException.class,() -> ModelEdits.validateAgainst(d.plan,"加一个38kg",
                List.of(new Edit("male",1,"A组","38kg"))));
    }
}
