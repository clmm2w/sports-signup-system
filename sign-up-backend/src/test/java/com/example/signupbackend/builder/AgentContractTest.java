package com.example.signupbackend.builder;

import com.example.signupbackend.builder.AgentProposal.Clause;
import com.example.signupbackend.builder.AgentTools.*;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static com.example.signupbackend.builder.BuilderAgentTest.CONTENT;
import static com.example.signupbackend.builder.BuilderAgentTest.INPUT;
import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static org.junit.jupiter.api.Assertions.*;

class AgentContractTest {
    private final ObjectMapper json = new ObjectMapper();
    private final PlanEditor editor = new PlanEditor(json);
    private static final String LIMIT = "各参赛单位可报2支代表队";
    private static final String CAP = "每支代表队最多7位运动员";
    private static final String FULL = "先填满上一队才能启用下一队";
    private static final String ROW = LIMIT + "，" + CAP + "。" + FULL + "。";

    private Clause rule(String key, String value, String quote, String owner) {
        return new Clause(key, -1, null, value, quote, List.of(11), owner, false, null);
    }

    private AgentProposal proposal(Clause... additional) {
        var data = json.readValue(INPUT,AgentProposal.class);
        var rules = new ArrayList<>(data.rules());
        rules.addAll(List.of(additional));
        return new AgentProposal(data.sport(),data.event(),data.projects(),data.outside(),rules,11);
    }

    private BuilderDraft compile(String row, AgentProposal proposal) {
        var body = List.of(new Block(1,"正文", CONTENT + row));
        return proposal.compile(body,RegulationLines.forModel(body),TODAY,CAPS,editor);
    }

    @Test
    void guideSchemaAndReadbackUseBusinessTermsAndNeverExposeEditorState() {
        var draft = compile(ROW, proposal(rule("maxAthletesPerTeam","7",CAP,"每支代表队"),
                rule("requirePreviousTeamFull","true",FULL,""),rule("maxTeamsPerUnit","2",LIMIT,"")));
        assertNull(draft.incomplete);
        var p = draft.plan;
        assertEquals(2,p.maxDelegations);
        assertEquals(List.of(7),p.delegations);
        assertTrue(p.requirePreviousFull);
        assertEquals(12,p.unitLimit);
        assertNull(p.find(1).perDelegation);
        p.contact = "private-contact";
        p.reviewNote = "private-note";
        p.answers.put("private-confirmation-id","yes");
        var snapshot = AgentHandbook.plan(p);
        assertEquals(7,snapshot.get("maxAthletesPerTeam"));
        assertEquals(2,snapshot.get("maxTeamsPerUnit"));
        assertEquals(true,snapshot.get("requirePreviousTeamFull"));
        var contract = json.writeValueAsString(List.of(AgentHandbook.capabilities(CAPS,true,true),
                Arrays.stream(AgentTools.values()).map(t -> t.definition).toList(),snapshot));
        for (String raw : List.of("delegations","maxDelegations","requirePreviousFull","unitLimit","perLevel",
                "perUnit","perDelegation","private-note","private-contact","private-confirmation-id","reviewNote","ownerId"))
            assertFalse(contract.contains(raw), raw);
        for (AgentField field : AgentField.values()) assertTrue(contract.contains(field.name()));
    }

    @Test
    void oneLongQuotationCannotCoverBothKindsOfNumbersOrTurnATeamCountIntoPeople() {
        var shortForm = LIMIT + "，" + CAP;
        var incomplete = compile(shortForm,proposal(rule("maxTeamsPerUnit","2",shortForm,"")));
        assertNotNull(incomplete.incomplete);
        for (String value : List.of("2","2,7","0","1.5","不限"))
            assertThrows(IllegalArgumentException.class, () -> compile(shortForm,
                    proposal(rule("maxTeamsPerUnit","2",LIMIT,""),rule("maxAthletesPerTeam",value,shortForm,"每支代表队"))));
        assertThrows(IllegalArgumentException.class, () -> compile(CAP,proposal(rule("maxAthletesPerTeam","7",CAP,"每支代表队"))));
        assertThrows(IllegalArgumentException.class, () -> compile(ROW,proposal(rule("delegations","2,7",ROW,""))));
    }

