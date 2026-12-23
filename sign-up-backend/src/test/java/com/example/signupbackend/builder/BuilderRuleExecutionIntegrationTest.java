package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.Choice;
import com.example.signupbackend.builder.BuilderDraft.Edit;
import com.example.signupbackend.builder.BuilderDraft.View;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import com.example.signupbackend.entity.EventDelegationRule;
import com.example.signupbackend.service.ContestGroupService;
import com.example.signupbackend.service.EventUnitParticipationService;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Assessment;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Request;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Status;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Subject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;

/** Control for the execution layer only. Inputs are confirmed settings, never a measure of model accuracy. */
@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
class BuilderRuleExecutionIntegrationTest extends BuilderDatabaseFixture {
    @Autowired MiniappAiEligibilityBusinessService eligibility;
    @Autowired EventUnitParticipationService participation;
    @Autowired ContestGroupService groups;

    private static final String FORM_A = "太极四章";
    private static final String FORM_B = "太极六章";
    private static final String FIRST = "2012-01-01";
    private static final String LAST = "2013-12-31";

    private BuilderDraft draft(int code) {
        var d = new BuilderDraft();
        var p = d.plan;
        p.name = "报名限制测试" + suffix;
        p.host = "模拟组委会";
        p.contact = "测试联系人";
        p.location = "测试场馆";
        p.signupStart = "2028-02-01T00:00";
        p.signupEnd = "2028-02-28T18:00";
        p.gameStart = "2028-03-10T00:00";
        p.gameEnd = "2028-03-10T23:59";
        var project = new EventPlan.Project();
        project.code = code;
        project.name = NAMES.get(code);
        if (team(code)) project.members = 3;
        var age = new EventPlan.Group();
        age.name = "甲组";
        age.start = FIRST;
        age.end = LAST;
        if (code == PAIR) age.shared.add(FORM_A);
        else {
            age.male.add(FORM_A);
            age.female.add(FORM_A);
        }
        project.groups.add(age);
        p.projects.add(project);
        return d;
    }

    private View configure(BuilderDraft draft, Edit... edits) throws Exception {
        byte[] file = ProspectiveControlIntegrationTest.file("隔离测试用合成赛事。");
        var saved = store.insert(user.getId(), "模拟规程.docx", file, draft);
        return builder.turn(user.getId(), saved.id(),
                new BuilderDraft.Request(saved.revision(), "", List.of(edits), false), step -> {});
    }

    private long commit(View view) {
        return builder.commit(user, view.id(), new Confirmation(view.revision(), true, true, null), step -> {}).eventId();
    }

    private Roster create(View view) {
        assertTrue(view.check().ready(), view.check().toString());
        long event = commit(view);
        assertEquals(event, builder.load(user.getId(), view.id()).eventId());
        assertEquals("pending", events.findById(event).getAuditStatus());
        assertEquals(view.plan().entryPolicy(), events.findById(event).entryPolicy());
        assertEquals(view.plan().delegations, delegations.findByEventId(event).getRules().stream()
                .map(EventDelegationRule::getMaxAthletes).toList());
        return new Roster(event, view.plan().projects.get(0).code);
    }

    @Test
    void differentMensAndWomensTeamLimitsAreSharedAcrossDelegationsButNotUnits() throws Exception {
        var view = configure(draft(TEAM_FORM), Edit.set("delegations", "不限"),
                new Edit("maleTeams", TEAM_FORM, "甲组", "2"), new Edit("femaleTeams", TEAM_FORM, "甲组", "1"));
        var r = create(view);
        var g = groups.findByEventId(r.event).get(0);
        assertEquals(2, g.getMaxMaleTeamsPerUnit());
        assertEquals(1, g.getMaxFemaleTeamsPerUnit());
        r.register(1, FORM_A, null, r.teamOf("男"));
        var second = r.register(2, FORM_A, null, r.teamOf("男"));
        assertEquals(1, second.quotas().get(0).remaining());
        var full = r.register(2, FORM_A, TEAM_FULL, r.teamOf("男"));
        assertEquals(0, full.quotas().get(0).remaining());
        r.register(2, FORM_A, null, r.teamOf("女"));
        r.register(1, FORM_A, TEAM_FULL, r.teamOf("女"));
        r.anotherUnit();
        r.register(1, FORM_A, null, r.teamOf("女"));
    }

