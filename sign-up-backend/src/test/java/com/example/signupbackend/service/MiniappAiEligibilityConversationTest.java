package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.ContestGroupItem;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.MiniappAiChatRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;
import com.example.signupbackend.service.EventRegulationDocumentService.Document;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Assessment;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Profile;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Request;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Status;
import com.example.signupbackend.service.MiniappAiEligibilityBusinessService.Subject;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MiniappAiEligibilityConversationTest {
    @Test
    void resumesAnAuthorizedClarificationWithoutCarryingTheAthleteAcrossScopes() {
        var events = mock(EventService.class);
        var contests = mock(ContestMapper.class);
        var groups = mock(ContestGroupMapper.class);
        var items = mock(ContestGroupItemMapper.class);
        var documents = mock(EventRegulationDocumentService.class);
        var business = mock(MiniappAiEligibilityBusinessService.class);
        Event event = new Event();
        event.setId(10L);
        event.setName("本市公开赛");
        event.setAuditStatus("approved");
        event.setRegulationFileName("竞赛规程.pdf");
        event.setRegulationObjectKey("event-regulations/10/current.pdf");
        when(events.findById(10L)).thenReturn(event);

        Contest project = new Contest();
        project.setId(20L);
        project.setEventId(10L);
        project.setName("品势");
        when(contests.findByEventId(10L)).thenReturn(List.of(project));
        ContestGroup group = new ContestGroup();
        group.setId(30L);
        group.setEventId(10L);
        group.setContestId(20L);
        group.setName("少年组");
        group.setYears("2012-01-01 至 2015-12-31");
        when(groups.findByEventId(10L)).thenReturn(List.of(group));
        ContestGroupItem item = new ContestGroupItem();
        item.setEventId(10L);
        item.setContestId(20L);
        item.setContestGroupId(30L);
        item.setItemName("初级");
        item.setSignupType("individual");
        item.setGenderScope("male");
        when(items.findByContestGroupIds(List.of(30L))).thenReturn(List.of(item));
        when(documents.load(event)).thenReturn(new Document(10L, EventRegulationDocumentService.versionFor(event),
                event.getRegulationFileName(), null, EventRegulationDocumentService.Status.AVAILABLE,
                List.of(new Block(2, "第 2 页", "项目：品势\n少年组：出生日期在2012年1月1日至2015年12月31日（含首尾）。"))));

        User owner = user(1L, "unit_admin");
        var profile = new Profile(51L, "合成甲", LocalDate.of(2012, 9, 17), "男", null);
        var firstRequest = new Request(List.of(new Subject(null, "合成甲", false)), null, null, null, null, null, null);
        var resumedRequest = new Request(List.of(new Subject(51L, null, false)), 20L, 30L, "初级", "individual", "male", null);
        when(business.assess(event, owner, firstRequest)).thenReturn(new Assessment(Status.NEEDS_INPUT,
                "请补充组别。", List.of(profile), List.of(), List.of()));
        when(business.assess(event, owner, resumedRequest)).thenReturn(new Assessment(Status.VERIFIED,
                "", List.of(profile), List.of(), List.of()));

        var eligibility = new MiniappAiEligibilityService(events, contests, groups, items,
                documents, new MiniappAiRegulationEvidence(), business);
        var eventAnswers = new MiniappAiEventAnswers(mock(MiniappAiPublicEventService.class),
                mock(MiniappAiPrivateEventService.class), events, eligibility);
        var provider = mock(KimiAiClient.class);
        var guidance = mock(MiniappAiGuidanceService.class);
        when(guidance.build(any(), any(), anyString())).thenReturn(new MiniappAiGuidanceService.Guidance(
                "请重新说明要核验的范围。", List.of(), null, true));

        var metrics = new SimpleMeterRegistry();
        try {
            var assistant = new MiniappAiAssistantService(mock(AiAssistantService.class), guidance,
                    mock(MiniappAiRosterService.class), eventAnswers, new MiniappAiConversationStore(),
                    new AiSensitiveDataService(), provider, metrics);

            var first = assistant.chat(request("合成甲能报名吗？", 10L, null), owner);
            assertTrue(first.eligibilityFollowup());
            assertTrue(first.privateContent());
            assertTrue(first.answer().contains("组别"));

            var resumed = assistant.chat(request("少年组", null, first.conversationId()), owner);
            assertEquals(first.conversationId(), resumed.conversationId());
            assertTrue(resumed.privateContent());
            assertFalse(resumed.eligibilityFollowup());
            assertTrue(resumed.answer().contains("第 2 页"));
            assertTrue(resumed.answer().contains("符合规程中的年龄条件"));
            verify(business).assess(event, owner, resumedRequest);

            for (var scope : List.of(new Scope(user(2L, "unit_admin"), 10L),
                    new Scope(user(1L, "athlete"), 10L), new Scope(owner, 11L))) {
                var pending = assistant.chat(request("合成甲能报名吗？", 10L, null), owner);
                assertTrue(pending.eligibilityFollowup());
                clearInvocations(business);

                var answer = assistant.chat(request("少年组", scope.eventId(), pending.conversationId()), scope.user());

                assertFalse(answer.eligibilityFollowup());
                assertFalse(answer.answer().contains("合成甲"));
                verifyNoInteractions(business);
            }
            verifyNoInteractions(provider);
        } finally {
            metrics.close();
        }
    }

    private record Scope(User user, Long eventId) {}

    private static User user(Long id, String userType) {
        User user = new User();
        user.setId(id);
        user.setEnabled(1);
        user.setRole("user");
        user.setUnitId(15L);
        user.setUserType(userType);
        return user;
    }

    private static MiniappAiChatRequest request(String message, Long eventId, String conversationId) {
        MiniappAiChatRequest request = new MiniappAiChatRequest();
        request.setMessage(message);
        request.setEventId(eventId);
        request.setConversationId(conversationId);
        return request;
    }
}
