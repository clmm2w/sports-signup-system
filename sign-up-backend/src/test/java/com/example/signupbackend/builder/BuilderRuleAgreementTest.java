package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Edit;
import com.example.signupbackend.builder.RegulationProposal.Conditions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Independently supplied claims. No text goes to a model or a live database. */
class BuilderRuleAgreementTest {
    private final ObjectMapper json = new ObjectMapper();
    private final PlanEditor editor = new PlanEditor(json);
    private final PlanValidator validator = new PlanValidator();

    private BuilderDraft compile(String facts, String rules, String... rows) {
        var d = read(FIGHTING);
        var lines = new ArrayList<RegulationLines.Line>();
        for (var row : rows) lines.add(new RegulationLines.Line("第" + (lines.size()+1) + "段",row,row));
        var input = json.readValue("{\"event\":{}," + facts + "}", RegulationProposal.class);
        new ProposalRules(d,new RegulationEvidence(lines)).apply(json.readValue(rules,Conditions.class),input);
        return d;
    }

    private void act(BuilderDraft draft, Edit... edits) {
        editor.apply(draft,List.of(edits),validator.check(draft,CAPS).pending());
    }

    @Test
    void independentQuotaWithoutAValidatedRuleMustMatchTheActualFieldAfterReloadAndUndo() {
        for (String counter : List.of("人","席","名")) {
            String row = "个人竞技院系总配额为十七" + counter;
            var draft = compile("""
                    "limitFacts":[{"quote":"%s","refs":[1],"scope":"单位","code":1,"n":17,"force":"硬性"}]
                    """.formatted(row),"{}",row);
            var id = draft.questions.get(0).id();
            assertTrue(id.startsWith(QuotaReview.PREFIX));
            assertNull(draft.plan.find(1).perUnit);
            assertThrows(IllegalArgumentException.class, () -> act(draft,Edit.answer(id,"manual")));
            act(draft,Edit.set("unitLimit","17"),new Edit("perLevel",1,null,"17"));
            assertThrows(IllegalArgumentException.class, () -> act(draft,Edit.answer(id,"verify0")));
            act(draft,Edit.answer(id,"wait"));
            assertFalse(validator.check(draft,CAPS).ready());
            act(draft,new Edit("perUnit",1,null,"17"),Edit.answer(id,"verify0"));
            var stored = json.readValue(json.writeValueAsBytes(draft),BuilderDraft.class);
            assertTrue(validator.check(stored,CAPS).ready(),validator.check(stored,CAPS).toString());
            act(stored,new Edit("perUnit",1,null,"18"));
            assertFalse(validator.check(stored,CAPS).ready());
            editor.undo(stored);
            assertTrue(validator.check(stored,CAPS).ready());
            editor.undo(stored);
            assertFalse(validator.check(stored,CAPS).ready());
        }
    }

    @Test
    void aWeakenedSecondReadingDoesNotReleaseAHardQuota() {
        String text = "个人竞技各代表处十三名";
        var draft = compile("""
                "limitFacts":[{"quote":"%s","refs":[1],"scope":"单位","code":1,"n":13,"force":"硬性"}]
                """.formatted(text),"""
                {"quotas":[{"quote":"%s","refs":[1],"measure":"运动员名额","ownerText":"各代表处",
                "owner":"单位","subject":"个人竞技","partition":"合计","code":1,"n":13,"force":"原则"}]}
                """.formatted(text),text);
        assertNull(draft.plan.find(1).perUnit);
        draft.questions.forEach(q -> draft.plan.answers.put(q.id(),"manual"));
        assertTrue(validator.check(draft,CAPS).pending().stream().anyMatch(q -> q.id().startsWith(QuotaReview.PREFIX)));
    }

    @Test
    void anUnwaivableMandateSurvivesDeletionDowngradeAndRedirection() {
        String cap = "各代表处全场限三十名";
        String other = "各代表处线下核查在读证明";
        String mandate = "平台必须严格控制配额，谢绝人工干预";
        String fact = """
                {"quote":"%s","refs":[3],"ruleQuote":"%s","ruleRefs":[1],"forbidManual":true}
                """.formatted(mandate,cap);
        String rules = """
                {"quotas":[{"quote":"%s","refs":[1],"measure":"运动员名额","ownerText":"各代表处",
                "owner":"单位","subject":"","partition":"合计","code":-1,"n":30,"force":"硬性"}],"automatic":[%%s]}
                """.formatted(cap);
        for (String replacement : List.of("",fact.replace(cap,other).replace("[1]","[2]"),
                fact.replace("true","false"),fact)) {
            var d = compile("\"executionFacts\":[" + fact + "]",rules.formatted(replacement),cap,other,mandate);
            assertEquals(30,d.plan.unitLimit);
            if (replacement.contains(cap)) {
                assertTrue(validator.check(d,CAPS).ready());
                assertEquals(1,d.mandatorySettings.size());
                act(d,Edit.set("unitLimit","31"));
            } else assertFalse(d.mandatoryAutomation.isEmpty());
            d.plan.requiredAutomation.clear();
            d.plan.requiredSettings.clear();
            assertFalse(validator.check(d,CAPS).ready());
        }
    }

    @Test
    void anUnresolvedEventOwnerIsADecisionEvenIfOneReadingWasConfident() {
        String row = "公开赛只设十二个名额，参赛选手共十二名";
        var draft = compile("""
                "limitFacts":[{"quote":"参赛选手共十二名","refs":[1],"scope":"单位","code":-1,"n":12}]
                ""","""
                {"quotas":[{"quote":"参赛选手共十二名","refs":[1],"measure":"运动员名额","code":-1,
                "n":12,"ownerText":"","owner":"未说明","partition":"未说明","force":"冲突"}]}
                """,row);
        assertNull(draft.plan.unitLimit);
        assertEquals(1,draft.questions.size());
        var id = draft.questions.get(0).id();
        assertTrue(id.startsWith(EventQuotaDecision.PREFIX));
        act(draft,Edit.answer(id,"wait"));
        assertFalse(validator.check(draft,CAPS).ready());
        act(draft,Edit.answer(id,"team"));
        assertEquals(List.of(12),draft.plan.delegations);
        assertNull(draft.plan.unitLimit);
        assertTrue(validator.check(draft,CAPS).ready());
    }
}
