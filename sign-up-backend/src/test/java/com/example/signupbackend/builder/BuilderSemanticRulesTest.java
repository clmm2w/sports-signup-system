package com.example.signupbackend.builder;

import com.example.signupbackend.builder.RegulationProposal.Conditions;
import com.example.signupbackend.builder.RegulationProposal.LimitFact;
import com.example.signupbackend.service.AiSensitiveDataService;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.KimiAiClient;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static com.example.signupbackend.builder.TaekwondoProjects.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Contract tests for compiling structured claims. They do not test language-model accuracy. */
class BuilderSemanticRulesTest {
    private final ObjectMapper json = new ObjectMapper();

    private List<RegulationLines.Line> lines(String... rows) {
        var lines = new ArrayList<RegulationLines.Line>();
        for (String row : rows) lines.add(new RegulationLines.Line("第 " + (lines.size()+1) + " 页",row,row));
        return lines;
    }

    private BuilderDraft compile(String rules, String... rows) {
        return compileWithIndex("{}",rules,rows);
    }

    private BuilderDraft compileWithIndex(String index, String rules, String... rows) {
        var draft = new BuilderDraft();
        for (int code : List.of(TEAM,PAIR,FIGHT,FORM)) {
            var project = new EventPlan.Project();
            project.code = code;
            project.name = NAMES.get(code);
            var group = new EventPlan.Group();
            group.name = "甲组";
            group.male.add("男子");
            group.female.add("女子");
            project.groups.add(group);
            draft.plan.projects.add(project);
        }
        var proposal = json.readValue(index,RegulationProposal.class);
        var header = proposal.event() != null ? proposal.event() : json.readValue("{}",RegulationProposal.Header.class);
        var first = new RegulationProposal("taekwondo",header,List.of(),List.of(),List.of(),proposal.staff(),
                List.of(),proposal.limitRefs(),proposal.limitFacts(),proposal.executionFacts());
        var conditions = json.readValue(rules,Conditions.class);
        new ProposalRules(draft,new RegulationEvidence(lines(rows))).apply(conditions,first);
        return draft;
    }

    private void explicitDecisionRequired(BuilderDraft draft) {
        assertTrue(draft.questions.stream().anyMatch(q -> q.id().startsWith("exception:")
                && q.choices().stream().map(BuilderDraft.Choice::key).toList().equals(List.of("manual","required"))),
                () -> draft.questions.toString());
        assertTrue(draft.questions.stream().noneMatch(q -> q.choices().stream().anyMatch(c -> c.key().equals("reviewed"))));
    }

    @Test
    void theTwoSexesCanHaveDifferentLimitsAndNeitherOverwritesTheOther() {
        var d = compile("""
            {"teamQuotas":[
                {"code":9,"groups":["甲组"],"quote":"男子可报两队","n":2,"gender":"男","force":"硬性","refs":[1]},
                {"code":9,"groups":["甲组"],"quote":"女子一队","n":1,"gender":"女","force":"硬性","refs":[1]}]}
            ""","团体竞技甲组，男子可报两队，女子一队。");
        var group = d.plan.find(TEAM).find("甲组");
        assertEquals(2,group.maleTeams);
        assertEquals(1,group.femaleTeams);
        assertTrue(d.questions.isEmpty());
    }

    @Test
    void neitherAnAggregateNorAnAdvisoryTeamLimitMayBecomeTwoHardCaps() {
        for (var gender : List.of("男女合计","男女各","未说明")) {
            String force = gender.equals("男女各") ? "原则" : "硬性";
            var d = compile("""
                    {"teamQuotas":[{"code":9,"groups":[],"quote":"两队","n":2,"gender":"%s","force":"%s","refs":[1]}]}
                    """.formatted(gender,force),"本组" + gender + "两队");
            var group = d.plan.find(TEAM).find("甲组");
            assertNull(group.maleTeams);
            assertNull(group.femaleTeams);
            explicitDecisionRequired(d);
        }
    }

    @Test
    void aContradictoryLimitInvalidatesOnlyTheAffectedSex() {
        var d = compile("""
                {"teamQuotas":[
                   {"code":9,"groups":[],"quote":"男女各一队","n":1,"gender":"男女各","force":"硬性","refs":[1]},
                   {"code":9,"groups":[],"quote":"女子限二队","n":2,"gender":"女","force":"硬性","refs":[2]}]}
                ""","男女各一队","女子限二队");
        var group = d.plan.find(TEAM).find("甲组");
        assertEquals(1,group.maleTeams);
        assertNull(group.femaleTeams);
        explicitDecisionRequired(d);
    }

    @Test
    void advisoryDelegationCountDoesNotPreventApplyingAnIndependentPerTeamCap() {
        String rules = """
                {"delegations":[
                  {"quote":"原则上不多于三支队伍","maxTeams":3,"refs":[1],"force":"原则"},
                  {"quote":"每队限十人","multiTeamText":"可分多队","perTeam":10,"refs":[2,3],"force":"硬性"}]}
                """;
        var d = compile(rules,"原则上不多于三支队伍","同校可分多队","每队限十人");
        assertNull(d.plan.maxDelegations);
        assertEquals(List.of(10),d.plan.delegations);
        explicitDecisionRequired(d);
        assertTrue(d.manual.contains("原则上不多于三支队伍"));
    }

    @Test
    void compatibleClausesFromSeparateSectionsJoinButDifferentNumbersNeverUseTheFirstCap() {
        String compatible = """
                {"delegations":[
                  {"quote":"同校限三支队","maxTeams":3,"refs":[1],"force":"硬性"},
                  {"quote":"每队限十人","perTeam":10,"refs":[2],"force":"硬性"}]}
                """;
        var draft = compile(compatible,"同校限三支队","每队限十人");
        assertEquals(3,draft.plan.maxDelegations);
        assertEquals(List.of(10),draft.plan.delegations);
        assertTrue(draft.questions.isEmpty());
        var conflicting = compile(compatible.replace("每队限十人","同校限两队")
                .replace("\"perTeam\":10","\"maxTeams\":2"),"同校限三支队","同校限两队");
        assertNull(conflicting.plan.maxDelegations);
        assertTrue(conflicting.plan.delegations.isEmpty());
        explicitDecisionRequired(conflicting);
    }

