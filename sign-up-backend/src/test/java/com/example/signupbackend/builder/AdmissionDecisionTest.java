package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.BuilderDraft.Edit;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;

class AdmissionDecisionTest {
    private final ObjectMapper json = new ObjectMapper();
    private final PlanEditor editor = new PlanEditor(json);
    private final PlanValidator validator = new PlanValidator();

    @Test
    void aLegacyScopeAnswerCannotAuthorizeAMissingOrDifferentProjectLimit() {
        var d = read(FIGHTING);
        String id = "quota:1:3";
        ask(d,id);
        d.plan.answers.put(id,"unit");
        assertFalse(validator.check(d,CAPS).ready());
        act(d, Edit.answer(id,"unit"));
        assertEquals(3,d.plan.find(1).perUnit);
        assertTrue(validator.check(d,CAPS).ready());
        d.plan.find(1).perUnit = 9;
        assertFalse(validator.check(d,CAPS).ready());
        assertThrows(IllegalArgumentException.class,() -> act(d,Edit.answer(id,"unit")));
        assertEquals(9,d.plan.find(1).perUnit);
        d.plan.answers.put(id,"reviewed");
        assertFalse(validator.check(d,CAPS).ready());
    }

    @Test
    void eventScopeChangesPreserveManualCapsAndTheOriginalPermissionToSplitTeams() {
        var draft = read(FIGHTING);
        draft.plan.unitLimit = 8;
        draft.plan.delegations.add(null);
        draft.plan.maxDelegations = 2;
        for (int i : List.of(1,2))
            EventQuotaDecision.ask(draft,new RegulationEvidence.Citation("第" + i + "段","名额八人",i,i),8);
        String a = draft.questions.get(0).id(), b = draft.questions.get(1).id();
        act(draft, Edit.answer(a,"unit"), Edit.answer(b,"team"));
        assertTrue(validator.check(draft,CAPS).ready());
        act(draft, Edit.answer(a,"team"), Edit.answer(b,"wait"));
        assertEquals(8,draft.plan.unitLimit);
        assertEquals(List.of(8),draft.plan.delegations);
        assertFalse(validator.check(draft,CAPS).ready());
        act(draft, Edit.answer(a,"unit"), Edit.answer(b,"unit"));
        assertEquals(8,draft.plan.unitLimit);
        assertEquals(java.util.Collections.singletonList(null),draft.plan.delegations);
        assertEquals(2,draft.plan.maxDelegations);
        act(draft, Edit.set("unitLimit","6"));
        assertEquals(2,validator.check(draft,CAPS).pending().size());
        assertThrows(IllegalArgumentException.class,() -> act(draft,Edit.answer(a,"unit")));
        assertEquals(6,draft.plan.unitLimit);
        assertFalse(draft.plan.answers.containsKey(a));
    }

    @Test
    void recheckedUnwaivableRequirementsPersistThroughEditsAndUndo() {
        var draft = read(FIGHTING);
        act(draft, Edit.set("unitLimit","8"));
        var candidate = read(FIGHTING);
        candidate.plan.unitLimit = 8;
        var cap = AdmissionRequirement.from(candidate.plan,Edit.set("require","unitLimit=8"));
        candidate.mandatorySettings.add(cap);
        new ProposalComparison(draft,candidate,2).collect();
        assertTrue(validator.check(draft,CAPS).ready());
        editor.undo(draft);
        assertFalse(validator.check(draft,CAPS).ready());
        assertTrue(validator.check(draft,CAPS).unmetAutomation().isEmpty(), "没有人工解除入口");
        act(draft, new Edit("automation",null,cap.label(),"manual"));
        assertFalse(validator.check(draft,CAPS).ready());
        act(draft, Edit.set("unitLimit","8"));
        assertTrue(validator.check(draft,CAPS).ready());
        candidate.mandatoryAutomation.add("不允许通过人工核对替代系统判定");
        new ProposalComparison(draft,candidate,3).collect();
        var restored = json.readValue(json.writeValueAsBytes(draft),BuilderDraft.class);
        assertTrue(validator.check(restored,CAPS).errors().stream().anyMatch(s -> s.contains("人工核对替代")));
        assertFalse(validator.check(restored,CAPS).ready());
    }

    @Test
    void recheckDoesNotLetUndoLoseNewRequirementsOrAcceptUnrelatedValues() {
        var draft = read(FIGHTING);
        act(draft, Edit.set("unitLimit","8"));
        var candidate = read(FIGHTING);
        candidate.plan.unitLimit = 8;
        candidate.plan.requiredSettings.add(new AdmissionRequirement("perUnit",1,null,"8"));
        new ProposalComparison(draft,candidate,2).collect();
        assertFalse(validator.check(draft,CAPS).ready());
        editor.undo(draft);
        assertFalse(validator.check(draft,CAPS).ready());
        act(draft,new Edit("perUnit",1,null,"8"));
        assertTrue(validator.check(draft,CAPS).ready());
    }