    @Test
    void onlyTheSpecifiedSexHasATeamLimit() throws Exception {
        var r = create(configure(draft(TEAM_FORM), new Edit("maleTeams", TEAM_FORM, "甲组", "1")));
        assertNull(groups.findByEventId(r.event).get(0).getMaxFemaleTeamsPerUnit());
        r.register(1, FORM_A, null, r.teamOf("男"));
        r.register(1, FORM_A, TEAM_FULL, r.teamOf("男"));
        r.register(1, FORM_A, null, r.teamOf("女"));
        assertTrue(r.register(1, FORM_A, null, r.teamOf("女")).quotas().isEmpty());
    }

    @Test
    void playingTwiceDoesNotFillADelegationAndAnUnlimitedFinalTeamStillSharesTheUnitCap() throws Exception {
        var d = draft(FORM);
        var g = d.plan.find(FORM).find("甲组");
        g.male.add(FORM_B);
        g.female.add(FORM_B);
        var r = create(configure(d, Edit.set("delegations", "2,不限"), Edit.set("maxDelegations", "2"),
                Edit.set("requirePreviousFull", "true"), Edit.set("unitLimit", "4"),
                new Edit("multiple", FORM, null, "true")));
        long first = r.boy(FIRST), second = r.boy(LAST), third = r.boy(FIRST), fourth = r.boy(LAST);
        r.register(1, FORM_A, null, first);
        r.register(1, FORM_B, null, first);
        r.register(2, FORM_A, new Rejection("报满", "报满"), third);
        r.register(1, FORM_A, null, second);
        r.register(1, FORM_A, new Rejection("名额不足", "最多可报2名"), third);
        r.register(2, FORM_B, new Rejection("其他队", "不能同时属于"), second);
        r.register(2, FORM_A, null, third);
        r.register(3, FORM_A, new Rejection("最多可报 2 支", "最多可报 2 支"), fourth);
        r.register(2, FORM_A, null, fourth);
        r.register(2, FORM_A, new Rejection("每单位最多可报 4", "每单位最多可报 4"), r.boy(FIRST));
    }

    @Test
    void advisoryTeamCountDoesNotBecomeAHardLimit() throws Exception {
        var d = draft(FORM);
        d.manual.add("通常每单位派三队，另有批准的可加派。");
        var r = create(configure(d, Edit.set("delegations", "2")));
        assertNull(events.findById(r.event).getMaxDelegations());
        for (int no = 1; no <= 4; no++) r.register(no, FORM_A, null, r.boy(FIRST));
        r.register(4, FORM_A, null, r.boy(LAST));
        r.register(4, FORM_A, new Rejection("名额不足", "最多可报2名"), r.boy(FIRST));
    }

    private BuilderDraft promotion(int code) {
        var d = draft(code);
        d.ask("younger:" + code, "低龄选手上调条件", new Choice("anchor", "至少一人适龄"), new Choice("strict", "全部适龄"));
        return d;
    }

    @ParameterizedTest
    @ValueSource(ints = {PAIR, TEAM_FORM})
    void promotionNeedsAnEligibleMemberAndDoesNotAllowOlderMembers(int code) throws Exception {
        var r = create(configure(promotion(code), Edit.answer("younger:" + code, "anchor")));
        assertEquals("allow_younger_with_anchor", contests.findByEventId(r.event).get(0).getAgePolicy());
        r.register(1, FORM_A, new Rejection("至少需要", "至少需要"), r.members("2014-01-01", "2015-01-01"));
        r.register(1, FORM_A, new Rejection("不能下调", "不能下调"), r.members("2011-12-31", LAST));
        r.register(1, FORM_A, null, r.members(FIRST, LAST));
        // This policy alone has no distance or headcount limit for younger athletes.
        r.register(1, FORM_A, null, r.members(LAST, "2018-01-01"));
    }

    @Test
    void strictAgeRequiresEveryMemberToLieWithinTheInclusiveRange() throws Exception {
        var r = create(configure(promotion(PAIR), Edit.answer("younger:" + PAIR, "strict")));
        assertEquals("strict", contests.findByEventId(r.event).get(0).getAgePolicy());
        r.register(1, FORM_A, new Rejection("年龄不符合", "年龄不符合"), r.members(LAST, "2014-01-01"));
        r.register(1, FORM_A, null, r.members(FIRST, LAST));
    }