    @Test
    void onlyTheExactAnchorPolicyOffersTheExecutableAgeChoice() {
        String rule = """
                {"younger":[{"quote":"允许上调，须一人适龄","refs":[1],"codes":[10],"force":"硬性",
                "scope":"全项目","direction":"低龄上调","minInGroup":1,"maxSteps":null,"maxYounger":null}]}
                """;
        String text = "允许上调，须一人适龄";
        var draft = compile(rule,text);
        assertTrue(draft.questions.stream().anyMatch(q -> q.id().equals("younger:10")));
        for (String unsupported : List.of(rule.replace("低龄上调","双向"),rule.replace("全项目","限定组别"),
                rule.replace("硬性","例外"),rule.replace("minInGroup\":1","minInGroup\":null"),
                rule.replace("maxSteps\":null","maxSteps\":1"),rule.replace("maxYounger\":null","maxYounger\":1"))) {
            var d = compile(unsupported,text);
            assertFalse(d.questions.stream().anyMatch(q -> q.id().startsWith("younger:")));
            var review = d.questions.stream().filter(q -> q.id().startsWith("promotionReview:10:"))
                    .findFirst().orElseThrow();
            assertEquals(Set.of("strict","wait"),new HashSet<>(review.choices().stream().map(BuilderDraft.Choice::key).toList()));
            assertTrue(d.questions.stream().flatMap(q -> q.choices().stream())
                    .noneMatch(c -> "manual".equals(c.key()) || "reviewed".equals(c.key())));
        }
    }

    @Test
    void missingOneOfTwoFactsOnTheSameRowRequiresASeparateDecision() {
        String index = """
                {"limitRefs":[1],"limitFacts":[
                    {"quote":"每校限十二人","refs":[1]},{"quote":"个人竞技每校限五人","refs":[1]}]}
                """;
        String text = "每校限十二人，个人竞技每校限五人";
        String rules = """
                {"quotas":[{"quote":"每校限十二人","refs":[1],"measure":"运动员名额",
                    "code":-1,"n":12,"ownerText":"每校","owner":"单位","partition":"合计","force":"硬性"}]}
                """;
        var d = compileWithIndex(index,rules,text);
        assertEquals(12,d.plan.unitLimit);
        assertNull(d.plan.find(FIGHT).perUnit);
        explicitDecisionRequired(d);
        assertEquals(1,d.questions.size());
        assertTrue(d.questions.get(0).title().contains("个人竞技每校限五人"));
        String both = rules.strip().replace("}]}","},"
                + """
                {"quote":"个人竞技每校限五人","refs":[1],"measure":"运动员名额","subject":"个人竞技",
                    "code":1,"n":5,"ownerText":"每校","owner":"单位","partition":"合计","force":"硬性"}]}
                """);
        var complete = compileWithIndex(index,both,text);
        assertEquals(5,complete.plan.find(FIGHT).perUnit);
        assertTrue(complete.questions.isEmpty());
    }

    @Test
    void theSameNumberInTwoClausesHasTwoIndependentQuestionIdentities() {
        var d = compile("""
                {"quotas":[
                  {"quote":"个人竞技限报三人","refs":[1],"measure":"运动员名额","code":1,"n":3,"subject":"个人竞技",
                    "owner":"未说明","partition":"未说明","force":"硬性"},
                  {"quote":"个人竞技最多三名","refs":[2],"measure":"运动员名额","code":1,"n":3,"subject":"个人竞技",
                    "owner":"未说明","partition":"未说明","force":"硬性"}]}
                ""","个人竞技限报三人","个人竞技最多三名");
        var ids = d.activeQuestions().stream().map(BuilderDraft.Question::id).distinct().toList();
        assertEquals(2,ids.size());
        assertTrue(ids.stream().allMatch(id -> id.startsWith("quota:1:") && id.endsWith(":3")));
        assertTrue(d.questions.get(0).title().contains("三人"));
        assertTrue(d.questions.get(1).title().contains("三名"));
    }

    @Test
    void supportingHeaderAndSelectedOccurrenceAreBoundToTheClaim() {
        String rules = """
                {"quotas":[{"quote":"最多五人","refs":[1,3],"measure":"运动员名额","code":1,"n":5,
                 "subject":"个人竞技","ownerText":"各校","owner":"单位","partition":"合计","force":"硬性"}]}
                """;
        String[] rows = {"各校个人竞技名额","最多五人","最多五人"};
        var d = compile(rules,rows);
        assertEquals(5,d.plan.find(FIGHT).perUnit);
        assertTrue(d.sources.stream().anyMatch(s -> s.location().equals("第 3 页") && s.quote().equals("最多五人")));
        assertTrue(d.sources.stream().anyMatch(s -> s.location().equals("第 1 页") && s.quote().contains("各校")));
        for (String missing : List.of("[1]","[3]","[1,2,3]","[1,99]","[]")) {
            var bad = compile(rules.replace("[1,3]",missing),rows);
            assertNull(bad.plan.find(FIGHT).perUnit);
            explicitDecisionRequired(bad);
        }
    }

    @Test
    void pagesMustBeExplicitlyCitedAndCannotBorrowAReferenceFromAnotherWindow() {
        var evidence = new RegulationEvidence(lines("每单位最多","六名运动员"));
        assertNotNull(evidence.locate(new LimitFact("每单位最多六名运动员",List.of(1,2))));
        assertNull(evidence.locate(new LimitFact("每单位最多六名运动员",List.of(2))));
        assertNull(evidence.locate(new LimitFact("每单位最多六名运动员",null)));
        var source = new RegulationSections(lines("甲","乙","丙"));
        var part = new RegulationSections.Section(1,2,List.of(0),"第 2 页");
        var rules = json.readValue("""
                {"policies":[{"quote":"丙","refs":[3],"kind":"例外"}]}
                """,Conditions.class);
        assertThrows(IllegalArgumentException.class,() -> source.checkReferences(part,rules));
    }

    @Test
    void multipleLaterMentionsCannotResolveAConflictByOrder() {
        var a = json.readValue("""
                {"sport":"taekwondo","event":{"host":"总会","multiTeamText":"可分两队"},"projects":[]}
                """,RegulationProposal.class);
        var b = json.readValue("""
                {"sport":"taekwondo","event":{"host":"分会","multiTeamText":"可分三队"},"projects":[]}
                """,RegulationProposal.class);
        var notes = new ArrayList<String>();
        var merged = new ProposalJoin(notes).projects(List.of(a,b,a));
        assertNull(merged.event().host());
        assertNull(merged.event().multiTeamText());
        assertEquals(2,notes.size());
    }

