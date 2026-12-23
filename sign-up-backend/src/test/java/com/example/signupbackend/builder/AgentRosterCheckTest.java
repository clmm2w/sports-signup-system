package com.example.signupbackend.builder;

import com.example.signupbackend.builder.AgentRosterCheck.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class AgentRosterCheckTest {
    private EventPlan plan() {
        var p = new EventPlan();
        p.maxDelegations = 3;
        p.unitLimit = 10;
        p.delegations = List.of(4,4,3);
        p.requirePreviousFull = true;
        return p;
    }

    private Row row(int no, int n) {
        return new Row(no,n,"第" + no + "队" + n + "人");
    }

    private String check(Row... teams) {
        String message = String.join("及",Arrays.stream(teams).map(Row::quote).toList());
        return new AgentRosterCheck(-1,List.of(teams),null).compare(plan(),message);
    }

    @Test
    void sumsDistinctCountsAndUsesActualPerTeamCapsAndPreviousFullPolicy() {
        assertTrue(check(row(1,4),row(2,4),row(3,2)).contains("未超出"));
        var over = check(row(1,4),row(2,4),row(3,3));
        assertTrue(over.contains("4 + 4 + 3 = 11") && over.contains("超出 1 人"));
        assertTrue(check(row(1,3),row(2,2)).contains("报满"));
        assertTrue(check(row(1,5)).contains("超过本队"));
        assertTrue(check(row(1,4),row(2,4),row(3,4)).contains("超过本队 3 人"));
    }

    @Test
    void uniformCountsAndSpecificProjectsAreCheckedAtTheRequestedScopeOnly() {
        var p = plan();
        var item = new EventPlan.Project();
        item.name = "个人品势";
        item.code = TaekwondoProjects.FORM;
        item.perUnit = 5;
        p.projects.add(item);
        var next = new EventPlan.Project();
        next.name = "击破";
        next.code = TaekwondoProjects.BREAK;
        next.perDelegation = 3;
        p.projects.add(next);
        String text = "这里有两支代表队，个人品势每队三人，击破每队三人，这两项怎样？";
        var forms = new Uniform(2,"两支代表队",3,"个人品势每队三人");
        var team = new Uniform(2,"两支代表队",3,"击破每队三人");
        assertTrue(new AgentRosterCheck(item.code,null,forms).compare(p,text).contains("超出 1 人"));
        assertTrue(new AgentRosterCheck(next.code,null,team).compare(p,text).contains("未超出"));
        assertThrows(IllegalArgumentException.class, () -> new AgentRosterCheck(next.code,null,forms).compare(p,text));
        assertEquals(List.of(4,4,3),p.delegations);
        assertEquals(5,item.perUnit);
    }

    @Test
    void doesNotBorrowTheTeamNumberOrAcceptAComputedTotalAsEvidence() {
        String source = "一队有六名选手，二队有四名选手";
        var a = new Row(1,6,"一队有六名选手");
        var b = new Row(2,4,"二队有四名选手");
        for (var proposal : List.of(new AgentRosterCheck(-1,List.of(a,a),null),
                new AgentRosterCheck(-1,List.of(b),null),
                new AgentRosterCheck(-1,List.of(new Row(1,10,source)),null),
                new AgentRosterCheck(-1,List.of(new Row(1,1,a.quote())),null),
                new AgentRosterCheck(-1,List.of(new Row(2,6,a.quote())),null),
                new AgentRosterCheck(-1,null,new Uniform(2,b.quote(),10,source)),
                new AgentRosterCheck(-1,List.of(row(1,5)),null)))
            assertThrows(IllegalArgumentException.class, () -> proposal.compare(plan(),source));
    }
}
