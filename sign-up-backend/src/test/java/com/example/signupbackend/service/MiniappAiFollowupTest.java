package com.example.signupbackend.service;

import com.example.signupbackend.service.MiniappAiConversationStore.Intent;
import com.example.signupbackend.service.MiniappAiConversationStore.State;
import com.example.signupbackend.service.MiniappAiRosterService.Filter;
import com.example.signupbackend.service.MiniappAiRosterService.QueryMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MiniappAiFollowupTest {
    private final Filter group = new Filter(null, "个人组", null);
    private final State roster = new State(10L, null, Intent.ROSTER, group);

    @Test
    void keepsRosterCountsSeparateFromOtherPeopleQuestions() {
        assertEquals(QueryMode.COUNT, MiniappAiFollowup.rosterQuery("那有多少人已经报名？", roster, 10L).mode());
        assertNull(MiniappAiFollowup.rosterQuery("有几个人获奖？", roster, 10L));
        assertNull(MiniappAiFollowup.rosterQuery("另一个学校有多少人？", roster, 10L));
        assertNull(MiniappAiFollowup.rosterQuery("有多少人还没报名？", roster, 10L));
        assertNull(MiniappAiFollowup.rosterQuery("查看审核意见", roster, 10L));
    }

    @Test
    void repeatsOrResetsRosterWithoutReplacingCanonicalFilters() {
        assertEquals(group, MiniappAiFollowup.rosterQuery("那名单呢？", roster, 10L).filter());
        assertEquals(Filter.NONE, MiniappAiFollowup.rosterQuery("取消筛选", roster, 10L).filter());
        assertFalse(MiniappAiFollowup.rosterQuery("只看个人组", null, 10L).ownScope());
        assertEquals("公开组", MiniappAiFollowup.rosterQuery("只看公开组", roster, 10L).filter().groupName());
    }

    @Test
    void recognizesExplicitGroupAndProjectInFirstTurnAndOverridesOnlyChangedDimensions() {
        var team = new State(10L, null, Intent.ROSTER, new Filter(null, "团体组", "品势"));
        String pendingQuestion = "本单位个人组有几个人还没审核？";
        assertEquals(new Filter(null, "个人组", null), MiniappAiFollowup.rosterQuery(pendingQuestion, null, 10L).filter());
        assertEquals(new Filter(null, "个人组", "品势"), MiniappAiFollowup.rosterQuery(pendingQuestion, team, 10L).filter());
        assertEquals(new Filter(null, "团体组", "竞技"), MiniappAiFollowup.rosterQuery("本单位竞技项目有多少人报名？", team, 10L).filter());
        assertEquals(new Filter(null, "个人组", "竞技"), MiniappAiFollowup.rosterQuery("本单位竞技项目、个人组有多少人？", team, 10L).filter());
        assertTrue(MiniappAiFollowup.rosterQuery("本单位个人组和团体组有几个人还没审核？", team, 10L).clarifyFilter());
    }

    @Test
    void publicIntentDoesNotMistakeOpenTournamentForPublicRoster() {
        assertTrue(MiniappAiFollowup.publicRoster("查赛事公开名单"));
        assertFalse(MiniappAiFollowup.publicRoster("青春公开赛本单位报名名单"));
        assertEquals("这场赛事的规程在哪里？", MiniappAiFollowup.completePublicQuestion("那规程呢", 10L));
        assertEquals("那规程呢", MiniappAiFollowup.completePublicQuestion("那规程呢", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"还有别的单位报名吗", "有没有其他学校已经报名？", "全场有多少支队伍参加比赛",
            "现在报名单位有几家？", "我们之外另外几家道馆的报名状态", "查看海宁市实验小学报名名单",
            "除了我们还有哪些队伍报名？", "外校报没报？", "这场比赛有几个球队报了名？", "报了这场的单位都有谁？",
            "本单位之外还有哪些选手报名？", "除我们以外，还有队伍报名吗？", "报名单位都有哪些？"})
    void recognizesThirdPartyRegistrationQuestions(String question) {
        assertTrue(MiniappAiFollowup.otherUnitSignups(question));
    }

    @ParameterizedTest
    @ValueSource(strings = {"其他学校能不能报名？", "外地俱乐部如何参赛？", "别的学校报名截止时间是几点？",
            "哪个单位能报青少年组？", "其他单位的比赛成绩", "本单位有哪些队伍已经报名？", "查赛事公开名单",
            "还有其他单位能报名吗？", "其他单位报名结束了吗？", "允许其他学校报名吗？",
            "其他单位的参赛成绩能查吗？", "报名队伍的赛程在哪看？", "哪个队伍参加本场比赛拿了第一名？",
            "我所在学校报了几个队？"})
    void preservesEligibilityAndExistingScopes(String question) {
        assertFalse(MiniappAiFollowup.otherUnitSignups(question));
    }

    @ParameterizedTest
    @ValueSource(strings = {"其他不能问吗", "那你还能帮我查什么？", "这里还可以问点别的吗",
            "除了报名时间，还可以问什么呢？", "这个报名助手有什么功能", "这个助手怎么用？",
            "还能问什么问题", "别的内容也能问吗？", "那能不能问点别的？", "问点别的行吗？", "我能问你点别的吗？",
            "除了报名时间和规程，还有什么可以查？", "你会回答什么类型的问题？"})
    void recognizesCapabilityQuestions(String question) {
        assertTrue(MiniappAiFollowup.capabilityQuestion(question));
    }

    @ParameterizedTest
    @ValueSource(strings = {"其他单位报名没", "还能报名吗", "可以查哪些赛事",
            "除了报名时间，还可以问报名进度吗", "怎么用报名表", "其他组可以问审核进度吗"})
    void preservesQuestionsWithASpecificTopic(String question) {
        assertFalse(MiniappAiFollowup.capabilityQuestion(question));
    }
}