    @Test
    void missingTheIndependentFactIndexDoesNotCountAsACompleteReading() {
        var client = mock(KimiAiClient.class);
        when(client.isConfigured()).thenReturn(true);
        var model = new BuilderModel(client,new AiSensitiveDataService(),json,
                new MockEnvironment().withProperty("app.ai.builder-model-enabled","true"),new RequestRateLimiter());
        var source = model.document(List.of(new Block(1,"第 1 页","每校八人")));
        when(client.builderPlanJson(anyString(),anyString(),anyLong(),any()))
                .thenReturn("{\"sport\":\"taekwondo\",\"limitRefs\":[],\"projects\":[]}");
        assertThrows(IllegalArgumentException.class,() -> model.generate(1,source,BuilderWorkflowTest.CAPS,s -> {}));
        assertFalse(source.coverage().get(0).projects());
    }

    @Test
    void exceptionsOnOneScopeDoNotSuppressAnIndependentHardCapOnAnother() {
        var d = compile("""
                {"quotas":[
                  {"quote":"各单位共限十人","refs":[1],"measure":"运动员名额","code":-1,"n":10,"ownerText":"各单位",
                   "owner":"单位","partition":"合计","force":"硬性"},
                  {"quote":"原则上每队六人","refs":[2],"measure":"运动员名额","code":-1,"n":6,"ownerText":"每队",
                   "owner":"代表队","partition":"合计","force":"原则"}]}
                ""","各单位共限十人","原则上每队六人");
        assertEquals(10,d.plan.unitLimit);
        assertTrue(d.plan.delegations.isEmpty());
        explicitDecisionRequired(d);
    }

    @Test
    void anExceptionCanNarrowAnEarlierPermissionOrMemberRestrictionWithoutOverridingByOrder() {
        var d = compile("""
                {"within":[
                    {"quote":"两项均可报名","refs":[1],"codes":[1],"allow":true,"force":"硬性"},
                    {"quote":"替补只能参加一项","refs":[2],"codes":[1],"allow":false,"force":"例外"}],
                 "memberOnce":[
                    {"quote":"获准后可换搭档","refs":[3],"codes":[10],"force":"例外"},
                    {"quote":"混双限一组","refs":[4],"codes":[10],"force":"硬性"}]}
                ""","两项均可报名","替补只能参加一项","获准后可换搭档","混双限一组");
        assertFalse(d.plan.find(FIGHT).multiple);
        assertFalse(d.plan.find(PAIR).byMember);
        explicitDecisionRequired(d);
    }

    @Test
    void noTeamScopeOrNoProjectEvidenceCannotBecomeAHardLimit() {
        var d = compile("""
                {"teamQuotas":[{"quote":"男女各二队","refs":[1],"code":9,"gender":"男女各","n":2,"force":"硬性"}],
                 "quotas":[{"quote":"各校共限七人","refs":[2],"measure":"运动员名额","code":1,"n":7,"ownerText":"各校",
                   "owner":"单位","partition":"合计","force":"硬性"}]}
                ""","男女各二队","各校共限七人");
        assertNull(d.plan.find(TEAM).find("甲组").maleTeams);
        assertNull(d.plan.find(FIGHT).perUnit);
        explicitDecisionRequired(d);
    }

    @Test
    void ageConflictCannotBeConvertedIntoAnOpenEndedRange() {
        String raw = """
                {"sport":"taekwondo","event":{},"projects":[{"code":1,
                  "groups":[{"name":"甲组","start":"2013-01-01","end":"2014-12-31"}]}]}
                """;
        var a = json.readValue(raw,RegulationProposal.class);
        var b = json.readValue(raw.replace("2013","2012"),RegulationProposal.class);
        var notes = new ArrayList<String>();
        var merged = new ProposalJoin(notes).projects(List.of(a,b));
        var group = merged.projects().get(0).groups().get(0);
        assertNull(group.start());
        assertNull(group.end());
        assertTrue(notes.stream().anyMatch(t -> t.contains("2013") && t.contains("2012")));
    }

    @Test
    void anIndexOfRowNumbersAloneDoesNotProveAllFactsAreAccountedFor() {
        var d = compileWithIndex("""
                {"limitRefs":[1],"limitFacts":[]}
                ""","""
                {"quotas":[{"quote":"各校限八人","refs":[1],"measure":"运动员名额","code":-1,"n":8,
                 "ownerText":"各校","owner":"单位","partition":"合计","force":"硬性"}]}
                ""","各校限八人，团体竞技每校限四人");
        explicitDecisionRequired(d);
        assertTrue(d.questions.get(0).title().contains("团体竞技每校限四人"));
    }

    @Test
    void aMistakenUnlimitedClassificationCannotResolveANumericCap() {
        var d = compileWithIndex("""
                {"limitRefs":[1],"limitFacts":[{"quote":"每校限报十人","refs":[1]}]}
                ""","""
                {"quotas":[{"quote":"每校限报十人，兼项按一人统计","refs":[1],"measure":"人数不限","code":-1}]}
                ""","每校限报十人，兼项按一人统计");
        explicitDecisionRequired(d);
        assertTrue(d.sources.stream().anyMatch(s -> s.label().equals("待核对的名额条款")));
    }

    @Test
    void aWholeParagraphCannotProveTheAllocationOfTwoAthleteLimits() {
        String index = """
                {"limitRefs":[1],"limitFacts":[
                   {"quote":"每校全场限12人","refs":[1],"scope":"单位","code":-1,"n":12},
                   {"quote":"个人竞技各校合计限5人","refs":[1],"scope":"单位","code":1,"n":5}]}
                """;
        String rules = """
                {"quotas":[
                 {"quote":"每校全场限12人，个人竞技各校合计限5人","measure":"运动员名额","code":-1,"n":5,
                  "ownerText":"每校","owner":"单位","partition":"合计","refs":[1],"force":"硬性"},
                 {"quote":"每校全场限12人，个人竞技各校合计限5人","measure":"运动员名额","subject":"个人竞技","code":1,"n":12,
                  "ownerText":"各校","owner":"单位","partition":"合计","refs":[1],"force":"硬性"}]}
                """;
        var d = compileWithIndex(index,rules,"每校全场限12人，个人竞技各校合计限5人");
        assertNull(d.plan.unitLimit);
        assertNull(d.plan.find(FIGHT).perUnit);
        explicitDecisionRequired(d);
    }

