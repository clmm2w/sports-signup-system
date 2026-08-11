package com.example.signupbackend.service;

import com.example.signupbackend.entity.AiChatRequest;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiBusinessContextServiceTest {
    @Test
    void reportsApprovedSignupAsEditableButRequiringAnotherAudit() {
        EventService eventService = mock(EventService.class);
        SignupMapper signupMapper = mock(SignupMapper.class);
        EventUnitParticipationMapper participationMapper = mock(EventUnitParticipationMapper.class);
        AiBusinessContextService service =
                new AiBusinessContextService(eventService, signupMapper, participationMapper);

        Event event = openEvent();
        when(eventService.findById(9L)).thenReturn(event);
        Signup signup = new Signup();
        signup.setId(3L);
        signup.setEventId(9L);
        signup.setUnitId(8L);
        signup.setStatus("approved");
        when(signupMapper.findByEventIdAndUnitId(9L, 8L)).thenReturn(signup);

        AiBusinessContextService.BusinessContext context =
                service.build(request(9L), unitAdmin());

        assertTrue(context.promptText().contains("当前报名是否可修改：是"));
        assertTrue(context.deterministicSummary().contains("重新提交后会回到待审核状态"));
        assertTrue(context.actions().stream().anyMatch(action ->
                "/events/9".equals(action.getRoute())
                        && "1".equals(action.getQuery().get("resubmitSignup"))));
    }

    @Test
    void doesNotTrustClientToSelectAnotherUnit() {
        EventService eventService = mock(EventService.class);
        SignupMapper signupMapper = mock(SignupMapper.class);
        EventUnitParticipationMapper participationMapper = mock(EventUnitParticipationMapper.class);
        AiBusinessContextService service =
                new AiBusinessContextService(eventService, signupMapper, participationMapper);
        when(eventService.findById(9L)).thenReturn(openEvent());

        service.build(request(9L), unitAdmin());

        org.mockito.Mockito.verify(signupMapper).findByEventIdAndUnitId(9L, 8L);
    }

    private Event openEvent() {
        Event event = new Event();
        event.setId(9L);
        event.setName("测试赛事");
        event.setAuditStatus("approved");
        event.setSignupStart(LocalDateTime.now().minusDays(1));
        event.setSignupEnd(LocalDateTime.now().plusDays(1));
        return event;
    }

    private User unitAdmin() {
        User user = new User();
        user.setId(2L);
        user.setRole("user");
        user.setUserType("unit_admin");
        user.setUnitId(8L);
        user.setEnabled(1);
        return user;
    }

    private AiChatRequest request(Long eventId) {
        AiChatRequest request = new AiChatRequest();
        request.setMessage("还能修改报名吗");
        request.setCurrentPath("/events/" + eventId);
        request.setEventId(eventId);
        return request;
    }
}
