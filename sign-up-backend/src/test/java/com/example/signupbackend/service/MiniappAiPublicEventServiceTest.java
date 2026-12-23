package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiAnswer.Action;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.sportsmeet.MeetIntegrationService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static com.example.signupbackend.service.MiniappAiPublicEventService.Query;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MiniappAiPublicEventServiceTest {
    private final EventService events = mock(EventService.class);
    private final ContestService contests = mock(ContestService.class);
    private final ContestGroupService groups = mock(ContestGroupService.class);
    private final ContestGroupItemMapper levels = mock(ContestGroupItemMapper.class);
    private final MeetIntegrationService meets = mock(MeetIntegrationService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T04:00:00Z"), ZoneId.of("Asia/Shanghai"));
    private final MiniappAiPublicEventService service = new MiniappAiPublicEventService(events, contests, groups, levels, meets, clock);

    @Test
    void recognizesSearchAndPublicQuestionVariations() {
        assertEquals(Query.SEARCH, MiniappAiPublicEventService.classify("现在还有哪些赛事可以报名？"));
        assertEquals(Query.SEARCH, MiniappAiPublicEventService.classify("哪些赛事可以报名"));
        assertEquals(Query.SEARCH, MiniappAiPublicEventService.classify("帮我找一下春季邀请赛"));
        assertEquals(Query.SEARCH, MiniappAiPublicEventService.classify("找全国冠军赛"));
        assertEquals(Query.WINDOW, MiniappAiPublicEventService.classify("春季邀请赛今天还能报吗"));
        assertEquals(Query.DETAILS, MiniappAiPublicEventService.classify("赛事地点在哪里？"));
        assertEquals(Query.DETAILS, MiniappAiPublicEventService.classify("几点开赛"));
        assertEquals(Query.DETAILS, MiniappAiPublicEventService.classify("比赛什么时候开始"));
        assertEquals(Query.REGULATION, MiniappAiPublicEventService.classify("哪里看比赛规程"));
        assertEquals(Query.PROJECTS, MiniappAiPublicEventService.classify("有哪些项目组别"));
        assertEquals(Query.PROJECTS, MiniappAiPublicEventService.classify("这场比赛有哪些组别"));
        assertEquals(Query.PROJECTS, MiniappAiPublicEventService.classify("这个赛事有哪些组别？"));
        assertEquals(Query.PROJECTS, MiniappAiPublicEventService.classify("项目有哪些"));
        assertEquals(Query.SCHEDULE, MiniappAiPublicEventService.classify("运动会赛程发布了吗"));
        assertEquals(Query.SCHEDULE, MiniappAiPublicEventService.classify("女子100米明天几点"));
        assertEquals(Query.RESULTS, MiniappAiPublicEventService.classify("100米成绩出来了吗？"));
        assertEquals(Query.RESULTS, MiniappAiPublicEventService.classify("男子 100 米第 1 名是谁"));
        assertEquals(Query.STANDINGS, MiniappAiPublicEventService.classify("运动会团体排名"));
        assertEquals(List.of(Query.REGULATION, Query.WINDOW), MiniappAiPublicEventService.classifyAll("什么时候截止，规程在哪里"));
    }

    @Test
    void listsOnlyMatchingApprovedOpenEventsAndBoundsTheOptions() {
        Event open = event(1, "城东邀请赛", "城东体育馆", "approved", false);
        Event notApproved = event(2, "城南邀请赛", "城南体育馆", "pending", false);
        Event closed = event(3, "冬季联赛", "城北体育馆", "approved", false);
        closed.setSignupEnd(LocalDateTime.parse("2026-12-07T11:00:00"));
        Event meet = event(4, "城北中学运动会", "学校田径场", "approved", true);
        List<Event> publicEvents = new java.util.ArrayList<>(List.of(open, notApproved, closed, meet));
        IntStream.range(5, 12).mapToObj(id -> event(id, "友谊赛" + id, "城东体育馆", "approved", false))
                .forEach(publicEvents::add);
        when(events.findApproved()).thenReturn(publicEvents);

        var openEvents = service.answer(Query.SEARCH, null, "现在还有哪些赛事可以报名？");
        assertEquals(5, openEvents.eventOptions().size());
        assertEquals(1L, openEvents.eventOptions().get(0).eventId());
        assertFalse(openEvents.resumeAfterEventChoice());
        assertTrue(openEvents.eventOptions().stream().noneMatch(option -> option.eventId() == 2L || option.eventId() == 3L));
        assertEquals(openEvents, service.answer(Query.SEARCH, null, "哪些赛事可以报名"));
        assertEquals(openEvents, service.answer(Query.SEARCH, 1L, "有哪些在报名中的赛事"));
        assertEquals(openEvents, service.answer(Query.SEARCH, 1L, "哪些赛事我可以报名"));
        assertEquals(List.of(4L), service.answer(Query.SEARCH, null, "有哪些运动会？")
                .eventOptions().stream().map(MiniappAiPublicEventService.EventOption::eventId).toList());
        assertFalse(service.answer(Query.SEARCH, null, "最近有哪些赛事？").eventOptions().isEmpty());

        var named = service.answer(Query.SEARCH, null, "帮我找一下城南邀请赛");
        assertTrue(named.eventOptions().isEmpty());
        assertTrue(named.answer().contains("未找到"));
    }

    @Test
    void aNamedEventOverridesAnUnrelatedSelectionAndDuplicatesAreReplayedAgainstTheChoice() {
        Event north = event(1, "春季邀请赛", "城北体育馆", "approved", false);
        north.setSignupEnd(LocalDateTime.parse("2026-12-08T17:00:00"));
        Event south = event(2, "春季邀请赛", "城南体育馆", "approved", false);
        Event unrelated = event(3, "市青少年联赛", "市体育馆", "approved", false);
        when(events.findApproved()).thenReturn(List.of(north, south, unrelated));
        when(events.findById(1L)).thenReturn(north);
        when(events.findById(2L)).thenReturn(south);

        var ambiguous = service.answer(Query.WINDOW, 3L, "春季邀请赛什么时候报名截止？");
        assertEquals(List.of(1L, 2L), ambiguous.eventOptions().stream().map(MiniappAiPublicEventService.EventOption::eventId).toList());
        assertTrue(ambiguous.resumeAfterEventChoice());

        var replay = service.answer(Query.WINDOW, 1L, "春季邀请赛什么时候报名截止？");
        assertTrue(replay.answer().contains("2026-12-08 17:00"));
        assertEquals(List.of(new Action("EVENT_SIGNUP", 1L, null)), replay.actions());
        assertFalse(replay.resumeAfterEventChoice());

        var specific = service.answer(Query.WINDOW, 3L, "城南体育馆的春季邀请赛今天还能报名吗");
        assertEquals(List.of(new Action("EVENT_SIGNUP", 2L, null)), specific.actions());
        verify(events, never()).findById(3L);
        assertFalse(service.findNamedEvent("本单位运动会报名状态").named());
        assertFalse(service.findNamedEvent("当前赛事什么时候报名").named());
        assertFalse(service.findNamedEvent("「少年组」的报名条件").named());
        assertFalse(service.findNamedEvent("「张三」的比赛成绩").named());
    }

    @Test
    void usesTheShanghaiClockAndDeclinesToGuessUnpublishedFacts() {
        Event event = event(1, "冬季邀请赛", "城北体育馆", "approved", false);
        when(events.findById(1L)).thenReturn(event);
        assertTrue(service.answer(Query.WINDOW, 1L, "今天还能报吗").answer().contains("当前在报名时间内"));
        event.setSignupEnd(LocalDateTime.parse("2026-12-07T10:59:00"));
        assertTrue(service.answer(Query.WINDOW, 1L, "今天还能报吗").answer().contains("报名已截止"));
        event.setSignupEnd(null);
        assertTrue(service.answer(Query.WINDOW, 1L, "今天还能报吗").answer().contains("报名截止时间未公布"));
        event.setSignupEnd(LocalDateTime.parse("2026-12-07T16:00:00"));
        event.setStatus("closed");
        assertTrue(service.answer(Query.WINDOW, 1L, "今天还能报吗").answer().contains("当前赛事不可报名"));
        event.setStatus("open");
        event.setSignupEnd(LocalDateTime.parse("2026-12-07T12:00:00"));
        assertTrue(service.answer(Query.WINDOW, 1L, "今天还能报吗").answer().contains("当前在报名时间内"));
        event.setRegistrationMode("SPORTS_MEET");
        assertTrue(service.answer(Query.WINDOW, 1L, "今天还能报吗").answer().contains("报名已截止"));

        assertEquals("EVENT_DETAIL", service.answer(Query.REGULATION, 1L, "给我看规程").actions().get(0).type());
        event.setRegulationObjectKey("private/storage-key");
        var published = service.answer(Query.REGULATION, 1L, "给我看规程");
        assertEquals(List.of(new Action("REGULATION", 1L, null)), published.actions());
        assertFalse(published.answer().contains("storage-key"));
    }

    @Test
    void requiresExplicitYearAndLocationEvenWithOnlyOneCandidate() {
        Event old = event(1, "青少年公开赛", "城北体育馆", "approved", false);
        old.setGameStart(LocalDateTime.parse("2025-12-16T09:00:00"));
        old.setSignupEnd(LocalDateTime.parse("2025-12-07T16:00:00"));
        when(events.findById(1L)).thenReturn(old);
        when(events.findApproved()).thenReturn(List.of(old));

        var wrongYear = service.answer(Query.WINDOW, 1L, "2026年青少年公开赛什么时候截止");
        var wrongVenue = service.answer(Query.WINDOW, 1L, "城南体育馆的青少年公开赛什么时候截止");
        var wrongVenueSuffix = service.answer(Query.WINDOW, 1L, "青少年公开赛在城南体育馆什么时候截止");
        var contradictoryVenues = service.answer(Query.WINDOW, 1L, "青少年公开赛在城北体育馆举办，地点是城南体育馆，什么时候截止");
        var implicitEvent = service.answer(Query.WINDOW, 1L, "2026年什么时候截止");
        for (var answer : List.of(wrongYear, wrongVenue, wrongVenueSuffix, contradictoryVenues, implicitEvent)) {
            assertEquals(List.of(new Action("CHOOSE_EVENT", null, null)), answer.actions());
            assertFalse(answer.answer().contains("2025-12-07"));
        }
        assertEquals(List.of(new Action("EVENT_SIGNUP", 1L, null)),
                service.answer(Query.WINDOW, null, "2025年城北体育馆的青少年公开赛什么时候截止").actions());
        old.setLocation(null);
        old.setName("城北体育馆青少年公开赛");
        assertEquals(List.of(new Action("CHOOSE_EVENT", null, null)),
                service.answer(Query.WINDOW, 1L, "在城北体育馆举办的「城北体育馆青少年公开赛」什么时候截止").actions());
        old.setLocation("广州北京路体育馆");
        assertEquals(List.of(new Action("CHOOSE_EVENT", null, null)),
                service.answer(Query.WINDOW, 1L, "在北京举办的「城北体育馆青少年公开赛」什么时候截止").actions());
        assertFalse(service.hasExplicitScope("我家孩子2012年9月出生，能报少年组吗"));
        assertFalse(service.hasExplicitScope("出生日期为2012年9月，能报少年组吗"));
        assertFalse(service.hasExplicitScope("规程在哪里"));
    }

    @Test
    void resolvesSameNamedEditionsUsingTheRequestedYearForSearchAndQuestions() {
        Event old = event(1, "2025年青少年公开赛", "城北体育馆", "approved", false);
        old.setGameStart(LocalDateTime.parse("2025-12-16T09:00:00"));
        Event current = event(2, "2026年青少年公开赛", "城北体育馆", "approved", false);
        when(events.findApproved()).thenReturn(List.of(old, current));
        when(events.findById(2L)).thenReturn(current);

        assertEquals(List.of(new Action("EVENT_SIGNUP", 2L, null)),
                service.answer(Query.WINDOW, 1L, "2026 年青少年公开赛什么时候截止").actions());
        assertEquals(List.of(2L), service.answer(Query.SEARCH, null, "2026年有哪些赛事")
                .eventOptions().stream().map(MiniappAiPublicEventService.EventOption::eventId).toList());
        assertTrue(service.answer(Query.SEARCH, null, "找2027年青少年公开赛").eventOptions().isEmpty());
    }

    @Test
    void listsActualGroupLevelsForTheNamedProjectAndRejectsCrossEventRows() {
        Event event = event(1, "春季邀请赛", "城北体育馆", "approved", false);
        when(events.findById(1L)).thenReturn(event);
        when(contests.findByEventId(1L)).thenReturn(List.of(contest(11, 1, "单打"), contest(12, 1, "团体")));
        when(groups.findByEventId(1L)).thenReturn(List.of(
                group(21, 1, 11, "U12"), group(22, 1, 12, "成年组"), group(23, 2, 11, "外场组")));
        ContestGroupItem individualLevel = level(21, 1, "甲级");
        when(levels.findByContestGroupIds(List.of(21L))).thenReturn(List.of(individualLevel, level(21, 2, "外场级")));

        var answer = service.answer(Query.PROJECTS, 1L, "单打有哪些组别和级别");
        assertTrue(answer.answer().contains("单打 · U12"));
        assertTrue(answer.answer().contains("甲级"));
        assertFalse(answer.answer().contains("成年组"));
        assertFalse(answer.answer().contains("外场"));
    }

    @Test
    void distinguishesPublishedMeetDataFromUnlinkedUnpublishedAndUnavailable() {
        Event meet = event(1, "校园运动会", "校田径场", "approved", true);
        when(events.findById(1L)).thenReturn(meet);
        when(meets.publicDataForAssistant(1L, "schedule", 100))
                .thenReturn(Map.of("status", "UNLINKED"))
                .thenReturn(Map.of("status", "UNPUBLISHED"))
                .thenThrow(new IllegalStateException("secret integration URL"))
                .thenReturn(Map.of("status", "AVAILABLE", "items", List.of(Map.of(
                        "eventName", "男子100米", "time", "2026-12-08T14:20:00", "site", "校田径场",
                        "participants", List.of(Map.of("name", "不在赛程摘要中展示"))))));
        assertTrue(service.answer(Query.SCHEDULE, 1L, "赛程").answer().contains("尚未关联"));
        assertTrue(service.answer(Query.SCHEDULE, 1L, "赛程").answer().contains("尚未公开"));
        var unavailable = service.answer(Query.SCHEDULE, 1L, "赛程");
        assertTrue(unavailable.answer().contains("暂时无法读取"));
        assertFalse(unavailable.answer().contains("secret"));
        var published = service.answer(Query.SCHEDULE, 1L, "100米赛程");
        assertTrue(published.answer().contains("男子100米"));
        assertTrue(published.answer().contains("2026-12-08 14:20"));
        assertFalse(published.answer().contains("14:20…"));
        assertFalse(published.answer().contains("不在赛程摘要中展示"));
        assertEquals(List.of(new Action("SPORTS_MEET_SCHEDULE", 1L, null)), published.actions());
    }

    @Test
    void summarizesPublicResultsWithoutClaimingOrdinaryEventPublication() {
        Event meet = event(1, "校园运动会", "校田径场", "approved", true);
        Event regular = event(2, "冬季邀请赛", "城北体育馆", "approved", false);
        when(events.findById(1L)).thenReturn(meet);
        when(events.findById(2L)).thenReturn(regular);
        when(meets.publicResultsForAssistant(1L, 1, 100, "100m", ""))
                .thenReturn(resultPage(1, 3, List.of(
                        Map.of("eventName", "男子100m", "name", "测试选手", "result", "12.34", "roundRank", 1, "status", "VALID"),
                        Map.of("eventName", "女子100m", "name", "女子项目选手", "result", "13.12", "roundRank", 1, "status", "VALID"),
                        Map.of("eventName", "女子跳高", "name", "其他项目", "result", "1.54", "status", "VALID"))));
        assertFalse(service.findNamedEvent("男子100米比赛成绩").named());
        var published = service.answer(Query.RESULTS, 1L, "男子100米比赛成绩");
        assertTrue(published.answer().contains("12.34"));
        assertTrue(published.answer().contains("本轮第 1 名"));
        assertFalse(published.answer().contains("女子跳高"));
        assertFalse(published.answer().contains("女子项目选手"));
        assertEquals(List.of(new Action("SPORTS_MEET_RESULTS", 1L, null)), published.actions());

        assertEquals("EVENT_MEDALS", service.answer(Query.RESULTS, 2L, "成绩").actions().get(0).type());
        verify(meets, never()).publicResultsForAssistant(eq(2L), anyInt(), anyInt(), anyString(), anyString());
    }

    @Test
    void asksForARoundAndNeverMixesTrackEventsOrHeatAndRoundRank() {
        Event meet = event(1, "校园运动会", "校田径场", "approved", true);
        when(events.findById(1L)).thenReturn(meet);
        var rows = List.of(
                score("男子100m", "第一轮预赛", "1", "预赛选手", "一中", 1, 1),
                score("男子100m", "第一轮预赛", "2", "另一预赛选手", "一中", 2, 1),
                score("男子100m", "决赛", "1", "决赛选手", "一中", 1, 1),
                score("男子4×100m接力", "决赛", "1", "接力队", "一中", 1, 1),
                score("男子100m栏", "决赛", "1", "栏项目选手", "一中", 1, 1));
        when(meets.publicResultsForAssistant(eq(1L), eq(1), eq(100), anyString(), eq("")))
                .thenReturn(resultPage(1, rows.size(), rows));

        var ambiguous = service.answer(Query.RESULTS, 1L, "男子 100 米第 1 名是谁");
        assertTrue(ambiguous.answer().contains("请确认要查哪个轮次"));
        assertFalse(ambiguous.answer().contains("选手"));
        var finalPlace = service.answer(Query.RESULTS, 1L, "男子100米决赛第一名是谁");
        assertTrue(finalPlace.answer().contains("决赛选手"));
        var finalResults = service.answer(Query.RESULTS, 1L, "男子100米决赛成绩");
        assertTrue(finalResults.answer().contains("决赛选手"));
        assertFalse(finalResults.answer().contains("预赛选手"));
        assertFalse(finalPlace.answer().contains("接力队"));
        assertFalse(finalPlace.answer().contains("栏项目选手"));
        assertFalse(finalPlace.answer().contains("预赛选手"));
        var finalist = service.answer(Query.RESULTS, 1L, "男子100米冠军是谁");
        assertEquals(finalPlace, finalist);
        var heatPlace = service.answer(Query.RESULTS, 1L, "男子100米预赛第二组第一名是谁");
        assertTrue(heatPlace.answer().contains("另一预赛选手"));
        assertTrue(heatPlace.answer().contains("本组第 1 名"));
        assertEquals(heatPlace, service.answer(Query.RESULTS, 1L, "男子100米第1轮预赛第二组第一名是谁"));
        var relay = service.answer(Query.RESULTS, 1L, "男子4×100米接力决赛第一名是谁");
        assertTrue(relay.answer().contains("接力队"));
        assertFalse(relay.answer().contains("决赛选手"));
    }

    @Test
    void followsPublishedPaginationAndChecksNamesAndGroupsExactly() {
        Event meet = event(1, "校园运动会", "校田径场", "approved", true);
        when(events.findById(1L)).thenReturn(meet);
        var otherRows = IntStream.range(0, 100)
                .mapToObj(i -> score("男子100m U14组", "决赛", "1", "张小明乐", "一中", 2, 2)).toList();
        when(meets.publicResultsForAssistant(eq(1L), eq(1), eq(100), eq("100m"), anyString()))
                .thenReturn(resultPage(1, 103, otherRows));
        when(meets.publicResultsForAssistant(eq(1L), eq(2), eq(100), eq("100m"), anyString()))
                .thenReturn(resultPage(2, 103, List.of(
                score("男子100m U12组", "决赛", "1", "张小明", "一中", 1, 1),
                score("男子100m U12组", "决赛", "1", "张小明", "二中", 2, 2),
                score("男子100m U14组", "决赛", "1", "张小明乐", "一中", 3, 3))));

        var sameName = service.answer(Query.RESULTS, 1L, "男子100米U12组张小明的成绩");
        assertTrue(sameName.answer().contains("查到多个同名条目"));
        assertFalse(sameName.answer().contains("张小明乐"));
        var specific = service.answer(Query.RESULTS, 1L, "男子100米U12组「张小明」（单位：一中）的成绩");
        assertTrue(specific.answer().contains("张小明 · 一中"));
        assertFalse(specific.answer().contains("二中"));
        var unknown = service.answer(Query.RESULTS, 1L, "男子100米U12组查小明的成绩");
        assertTrue(unknown.answer().contains("未找到符合条件的条目"));
        assertFalse(unknown.answer().contains("张小明"));
        verify(meets, times(2)).publicResultsForAssistant(1L, 2, 100, "100m", "张小明");

        when(meets.publicResultsForAssistant(1L, 2, 100, "100m", "张小明")).thenReturn(Map.of("status", "UNPUBLISHED"));
        assertTrue(service.answer(Query.RESULTS, 1L, "男子100米U12组张小明的成绩").answer().contains("尚未公开"));
    }

    @Test
    void distinguishesAnInterruptedScanFromNoMatchingResults() {
        Event meet = event(1, "校园运动会", "校田径场", "approved", true);
        when(events.findById(1L)).thenReturn(meet);
        var otherRows = IntStream.range(0, 100)
                .mapToObj(i -> score("男子100m", "决赛", "1", "其他选手", "一中", 2, 2)).toList();
        when(meets.publicResultsForAssistant(1L, 1, 100, "100m", "张小明")).thenReturn(resultPage(1, 301, otherRows));
        when(meets.publicResultsForAssistant(1L, 2, 100, "100m", "张小明")).thenReturn(resultPage(2, 301, otherRows));
        when(meets.publicResultsForAssistant(1L, 3, 100, "100m", "张小明")).thenReturn(resultPage(3, 301, otherRows));
        var incomplete = service.answer(Query.RESULTS, 1L, "男子100米决赛张小明的成绩");
        assertTrue(incomplete.answer().contains("无法完整核对"));
        assertFalse(incomplete.answer().contains("没有找到"));
        assertFalse(incomplete.answer().contains("其他选手"));

        when(meets.publicResultsForAssistant(1L, 2, 100, "100m", "张小明")).thenThrow(new IllegalStateException("upstream timeout"));
        assertTrue(service.answer(Query.RESULTS, 1L, "男子100米决赛张小明的成绩").upstreamUnavailable());
    }

    @Test
    void repeatedNamesAcrossRoundsRequireAStableIdentityOrClarification() {
        Event meet = event(1, "校园运动会", "校田径场", "approved", true);
        when(events.findById(1L)).thenReturn(meet);
        var prelim = new java.util.HashMap<>(score("男子100m", "第一轮预赛", "1", "张小明", "一中", 2, 1));
        var finalRound = new java.util.HashMap<>(score("男子100m", "决赛", "1", "张小明", "一中", 1, 1));
        when(meets.publicResultsForAssistant(1L, 1, 100, "100m", "张小明"))
                .thenReturn(resultPage(1, 2, List.of(prelim, finalRound)));
        String question = "男子100米张小明的成绩";
        assertTrue(service.answer(Query.RESULTS, 1L, question).answer().contains("多个同名条目"));

        prelim.put("participantKey", "athlete-5");
        finalRound.put("participantKey", "athlete-5");
        String answer = service.answer(Query.RESULTS, 1L, question).answer();
        assertTrue(answer.contains("第一轮预赛") && answer.contains("决赛"));
        assertFalse(answer.contains("athlete-5"));
    }

    @Test
    void neverReadsTheProjectsOrScoreOfAnUnapprovedEvent() {
        Event hidden = event(1, "筹备赛事", "城北体育馆", "pending", true);
        when(events.findById(1L)).thenReturn(hidden);
        assertTrue(service.answer(Query.RESULTS, 1L, "成绩").answer().contains("暂不可查看"));
        assertTrue(service.answer(Query.PROJECTS, 1L, "项目组别").answer().contains("暂不可查看"));
        verifyNoInteractions(contests, groups, levels, meets);
    }

    private Event event(long id, String name, String location, String auditStatus, boolean sportsMeet) {
        Event event = new Event();
        event.setId(id);
        event.setName(name);
        event.setLocation(location);
        event.setAuditStatus(auditStatus);
        event.setStatus("open");
        event.setRegistrationMode(sportsMeet ? "SPORTS_MEET" : "STANDARD");
        event.setSignupStart(LocalDateTime.parse("2026-12-01T09:00:00"));
        event.setSignupEnd(LocalDateTime.parse("2026-12-07T16:00:00"));
        event.setGameStart(LocalDateTime.parse("2026-12-16T09:00:00"));
        return event;
    }

    private Contest contest(long id, long eventId, String name) {
        Contest contest = new Contest();
        contest.setId(id);
        contest.setEventId(eventId);
        contest.setName(name);
        return contest;
    }

    private ContestGroup group(long id, long eventId, long contestId, String name) {
        ContestGroup group = new ContestGroup();
        group.setId(id);
        group.setEventId(eventId);
        group.setContestId(contestId);
        group.setName(name);
        return group;
    }

    private ContestGroupItem level(long groupId, long eventId, String name) {
        ContestGroupItem item = new ContestGroupItem();
        item.setContestGroupId(groupId);
        item.setEventId(eventId);
        item.setItemName(name);
        return item;
    }

    private static Map<String, Object> score(String project, String round, String heat, String name,
                                             String unit, int roundRank, int groupRank) {
        return Map.of("eventName", project, "round", round, "group", heat, "name", name, "unit", unit,
                "roundRank", roundRank, "groupRank", groupRank, "rank", groupRank, "status", "VALID", "result", "12.3");
    }

    private static Map<String, Object> resultPage(int page, long total, List<Map<String, Object>> rows) {
        return Map.of("status", "AVAILABLE", "total", total, "page", page, "pageSize", 100, "items", rows);
    }
}