    @Test
    void equalNumbersDoNotMakeAnEventAndAProjectTheSameScope() {
        String index = """
                {"limitRefs":[1],"limitFacts":[{"quote":"每校限十人","scope":"单位","code":1,"n":10,"refs":[1]}]}
                """;
        var d = compileWithIndex(index,"""
                {"quotas":[{"quote":"每校限十人","measure":"运动员名额","code":-1,"n":10,"ownerText":"每校",
                 "owner":"单位","partition":"合计","refs":[1],"force":"硬性"}]}
                ""","个人竞技每校限十人");
        assertNull(d.plan.unitLimit);
        explicitDecisionRequired(d);
    }

    @Test
    void numberedTeamCapsFollowTheirEvidenceAndNeverTheOrderOfAnArray() {
        String text = "每校可派多队，最多两队，一队限20人，二队限10人";
        String index = """
                {"limitRefs":[1],"limitFacts":[
                 {"quote":"一队限20人","refs":[1],"scope":"代表队","code":-1,"no":1,"n":20},
                 {"quote":"二队限10人","refs":[1],"scope":"代表队","code":-1,"no":2,"n":10}]}
                """;
        String claims = """
                [{"no":2,"n":10,"quote":"二队限10人","refs":[1]},
                 {"no":1,"n":20,"quote":"一队限20人","refs":[1]}]
                """;
        String template = """
                {"delegations":[{"quote":"最多两队","maxTeams":2,"multiTeamText":"每校可派多队","refs":[1],
                  "force":"硬性","teamCaps":%s}]}
                """;
        var d = compileWithIndex(index,template.formatted(claims),text);
        assertEquals(List.of(20,10),d.plan.delegations);
        assertEquals(2,d.plan.maxDelegations);
        assertTrue(d.questions.isEmpty(),d.questions::toString);
        var noMaximum = compileWithIndex(index,template.formatted(claims)
                .replace("\"最多两队\",\"maxTeams\":2","\"每校可派多队\""),text.replace("最多两队，",""));
        assertNull(noMaximum.plan.maxDelegations);
        assertFalse(noMaximum.plan.delegations.contains(10));
        explicitDecisionRequired(noMaximum);
        for (String wrong : List.of(
                template.formatted(claims.replace("\"n\":10","\"n\":20")),
                template.formatted(claims.replace("\"no\":2","\"no\":1")),
                template.formatted(claims.replace("\"二队限10人\"","\"一队限20人，二队限10人\"")),
                template.replace("teamCaps","caps").formatted("[10,20]"))) {
            var invalid = compileWithIndex(index,wrong,text);
            assertTrue(invalid.plan.delegations.isEmpty());
            explicitDecisionRequired(invalid);
        }
    }

    @Test
    void unrelatedDatesAndTeamCountsDoNotInvalidateAnUnambiguousPerTeamHeadcount() {
        var d = compileWithIndex("""
                {"limitFacts":[{"quote":"2027年每校最多三队，每队20人","refs":[1],"scope":"代表队数","n":3}]}
                ""","""
                {"delegations":[{"quote":"2027年每校最多三队，每队20人","maxTeams":3,"perTeam":20,
                  "force":"硬性","refs":[1]}]}
                ""","2027年每校最多三队，每队20人");
        assertEquals(3,d.plan.maxDelegations);
        assertEquals(List.of(20),d.plan.delegations);
        assertTrue(d.questions.isEmpty());
    }

    @Test
    void distinctPerTeamExcerptSupportsIndependentLocationsButNotAFalseIndex() {
        String template = """
                {"delegations":[{"quote":"每校最多二队","refs":[1],"maxTeams":2,"perTeam":15,
                  "perTeamQuote":"每队最多15名运动员","force":"硬性"%s}]}
                """;
        for (String suffix : List.of(",\"perTeamRefs\":[2]",",\"perTeamRefs\":[]","")) {
            var d = compile(template.formatted(suffix),"每校最多二队","每队最多15名运动员");
            assertEquals(List.of(15),d.plan.delegations);
            assertTrue(d.sources.stream().anyMatch(s -> s.location().equals("第 2 页")));
            assertTrue(d.questions.isEmpty());
        }
        var wrong = compile(template.formatted(",\"perTeamRefs\":[1]"),"每校最多二队","每队最多15名运动员");
        assertTrue(wrong.plan.delegations.isEmpty());
        explicitDecisionRequired(wrong);
        var ambiguous = compile(template.formatted(""),"每校最多二队","每队最多15名运动员","每队最多15名运动员");
        explicitDecisionRequired(ambiguous);
    }

    @Test
    void anEmptySecondPassRecordCannotEraseAnEarlierMultiTeamClause() {
        var d = compileWithIndex("""
                {"event":{"multiTeamText":"同校可以派多队"}}
                ""","""
                {"delegations":[{"quote":"同校可以派多队","refs":[1],"multiTeamText":"","force":"硬性"}]}
                ""","同校可以派多队");
        explicitDecisionRequired(d);
    }

    @Test
    void aStaffClauseCanBeAccountedForButNotAnAthleteLimitOnTheSameLine() {
        String text = "各校可报领队一名，参赛选手限十名";
        String index = """
                {"staff":["各校可报领队一名"],"limitRefs":[1],"limitFacts":[
                  {"quote":"各校可报领队一名","refs":[1]}%s]}
                """;
        String rules = """
                {"quotas":[{"quote":"各校可报领队一名","measure":"工作人员","refs":[1]}]}
                """;
        var staff = compileWithIndex(index.formatted(""),rules,"各校可报领队一名");
        assertTrue(staff.questions.isEmpty());
        assertTrue(staff.manual.contains("各校可报领队一名"));
        var mixed = compileWithIndex(index.formatted(",{\"quote\":\"参赛选手限十名\",\"refs\":[1]}"),rules,text);
        assertEquals(1,mixed.questions.size());
        assertTrue(mixed.questions.get(0).title().contains("参赛选手限十名"));
        explicitDecisionRequired(mixed);
    }