    @Test
    void differentTeamLimitsRequireEachOrdinalAndADistinctTeamCount() {
        String first = "第一队上限5人", second = "第二队上限3人";
        String row = first + "，" + second + "。" + LIMIT;
        var a = new Clause("maxAthletesPerTeam",-1,null,"5",first,List.of(11),"第一队",false,1);
        var b = new Clause("maxAthletesPerTeam",-1,null,"3",second,List.of(11),"第二队",false,2);
        var count = rule("maxTeamsPerUnit","2",LIMIT,"");
        var d = compile(row,proposal(b,count,a));
        assertNull(d.incomplete);
        assertEquals(List.of(5,3),d.plan.delegations);
        assertThrows(IllegalArgumentException.class, () -> compile(row,proposal(a,count)));
        assertThrows(IllegalArgumentException.class, () -> compile(row,proposal(a,b)));
        assertThrows(IllegalArgumentException.class, () -> compile(row,proposal(a,a,count)));
    }

    @Test
    void editsKeepTheModeIndependentOfTheCapacityAndUseTheSameFieldNamesForQuotaChecks() {
        var state = new BuilderDraft();
        String teams = "每校最多2支代表队", cap = "每队上限5人";
        var operation = new Operation("maxTeamsPerUnit",-1,null,"2","set",teams,false);
        var people = new Operation("maxAthletesPerTeam",-1,null,"5","set",cap,false);
        var enable = new Operation("allowMultipleTeams",-1,null,"true","set",teams,false);
        String message = teams + "，" + cap;
        var batch = new Changes(List.of(operation,people,enable)).prepare(state.plan,message);
        editor.apply(state,batch.edits(),List.of());
        assertEquals(2,state.plan.maxDelegations);
        assertEquals(List.of(5),state.plan.delegations);
        var query = new Calculation("maxAthletesPerTeam",-1,new QuotaCalculation("draft",null,
                new QuotaCalculation.Quantity(7,"7名选手"),null,null,null,
                new QuotaCalculation.Quantity(2,"第2队"),null,null,null));
        assertTrue(query.render(state.plan,"第2队有7名选手行吗").contains("超出 2 人"));
        var clear = new Operation("maxAthletesPerTeam",-1,null,"","clear","取消各队人数上限",false);
        editor.apply(state,new Changes(List.of(clear)).prepare(state.plan,clear.quote()).edits(),List.of());
        assertEquals(Collections.singletonList(null),state.plan.delegations);
        assertEquals(2,state.plan.maxDelegations);
        var disable = new Operation("allowMultipleTeams",-1,null,"false","set","改成只允许一队",false);
        editor.apply(state,new Changes(List.of(disable)).prepare(state.plan,disable.quote()).edits(),List.of());
        assertTrue(state.plan.delegations.isEmpty());
        assertNull(state.plan.maxDelegations);
        assertThrows(IllegalArgumentException.class, () -> new Changes(List.of(people)).prepare(state.plan,message));
        var raw = new Operation("delegations",null,null,"2,5","set",message,false);
        assertThrows(IllegalArgumentException.class, () -> new Changes(List.of(raw)).prepare(state.plan,message));
    }

