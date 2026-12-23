package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Edit;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import com.example.signupbackend.service.EventUnitParticipationService;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Request;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Status;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Subject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static com.example.signupbackend.builder.BuilderWorkflowTest.*;
import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;

/** Query and append the same athlete to a persisted event, including the already accepted roster in each decision. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
class BuilderAdmissionIntegrationTest extends BuilderDatabaseFixture {
    @Autowired MiniappAiEligibilityBusinessService eligibility;
    @Autowired EventUnitParticipationService participation;

    @Test
    void eligibilityAndAppendsAgreeOnUnitTeamAndProjectRestrictions() {
        var initial = read(FIGHTING + """
                （二）个人品势比赛
                A组：2013年9月1日至2014年8月31日出生，男女分开。
                A组：太极四章
                """);
        var stored = store.insert(user.getId(),"临时报名.pdf",new byte[]{1,2,3,4},initial);
        var edits = List.of(Edit.set("name",initial.plan.name+suffix), Edit.set("unitLimit","5"),
                Edit.set("delegations","3,不限"), Edit.set("maxDelegations","2"),
                Edit.set("requirePreviousFull","true"), new Edit("perDelegation",FORM,null,"2"),
                new Edit("exclusiveGroup",FORM,null,"选报"), new Edit("exclusiveGroup",FIGHT,null,"选报"));
        var prepared = builder.turn(user.getId(),stored.id(),new BuilderDraft.Request(1,"",edits,false),s -> {});
        assertTrue(prepared.check().ready(),prepared.check().toString());
        long id = builder.commit(user,stored.id(),new Confirmation(prepared.revision(),true,true,null),s -> {}).eventId();
        assertEquals("pending",events.findById(id).getAuditStatus());

        new BuilderSignupFixture(jdbc,signups,id) {
            private int accepted;

            long boy() { return athlete("男","2013-09-01"); }
            void tryBoth(long athlete, int code, int team, String reason) {
                entries.clear();
                String item = code == FORM ? "太极四章" : "32kg";
                add(code,"A组",item,team,athlete);
                long groupId = entries.get(0).getContestGroupId();
                var check = new Request(List.of(new Subject(athlete,null,false)),null,groupId,
                        item,"individual","男",null,team);
                var result = eligibility.assess(events.findById(event),actor,check);
                assertEquals(reason == null ? Status.VERIFIED : Status.INELIGIBLE,result.status(),result.reason());
                if (reason == null) {
                    var saved = signups.appendOrCreateFullSignup(request(),actor);
                    assertEquals("pending",saved.getStatus());
                    accepted++;
                } else {
                    assertTrue(result.reason().contains(reason),result.reason());
                    var error = assertThrows(IllegalArgumentException.class,
                            () -> signups.appendOrCreateFullSignup(request(),actor));
                    assertTrue(error.getMessage().contains(reason),error.getMessage());
                }
                assertEquals(accepted,db.queryForObject("""
                        SELECT COUNT(*) FROM signup_detail d JOIN signup s ON d.signup_id=s.id
                        WHERE s.event_id=? AND s.unit_id=?
                        """,Integer.class,event,actor.getUnitId()));
            }
            void exercise() {
                openTestWindow();
                unit();
                participation.confirm(event,actor.getUnitId(),actor);
                long a = boy();
                tryBoth(a,FORM,1,null);
                tryBoth(a,FIGHT,1,"兼报");
                tryBoth(boy(),FIGHT,2,"报满");
                tryBoth(boy(),FORM,1,null);
                tryBoth(boy(),FORM,1,"每支代表队最多可报 2");
                tryBoth(boy(),FIGHT,1,null);
                tryBoth(boy(),FORM,2,null);
                tryBoth(boy(),FIGHT,3,"最多可报 2 支");
                tryBoth(boy(),FORM,2,null);
                tryBoth(boy(),FIGHT,2,"每单位最多可报 5");
                assertEquals(5,accepted);
            }
        }.exercise();
    }
}