    @Test
    void aSourceMandateStaysBoundToTheExactSettingAfterEdits() {
        String rules = """
                {"quotas":[{"quote":"个人竞技每校限四人","measure":"运动员名额","subject":"个人竞技","code":1,
                  "n":4,"ownerText":"每校","owner":"单位","partition":"合计","refs":[1],"force":"硬性"}],
                 "automatic":[{"quote":"须由报名平台核验，禁止人工放行","refs":[2],
                   "ruleQuote":"个人竞技每校限四人","ruleRefs":[1],"forbidManual":true}]}
                """;
        var d = compile(rules,"个人竞技每校限四人","须由报名平台核验，禁止人工放行");
        assertEquals(List.of(new AdmissionRequirement("perUnit",1,null,"4")),d.mandatorySettings);
        assertTrue(d.plan.requiredSettings.isEmpty());
        assertTrue(d.mandatoryAutomation.isEmpty());
        assertTrue(d.mandatorySettings.get(0).satisfiedBy(d.plan));
        d.plan.find(FIGHT).perUnit = 5;
        assertFalse(d.mandatorySettings.get(0).satisfiedBy(d.plan));
        var ordinary = compile(rules.replace("，禁止人工放行","").replace(":true",":false"),
                "个人竞技每校限四人","须由报名平台核验");
        assertEquals(d.mandatorySettings,ordinary.plan.requiredSettings);
        assertTrue(ordinary.mandatorySettings.isEmpty());
    }

    @Test
    void aRestrictedPromotionCannotBeDeclaredAutomaticOrWaivedByAReviewAnswer() {
        var d = compile("""
                {"younger":[{"quote":"混双只允许上调一档","refs":[1],"codes":[10],"force":"硬性",
                  "scope":"全项目","direction":"低龄上调","minInGroup":1,"maxSteps":1,"maxYounger":null}],
                 "automatic":[{"quote":"报名系统必须自动拒绝，不得人工放行","refs":[2],
                  "ruleQuote":"混双只允许上调一档","ruleRefs":[1],"forbidManual":true}]}
                ""","混双只允许上调一档","报名系统必须自动拒绝，不得人工放行");
        assertTrue(d.mandatoryAutomation.stream().anyMatch(t -> t.contains("混双只允许上调一档")));
        assertTrue(d.mandatorySettings.isEmpty());
        d.questions.forEach(q -> d.plan.answers.put(q.id(),"manual"));
        assertTrue(new PlanValidator().check(d,BuilderWorkflowTest.CAPS).errors().stream()
                .anyMatch(e -> e.contains("混双只允许上调一档")));
    }

    @Test
    void identicalTextAtAnotherLocationCannotCertifyAutomation() {
        String rules = """
                {"quotas":[{"quote":"个人竞技每校限四人","measure":"运动员名额","subject":"个人竞技","code":1,
                  "n":4,"ownerText":"每校","owner":"单位","partition":"合计","refs":[1],"force":"硬性"}],
                 "automatic":[{"quote":"报名平台必须校验本条","refs":[3],
                   "ruleQuote":"个人竞技每校限四人","ruleRefs":[2],"forbidManual":false}]}
                """;
        String[] rows = {"个人竞技每校限四人","个人竞技每校限四人","报名平台必须校验本条"};
        var d = compile(rules,rows);
        assertTrue(d.plan.requiredSettings.isEmpty());
        assertTrue(d.plan.requiredAutomation.stream().anyMatch(t -> t.contains("原文第2行") && t.contains(rows[1])));
        assertTrue(d.mandatoryAutomation.isEmpty());
        for (String invalid : List.of(rules.replace("\"ruleRefs\":[2]","\"ruleRefs\":[3]"),
                rules.replace("\"refs\":[3]","\"refs\":[]"),rules.replace(":false",":null"))) {
            assertThrows(IllegalArgumentException.class,() -> compile(invalid,rows));
        }
    }

    @Test
    void aPolicyClassificationCannotCertifyAnExplicitlyIndexedLimit() {
        String quote = "每单位报名人数按批复确定";
        var d = compileWithIndex("""
                {"limitRefs":[1],"limitFacts":[{"quote":"每单位报名人数按批复确定","scope":"单位","refs":[1]}]}
                ""","""
                {"policies":[{"quote":"每单位报名人数按批复确定","refs":[1],"policy":"单位提交","kind":"内置"}]}
                """,quote);
        assertTrue(d.sources.stream().anyMatch(s -> s.label().equals("规程条款 · Kimi 归类为单位提交")));
        assertTrue(d.sources.stream().noneMatch(s -> s.label().startsWith("系统校验")));
        explicitDecisionRequired(d);
    }

    @Test
    void duplicateIndexEntriesSurviveMergingSoTheyCanBeReviewed() {
        var first = json.readValue("""
                {"sport":"taekwondo","event":{},"projects":[],"limitFacts":[
                  {"quote":"各校限十人","refs":[1]},{"quote":"各校限十人","refs":[1]}]}
                """,RegulationProposal.class);
        var second = json.readValue("""
                {"sport":"taekwondo","event":{},"projects":[],"limitFacts":[]}
                """,RegulationProposal.class);
        var merged = new ProposalJoin(new ArrayList<>()).projects(List.of(first,second));
        assertEquals(2,merged.limitFacts().size());
        var d = compileWithIndex(json.writeValueAsString(merged),"""
                {"quotas":[{"quote":"各校限十人","refs":[1],"measure":"运动员名额","code":-1,
                 "n":10,"ownerText":"各校","owner":"单位","partition":"合计","force":"硬性"}]}
                ""","各校限十人");
        explicitDecisionRequired(d);
    }