    @Test
    void laterToolCallsCannotDowngradeAMandatoryCondition() {
        String condition = "必须联网自动核验运动员参赛证，不接受人工替代";
        var first = proposal(rule("blocked","证件联网核验",condition,""));
        var later = proposal(rule("manual","证件联网核验",condition,""));
        var old = compile(condition,first);
        var next = compile(condition,later);
        assertThrows(IllegalArgumentException.class, () -> later.retain(first,old,next));
        var missing = proposal();
        assertThrows(IllegalArgumentException.class, () -> missing.retain(later,next,compile(condition,missing)));
    }
    @Test
    void sameNumericOccurrenceCannotBeReusedAtAnotherScopeButEqualIndependentQuotasCan() {
        String row = LIMIT + "。" + CAP + "。个人竞技每单位最多7位运动员。";
        var count = rule("maxTeamsPerUnit","2",LIMIT,"");
        var team = rule("maxAthletesPerTeam","7",CAP,"每支代表队");
        var reused = new Clause("maxAthletesPerUnitInProject",1,null,"7",CAP + "。",List.of(11),"每支代表队",false,null);
        var distinct = new Clause("maxAthletesPerUnitInProject",1,null,"7","个人竞技每单位最多7位运动员",
                List.of(11),"每单位",false,null);
        var failure = assertThrows(IllegalArgumentException.class, () -> compile(row,proposal(count,team,reused)));
        assertTrue(failure.getMessage().contains("maxAthletesPerTeam") && failure.getMessage().contains("maxAthletesPerUnitInProject"));
        var d = compile(row,proposal(count,team,distinct));
        assertNull(d.incomplete);
        assertEquals(7,d.plan.find(1).perUnit);
        assertEquals(List.of(7),d.plan.delegations);
    }
    @Test
    void aRosterSizeIsCoveredOnceAndDoesNotGrantAnyTeamQuota() {
        String row = "团体品势每组由五位选手组成";
        var data = proposal();
        var team = new AgentProposal.Entry(TaekwondoProjects.TEAM_FORM,5,row,
                data.projects().get(0).groups(),List.of(11));
        var entries = List.of(data.projects().get(0),team);
        var full = new AgentProposal(data.sport(),data.event(),entries,data.outside(),data.rules(),11);
        var draft = compile(row, full);
        assertNull(draft.incomplete);
        var project = draft.plan.find(TaekwondoProjects.TEAM_FORM);
        assertEquals(5,project.members);
        assertNull(project.perUnit);
        assertNull(project.find("A组").maleTeams);
        assertTrue(draft.plan.delegations.isEmpty());
        var wrong = new AgentProposal.Entry(TaekwondoProjects.TEAM_FORM,4,row,team.groups(),team.refs());
        assertThrows(IllegalArgumentException.class, () -> compile(row,new AgentProposal(data.sport(),data.event(),
                List.of(data.projects().get(0),wrong),data.outside(),data.rules(),11)));
        var reused = new Clause("maxAthletesPerUnitInProject",team.code(),null,"5",row,List.of(11),"每组",false,null);
        assertThrows(IllegalArgumentException.class, () -> compile(row,new AgentProposal(data.sport(),data.event(),entries,
                data.outside(),proposal(reused).rules(),11)));
    }
    @Test
    void individualChoiceAlwaysHasABusinessValueOnInputReadbackAndEdits() {
        String text = "选手最多选一个级别";
        var selection = new Clause("itemsPerAthlete",1,null,"单选",text,List.of(11),"",false,null);
        var d = compile(text,proposal(selection));
        assertFalse(d.plan.find(1).multiple);
        assertTrue(json.writeValueAsString(AgentHandbook.plan(d.plan)).contains("\"itemsPerAthlete\":\"单选\""));
        String change = "个人竞技改为可以同时报多个级别";
        var op = new Operation("itemsPerAthlete",1,null,"多选","set",change,false);
        var prepared = new Changes(List.of(op)).prepare(d.plan,change);
        assertEquals("true",prepared.edits().get(0).value());
        assertThrows(IllegalArgumentException.class, () -> AgentField.itemsPerAthlete.operand("true"));
    }

    @Test
    void datePairsMustMatchTheCitedOrderRegardlessOfSeparatorOrTrailingSingleDate() {
        var proposal = json.readValue(INPUT,AgentProposal.class);
        for (String pair : List.of("2013年9月1日  /  2014年8月31日出生","2013-09-01 ~ 2014-08-31",
                "2013年9月1日到2014年8月31日出生","2013.09.01 — 2014.08.31")) {
            var source = List.of(new Block(1,"表",CONTENT.replace("2013年9月1日至2014年8月31日出生",pair)));
            var draft = proposal.compile(source,RegulationLines.forModel(source),TODAY,CAPS,editor);
            assertTrue(draft.questions.isEmpty(),draft.questions.toString());
        }
        for (String pair : List.of("2014年8月31日  /  2013年9月1日出生","2013年9月2日~2014年8月31日",
                "2013年9月1日  /  2014年8月32日出生")) {
            var source = List.of(new Block(1,"表",CONTENT.replace("2013年9月1日至2014年8月31日出生",pair)));
            var draft = proposal.compile(source,RegulationLines.forModel(source),TODAY,CAPS,editor);
            assertFalse(draft.questions.isEmpty(),pair);
        }
    }

    @Test
    void headerCannotClaimADatedDeadlineAndOmitTheSignupPeriod() {
        String missing = INPUT.replace("\"signupStart\":\"2026-12-15\",","").replace("\"signupEnd\":\"2027-01-15\"","\"signupEnd\":\"\"");
        var data = json.readValue(missing,AgentProposal.class);
        var blocks = BuilderAgentTest.SOURCE;
        assertThrows(IllegalArgumentException.class, () -> data.compile(blocks,RegulationLines.forModel(blocks),TODAY,CAPS,editor));
    }
}