    @Test
    void anchorAloneCannotSatisfyAnExplicitAdjacentOnlyRequirement() throws Exception {
        String unsupported = "仅能上调到相邻年龄组";
        var view = configure(promotion(PAIR), Edit.answer("younger:" + PAIR, "anchor"),
                new Edit("automation", null, unsupported, "required"));
        assertTrue(view.check().unmetAutomation().contains(unsupported));
        var error = assertThrows(IllegalArgumentException.class, () -> commit(view));
        assertTrue(error.getMessage().contains("未解决"), error.getMessage());
        assertNull(builder.load(user.getId(), view.id()).eventId());
    }

    private record Rejection(String query, String submission) {}
    private static final Rejection TEAM_FULL = new Rejection("团体名额已满", "每单位最多可报");

    private class Roster extends BuilderSignupFixture {
        final int code;

        Roster(long id, int code) {
            super(jdbc, signups, id);
            this.code = code;
            openTestWindow();
            anotherUnit();
        }

        void anotherUnit() {
            unit();
            participation.confirm(event, actor.getUnitId(), actor);
        }

        long boy(String date) { return athlete("男", date); }

        Long[] teamOf(String gender) {
            return new Long[]{athlete(gender, FIRST), athlete(gender, LAST), athlete(gender, FIRST)};
        }

        Long[] members(String a, String b) {
            return code == PAIR ? new Long[]{boy(a), athlete("女", b)} : new Long[]{boy(a), boy(b), boy(b)};
        }

        Assessment register(int team, String level, Rejection failure, Long... ids) {
            entries.clear();
            add(code, "甲组", level, team, ids);
            var members = Arrays.stream(ids).map(id -> new Subject(id, null, false)).toList();
            var query = new Request(members, null, entries.get(0).getContestGroupId(), level, type(code), null, null, team);
            var before = snapshot();
            var result = eligibility.assess(events.findById(event), actor, query);
            assertEquals(before, snapshot(), "资格查询改变了报名");
            if (failure == null) {
                assertEquals(Status.VERIFIED, result.status(), result.reason());
                var saved = signups.appendOrCreateFullSignup(request(), actor);
                assertEquals("pending", saved.getStatus());
                var after = snapshot();
                assertEquals(before.details().size() + 1, after.details().size());
                assertTrue(after.details().containsAll(before.details()), "追加报名覆盖了先前明细");
            } else {
                assertEquals(Status.INELIGIBLE, result.status(), result.reason());
                assertTrue(result.reason().contains(failure.query()), result.reason());
                var error = assertThrows(IllegalArgumentException.class, () -> signups.appendOrCreateFullSignup(request(), actor));
                assertTrue(error.getMessage().contains(failure.submission()), error.getMessage());
                assertEquals(before, snapshot(), "拒绝后残留了报名、选手组合、名额或单位归属");
            }
            return result;
        }

        private record Snapshot(List<Map<String,Object>> signups, List<Map<String,Object>> details,
                                List<Map<String,Object>> participants, List<Map<String,Object>> members,
                                List<Map<String,Object>> claims) {}

        // Compare identities and values as well as counts. A failed append must leave prior entries intact.
        private Snapshot snapshot() {
            return new Snapshot(
                    db.queryForList("SELECT id,unit_id,status,revision FROM signup WHERE event_id=? ORDER BY id", event),
                    db.queryForList("""
                            SELECT d.id,d.signup_id,d.athlete_id,d.participant_id,d.contest_group_id,d.item,d.signup_type
                            FROM signup_detail d JOIN signup s ON s.id=d.signup_id WHERE s.event_id=? ORDER BY d.id
                            """, event),
                    db.queryForList("""
                            SELECT id,signup_id,unit_id,delegation_no,participant_type,participant_number,roster_key
                            FROM signup_participant WHERE event_id=? ORDER BY id
                            """, event),
                    db.queryForList("""
                            SELECT m.id,m.participant_id,m.athlete_id,m.member_order
                            FROM signup_participant_member m JOIN signup_participant p ON p.id=m.participant_id
                            WHERE p.event_id=? ORDER BY m.id
                            """, event),
                    db.queryForList("SELECT id,identity_key,unit_id FROM event_athlete_unit_claim WHERE event_id=? ORDER BY id", event));
        }
    }
}