    @Test
    void aSupportedSettingCannotCoverAnUnimplementedPartOfTheSameExcerpt() {
        String rule = "个人竞技每校限四人，另须通过赛前体测";
        String requirement = "以上两项须由报名平台拦截，不得人工放行";
        String template = """
                {"quotas":[{"quote":"%s","measure":"运动员名额","subject":"个人竞技","code":1,
                  "n":4,"ownerText":"每校","owner":"单位","partition":"合计","refs":[1],"force":"硬性"}],
                 "policies":[{"quote":"%s","kind":"不支持","policy":"其他","refs":[1]}],
                 "automatic":[{"quote":"%s","refs":[2],"ruleQuote":"%s","ruleRefs":[1],"forbidManual":true}]}
                """;
        for (String part : List.of(rule,"须通过赛前体测")) {
            var d = compile(template.formatted(rule,part,requirement,rule),rule,requirement);
            assertEquals(4,d.plan.find(FIGHT).perUnit);
            assertTrue(d.mandatoryAutomation.stream().anyMatch(t -> t.contains(rule)));
            d.questions.forEach(q -> d.plan.answers.put(q.id(),"manual"));
            assertTrue(new PlanValidator().check(d,BuilderWorkflowTest.CAPS).errors().stream().anyMatch(e -> e.contains(rule)));
        }
    }

    @Test
    void longAutomationTopicsWithTheSameOpeningAreIndependentlyActionable() {
        String prefix = "赛前须分别核实" + "参赛资格和证明文件".repeat(10);
        String ending = "核验不通过的不得提交报名申请，请主办单位妥善保存该项核验记录";
        String left = prefix + "证件" + ending, right = prefix + "考核" + ending;
        String template = """
                {"quote":"须由报名平台核验","refs":[2],"ruleQuote":"%s","ruleRefs":[1],"forbidManual":false}
                """;
        var d = compile("{\"automatic\":[" + template.formatted(left) + "," + template.formatted(right) + "]}",
                left + "。" + right,"须由报名平台核验");
        assertEquals(2,d.plan.requiredAutomation.size());
        assertTrue(d.plan.requiredAutomation.stream().allMatch(label -> label.length() <= 80));
        assertNotEquals(d.plan.requiredAutomation.get(0),d.plan.requiredAutomation.get(1));
        assertEquals(2,d.plan.unmetAutomation().size());
        var topics = List.copyOf(d.plan.requiredAutomation);
        new PlanEditor(json).apply(d,List.of(new BuilderDraft.Edit("automation",null,topics.get(0),"manual")),List.of());
        assertEquals(List.of(topics.get(0)),d.plan.acceptedManual);
        assertEquals(List.of(topics.get(1)),d.plan.unmetAutomation());
    }

    @Test
    void unassertedSlotsCannotCancelAnIndependentDelegationDecision() {
        String template = """
                {"delegations":[{"quote":"每个区县至多可选派四支","maxTeams":4,"refs":[1],"force":"硬性",
                 "teamCaps":[{"no":1,"n":null,"unlimited":false,"quote":"%s","refs":[2]}]}]}
                """;
        String limit = "每个区县至多可选派四支";
        var d = compile(template.formatted("各队名单同日交齐"), limit,"各队名单同日交齐");
        assertEquals(4,d.plan.maxDelegations);
        assertEquals(Collections.singletonList(null),d.plan.delegations);
        assertTrue(d.questions.isEmpty(),d.questions::toString);
        var missing = compile(template.formatted("一队名册最多七位"),limit,"一队名册最多七位");
        assertEquals(4,missing.plan.maxDelegations);
        assertFalse(missing.plan.delegations.contains(7));
        explicitDecisionRequired(missing);
    }

    @Test
    void repeatedSourceQualifiersInvalidateEvenAnOtherwiseNumericHardLimit() {
        String clause = "本部可分列若干支队伍，编排建议控制在六支，特殊情况另议";
        for (String force : List.of("例外","原则","冲突")) {
            String template = """
                    {"delegations":[
                      {"quote":"%s","refs":[1],"maxTeams":6,"force":"硬性","multiTeamText":"%s"},
                      {"quote":"%s","refs":[1],"maxTeams":null,"force":"%s"}]}
                    """;
            var d = compile(template.formatted(clause,"本部可分列若干支队伍",clause,force),clause);
            assertNull(d.plan.maxDelegations);
            assertEquals(Collections.singletonList(null),d.plan.delegations);
            explicitDecisionRequired(d);
            var coupled = compile(template.formatted(clause,clause,clause,force),clause);
            assertTrue(coupled.plan.delegations.isEmpty());
            explicitDecisionRequired(coupled);
        }
    }

    @Test
    void onlyMatchingTypedTeamCountsCanDiscardAnUnsupportedDuplicate() {
        String text = "甲组女子阵容可提交六支，男子阵容则可登记四队";
        String index = """
                {"limitFacts":[
                  {"quote":"女子阵容可提交六支","refs":[1],"code":9,"n":6,"scope":"团体队数",
                   "force":"硬性","gender":"女","groups":["甲组"]},
                  {"quote":"男子阵容则可登记四队","refs":[1],"code":9,"n":4,"scope":"团体队数",
                   "force":"硬性","gender":"男","groups":["甲组"]}]}
                """;
        String template = """
                {"delegations":[
                   {"quote":"%s","multiTeamText":"女子阵容可提交六支","refs":[1],"force":"硬性"},
                   {"quote":"男子阵容则可登记四队","maxTeams":4,"refs":[1],"force":"硬性"}],
                 "quotas":[{"quote":"%s","measure":"运动员名额","owner":"单位","partition":"每小项",
                   "code":9,"refs":[1],"n":6,"force":"硬性"}],
                 "teamQuotas":[
                   {"quote":"甲组女子阵容可提交六支","groups":["甲组"],"gender":"女","code":9,"n":6,"refs":[1],"force":"硬性"},
                   {"quote":"男子阵容则可登记四队","groups":["甲组"],"gender":"男","code":9,"n":4,"refs":[1],"force":"硬性"}]}
                """;
        var d = compileWithIndex(index,template.formatted(text,text),text);
        var project = d.plan.find(TEAM);
        assertEquals(6,project.find("甲组").femaleTeams);
        assertEquals(4,project.find("甲组").maleTeams);
        assertNull(project.perUnit);
        assertNull(project.perLevel);
        assertNull(d.plan.maxDelegations);
        assertTrue(d.plan.delegations.isEmpty());
        assertTrue(d.questions.isEmpty(),d.questions::toString);
        var absent = compileWithIndex(index,"{}",text);
        assertNull(absent.plan.find(TEAM).find("甲组").femaleTeams);
        assertNull(absent.plan.find(TEAM).find("甲组").maleTeams);
        assertEquals(2,absent.quotaReviews.size());
        for (var question : absent.questions) {
            assertTrue(question.id().startsWith(QuotaReview.PREFIX));
            assertEquals(List.of("verify0","wait"),question.choices().stream().map(BuilderDraft.Choice::key).toList());
            assertFalse(QuotaReview.verified(absent,question.id(),"verify0"));
        }
        var group = absent.plan.find(TEAM).find("甲组");
        group.femaleTeams = 6;
        absent.quotaReviews.forEach((id,options) -> assertEquals("femaleTeams".equals(options.get(0).field()),
                QuotaReview.verified(absent,id,"verify0")));
        group.maleTeams = 4;
        assertTrue(absent.quotaReviews.keySet().stream().allMatch(id -> QuotaReview.verified(absent,id,"verify0")));
        var wrongType = compileWithIndex(index.replace("团体队数","单位每小项"),template.formatted(text,text),text);
        assertNull(wrongType.plan.find(TEAM).find("甲组").femaleTeams);
        assertNull(wrongType.plan.find(TEAM).find("甲组").maleTeams);
        assertNull(wrongType.plan.maxDelegations);
        assertTrue(wrongType.plan.delegations.isEmpty());
        explicitDecisionRequired(wrongType);
    }