    @Test
    void teamRequirementsAreScopedToProjectGroupAndGender() {
        var draft = read(TEAM_EVENT);
        var team = draft.plan.find(9);
        var g = team.find("甲组");
        g.maleTeams = 2;
        g.femaleTeams = 1;
        var male = AdmissionRequirement.from(draft.plan,new Edit("require",9,"甲组","maleTeams=2"));
        var female = AdmissionRequirement.from(draft.plan,new Edit("require",9,"甲组","femaleTeams=2"));
        assertTrue(male.satisfiedBy(draft.plan));
        assertFalse(female.satisfiedBy(draft.plan));
        assertThrows(IllegalArgumentException.class,() -> AdmissionRequirement.from(draft.plan,
                new Edit("require",9,"不存在","femaleTeams=2")));
        draft.plan.projects.clear();
        assertFalse(male.satisfiedBy(draft.plan));
    }

    private void act(BuilderDraft d, Edit... changes) {
        editor.apply(d, List.of(changes), validator.check(d, CAPS).pending());
    }

    private void ask(BuilderDraft d, String key) {
        d.ask(key, "名额范围", new Choice("unit", "项目合计"), new Choice("level", "按小项"),
                new Choice("ignore", "不设上限"));
    }

    @Test
    void movingAnAnswerMustKeepAnIndependentLimitEvenWhenBothNumbersAreThree() {
        var d = read(FIGHTING);
        d.plan.find(1).perUnit = 3;
        String id = "quota:1:refA:3";
        ask(d, id);
        act(d, Edit.answer(id, "unit"));
        var saved = json.readValue(json.writeValueAsBytes(d), BuilderDraft.class);
        act(saved, Edit.answer(id, "level"));
        assertEquals(3, saved.plan.find(1).perUnit);
        assertEquals(3, saved.plan.find(1).perLevel);
        act(saved, Edit.answer(id, "ignore"));
        assertNull(saved.plan.find(1).perLevel);
        assertEquals(3, saved.plan.find(1).perUnit);
        editor.undo(saved);
        assertEquals(3, saved.plan.find(1).perLevel);
    }

    @Test
    void onlyTheLastContributingChoiceCanRemoveAnAnswerDerivedLimit() {
        var d = read(FIGHTING);
        String a = "quota:1:refA:3", b = "quota:1:refB:3";
        ask(d, a);
        ask(d, b);
        act(d, Edit.answer(a, "unit"), Edit.answer(b, "unit"));
        act(d, Edit.answer(a, "ignore"));
        assertEquals(3, d.plan.find(1).perUnit);
        act(d, Edit.answer(b, "level"));
        assertNull(d.plan.find(1).perUnit);
        assertEquals(3, d.plan.find(1).perLevel);
        act(d, new Edit("perLevel", 1, null, "5"));
        act(d, Edit.answer(b, "ignore"));
        assertEquals(5, d.plan.find(1).perLevel);
    }

    @Test
    void requirementChecksThePreciseFieldAndExpectedValueAcrossEditsAndUndo() {
        var d = read(FIGHTING);
        d.plan.find(1).perDelegation = 20;
        d.plan.find(1).perUnit = 8;
        d.plan.delegations.add(30);
        act(d, new Edit("require", 1, null, "perDelegation=8"));
        assertFalse(validator.check(d, CAPS).ready());
        String label = d.plan.unmetAutomation().get(0);
        assertTrue(label.contains("个人竞技") && label.contains("8"));
        act(d, new Edit("perDelegation", 1, null, "8"));
        assertTrue(validator.check(d, CAPS).ready());
        editor.undo(d);
        assertFalse(validator.check(d, CAPS).ready());
        act(d, new Edit("automation", null, label, "manual"));
        assertTrue(d.plan.unmetAutomation().isEmpty());
        assertTrue(d.plan.acceptedManual.contains(label));
        editor.undo(d);
        assertEquals(List.of(label), d.plan.unmetAutomation());
    }

    @Test
    void matchingGlobalQuotaDoesNotFulfilADifferentProjectRequirement() {
        var d = read(FIGHTING);
        d.plan.unitLimit = 12;
        act(d, Edit.set("require", "unitLimit=12"));
        assertTrue(d.plan.unmetAutomation().isEmpty());
        act(d, new Edit("require", 1, null, "perUnit=12"));
        assertFalse(validator.check(d, CAPS).ready());
        act(d, new Edit("perUnit", 1, null, "12"));
        assertTrue(validator.check(d, CAPS).ready());
        act(d, Edit.set("unitLimit", ""));
        assertFalse(validator.check(d, CAPS).ready());
    }
}