    @Test
    void aTeamCountCannotOverrideARealOwnerProjectOrOrdinalConflict() {
        String quote = "甲组女子阵容可提交六支";
        String template = """
                {"limitFacts":[{"quote":"女子阵容可提交六支","refs":[1],"n":6,%s}]}
                """;
        String conditions = """
                {"teamQuotas":[{"quote":"甲组女子阵容可提交六支","refs":[1],"code":9,
                 "groups":["甲组"],"gender":"女","force":"硬性","n":6}]}
                """;
        for (String detail : List.of(
                "\"scope\":\"单位每小项\",\"code\":11",
                "\"scope\":\"单位每小项\"",
                "\"scope\":\"单位每小项\",\"code\":9",
                "\"scope\":\"单位每小项\",\"code\":9,\"no\":6",
                "\"scope\":\"单位每小项\",\"code\":9,\"no\":3",
                "\"scope\":\"单位\",\"code\":9",
                "\"scope\":\"代表队数\",\"code\":-1")) {
            var d = compileWithIndex(template.formatted(detail),conditions,quote);
            assertNull(d.plan.find(TEAM).find("甲组").femaleTeams);
            explicitDecisionRequired(d);
        }
        var swapped = compile(conditions.replace("\"女\"","\"男\""),quote);
        assertNull(swapped.plan.find(TEAM).find("甲组").maleTeams);
        explicitDecisionRequired(swapped);
    }

    @Test
    void competingTeamAndDelegationCountsNeedIndependentSources() {
        String template = """
                {"delegations":[{"quote":"%s","maxTeams":7,"refs":[%d],"force":"硬性"}],
                 "teamQuotas":[{"quote":"甲组男子登记七队","code":9,"groups":["甲组"],"n":7,
                   "gender":"男","refs":[1],"force":"硬性"}]}
                """;
        String shared = "甲组男子登记七队";
        var conflict = compile(template.formatted(shared,1),shared);
        assertNull(conflict.plan.maxDelegations);
        assertNull(conflict.plan.find(TEAM).find("甲组").maleTeams);
        explicitDecisionRequired(conflict);
        String independent = "一家俱乐部可拆为七支";
        var distinct = compile(template.formatted(independent,2),shared,independent);
        assertEquals(7,distinct.plan.maxDelegations);
        assertEquals(7,distinct.plan.find(TEAM).find("甲组").maleTeams);
        assertTrue(distinct.questions.isEmpty(),distinct.questions::toString);
    }

    @Test
    void differentGroupsOnTheSameRowCannotTradeLimits() {
        for (String wrongScope : List.of("[]","[\"乙组\"]")) {
            var d = compile("{}","报名");
            var other = new EventPlan.Group();
            other.name = "乙组";
            other.male.add("男子");
            d.plan.find(TEAM).groups.add(other);
            var rules = json.readValue("""
                    {"teamQuotas":[{"quote":"甲组男子登记七队","code":9,"groups":%s,"n":7,
                      "gender":"男","refs":[1],"force":"硬性"}]}
                    """.formatted(wrongScope),Conditions.class);
            var event = json.readValue("{\"event\":{}}",RegulationProposal.class);
            new ProposalRules(d,new RegulationEvidence(lines("甲组男子登记七队，乙组男子登记八队"))).apply(rules,event);
            assertNull(d.plan.find(TEAM).find("甲组").maleTeams);
            assertNull(other.maleTeams);
            explicitDecisionRequired(d);
        }
    }

    @Test
    void fallbackPolicyCannotDischargeAnIndexedOrdinalOrQuantity() {
        for (String field : List.of("\"n\":9","\"no\":4")) {
            var d = compileWithIndex("""
                    {"limitFacts":[{"quote":"第四队限九人","refs":[1],%s}]}
                    """.formatted(field),"""
                    {"policies":[{"quote":"第四队限九人","refs":[1],"policy":"其他","kind":"不支持"}]}
                    ""","第四队限九人");
            assertTrue(d.sources.stream().anyMatch(s -> s.label().equals("待核对的名额条款")));
            explicitDecisionRequired(d);
        }
    }

    @Test
    void aShorterHardExcerptCannotDiscardItsParentException() {
        var d = compile("""
                {"delegations":[
                  {"quote":"允许分别组队","multiTeamText":"允许分别组队","refs":[1],"force":"硬性"},
                  {"quote":"原则上不多于八支","refs":[2],"maxTeams":8,"force":"硬性"},
                  {"quote":"原则上不多于八支，理事会同意后可增补","refs":[2],"force":"例外"}],
                 "quotas":[
                  {"quote":"个人竞技每所分部总计九位","code":1,"n":9,"refs":[3],"measure":"运动员名额",
                   "subject":"个人竞技","ownerText":"每所分部","owner":"单位","partition":"合计","force":"硬性"},
                  {"quote":"个人竞技每所分部总计九位，受邀选手另计","code":1,"refs":[3],
                   "measure":"运动员名额","force":"例外"}],
                 "teamQuotas":[
                  {"quote":"甲组男生至多十一队","code":9,"refs":[4],"groups":["甲组"],"n":11,"gender":"男","force":"硬性"},
                  {"quote":"甲组男生至多十一队，经审议可追加","code":9,"refs":[4],"force":"原则"}]}
                ""","允许分别组队","原则上不多于八支，理事会同意后可增补",
                "个人竞技每所分部总计九位，受邀选手另计","甲组男生至多十一队，经审议可追加");
        assertNull(d.plan.maxDelegations);
        assertEquals(Collections.singletonList(null),d.plan.delegations);
        assertNull(d.plan.find(FIGHT).perUnit);
        assertNull(d.plan.find(TEAM).find("甲组").maleTeams);
        explicitDecisionRequired(d);
    }

    @Test
    void aQualifiedFirstPassCountDoesNotCancelASeparateAffirmativePermission() {
        String text = "鼓励多队参与，通常控制在八支，特邀队不在此列";
        var d = compileWithIndex("""
                {"limitFacts":[{"quote":"通常控制在八支","refs":[1],"scope":"代表队数",
                 "code":-1,"n":8,"force":"原则"}]}
                ""","""
                {"delegations":[
                 {"quote":"鼓励多队参与，通常控制在八支","multiTeamText":"鼓励多队参与","refs":[1],
                  "maxTeams":8,"force":"硬性"},
                 {"quote":"鼓励多队参与，通常控制在八支，特邀队不在此列","refs":[1],"force":"原则"}]}
                """,text);
        assertNull(d.plan.maxDelegations);
        assertEquals(Collections.singletonList(null),d.plan.delegations);
        explicitDecisionRequired(d);
    }

    @Test
    void aQualifiedPerTeamCountCannotBeReintroducedByClippingTheReference() {
        var d = compile("""
                {"delegations":[
                 {"quote":"参赛方可成立多队","multiTeamText":"参赛方可成立多队","refs":[1],
                  "perTeam":18,"perTeamQuote":"每支限十八位","perTeamRefs":[2],"force":"硬性"},
                 {"quote":"每支限十八位，主办方可特批","refs":[2],"force":"例外"}]}
                ""","参赛方可成立多队","每支限十八位，主办方可特批");
        assertEquals(Collections.singletonList(null),d.plan.delegations);
        explicitDecisionRequired(d);
    }

    @Test
    void aTeamIndexMustAgreeOnGenderScopeAndForce() {
        String index = """
                {"limitFacts":[{"quote":"甲组女队登记六支","refs":[1],"scope":"团体队数","code":9,"n":6,
                 "gender":"女","groups":["甲组"],"force":"硬性"}]}
                """;
        String claim = """
                {"teamQuotas":[{"quote":"甲组女队登记六支","refs":[1],"code":9,"n":6,
                    "gender":"女","groups":["甲组"],"force":"硬性"}]}
                """;
        String row = "甲组女队登记六支";
        assertEquals(6,compileWithIndex(index,claim,row).plan.find(TEAM).find("甲组").femaleTeams);
        for (String altered : List.of(index.replace("\"女\"","\"男\""),index.replace("[\"甲组\"]","[]"),
                index.replace("\"硬性\"","\"原则\""),index.replace("\"硬性\"","\"例外\""),
                index.replace("\"groups\":[\"甲组\"],",""),index.replace("\"gender\":\"女\",",""))) {
            var d = compileWithIndex(altered,claim,row);
            assertNull(d.plan.find(TEAM).find("甲组").femaleTeams);
            assertTrue(d.sources.stream().anyMatch(s -> s.label().equals("待核对的名额条款")));
        }
    }

    @Test
    void partialValidationCannotConsumeAnUnappliedQuotaOrNumberedCap() {
        var d = compileWithIndex("""
                {"limitFacts":[{"quote":"个人竞技各校共限九人","refs":[1],"code":1,"scope":"单位","n":9},
                  {"quote":"第一队五人","refs":[2],"scope":"代表队","code":-1,"no":1,"n":5},
                  {"quote":"限两队","refs":[2],"scope":"代表队数","code":-1,"n":2}]}
                ""","""
                {"quotas":[{"quote":"个人竞技各校共限九人","refs":[1],"code":1,"n":9,"measure":"运动员名额",
                    "subject":"另一个项目","ownerText":"各校","owner":"单位","partition":"合计","force":"硬性"}],
                 "delegations":[{"quote":"限两队","refs":[2],"maxTeams":2,"force":"硬性","teamCaps":[
                   {"quote":"第一队五人","refs":[2],"no":1,"n":5,"unlimited":false},
                   {"quote":"第二队另报","refs":[2],"no":2,"n":null,"unlimited":false}]}]}
                ""","个人竞技各校共限九人","限两队，第一队五人、第二队另报");
        assertNull(d.plan.find(FIGHT).perUnit);
        assertTrue(d.plan.delegations.isEmpty());
        assertEquals(3,d.sources.stream().filter(s -> s.label().equals("待核对的名额条款")).count());
    }

    @Test
    void oneHeadcountWithTwoOwnersNeedsAChoiceButSeparateSourcesCanCoexist() {
        String teamCount = "每一协会至多派五支";
        String eventLimit = "各协会报送的名单至多十五名";
        String perTeam = "每支代表队最多十五名";
        String template = """
                {"delegations":[{"quote":"每一协会至多派五支","refs":[1],"maxTeams":5,"force":"硬性",
                   "perTeam":15,"perTeamQuote":"%s","perTeamRefs":[%d]}],
                 "quotas":[{"quote":"各协会报送的名单至多十五名","refs":[2],"measure":"运动员名额",
                   "ownerText":"各协会","owner":"单位","partition":"合计","code":-1,"n":15,"force":"硬性"}]}
                """;
        var disputed = compile(template.formatted("报送的名单至多十五名",2),teamCount,eventLimit);
        assertEquals(5,disputed.plan.maxDelegations);
        assertEquals(Collections.singletonList(null),disputed.plan.delegations);
        assertNull(disputed.plan.unitLimit);
        assertTrue(disputed.questions.stream().anyMatch(q -> q.id().startsWith(EventQuotaDecision.PREFIX)));
        var separate = compile(template.formatted(perTeam,3),teamCount,eventLimit,perTeam);
        assertEquals(5,separate.plan.maxDelegations);
        assertEquals(List.of(15),separate.plan.delegations);
        assertEquals(15,separate.plan.unitLimit);
        assertTrue(separate.questions.isEmpty(),separate.questions::toString);
    }
}
