package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupIntentionMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.impl.EventUnitParticipationServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventUnitParticipationServiceImplTest {
    @Mock
    private EventUnitParticipationMapper participationMapper;
    @Mock
    private EventMapper eventMapper;
    @Mock
    private UnitMapper unitMapper;
    @Mock
    private SignupIntentionMapper intentionMapper;
    @Mock
    private SignupMapper signupMapper;
    @Mock
    private UserUnitBindingMapper bindingMapper;

    @InjectMocks
    private EventUnitParticipationServiceImpl service;

    @Test
    void unitCanCancelBeforeDeadlineWithoutTypingReasonAndHistoryIsKept() {
        EventUnitParticipation participation = participation();
        Event event = event(LocalDateTime.now().plusDays(1));
        User unitAdmin = user(8L, "user", "unit_admin", 3L);
        when(participationMapper.findById(6L)).thenReturn(participation);
        when(eventMapper.findById(5L)).thenReturn(event);
        when(intentionMapper.countEffectiveByEventAndUnit(5L, 3L)).thenReturn(0);
        when(signupMapper.findByEventIdAndUnitId(5L, 3L)).thenReturn(null);

        service.cancel(6L, " ", unitAdmin);

        verify(participationMapper).updateCancelled(argThat(item ->
                "cancelled".equals(item.getStatus())
                        && "单位主动取消参赛".equals(item.getCancelReason())
                        && Long.valueOf(8L).equals(item.getCancelledBy())));
    }

    @Test
    void unitCannotCancelAfterSignupDeadline() {
        EventUnitParticipation participation = participation();
        User unitAdmin = user(8L, "user", "unit_admin", 3L);
        when(participationMapper.findById(6L)).thenReturn(participation);
        when(eventMapper.findById(5L)).thenReturn(event(LocalDateTime.now().minusMinutes(1)));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.cancel(6L, null, unitAdmin));

        assertEquals("报名已结束，单位不能再取消参赛，请联系赛事管理方", error.getMessage());
        verify(participationMapper, never()).updateCancelled(participation);
    }

    @Test
    void organizerMustProvideReasonAndOwnTheEvent() {
        EventUnitParticipation participation = participation();
        Event event = event(LocalDateTime.now().minusDays(1));
        event.setOrganizerId(9L);
        User organizer = user(9L, "organizer", null, null);
        when(participationMapper.findById(6L)).thenReturn(participation);
        when(eventMapper.findById(5L)).thenReturn(event);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.cancel(6L, " ", organizer));

        assertEquals("后台取消参赛必须填写原因", error.getMessage());
        verify(participationMapper, never()).updateCancelled(participation);
    }

    @Test
    void pendingFormalSignupBlocksCancellation() {
        EventUnitParticipation participation = participation();
        Event event = event(LocalDateTime.now().plusDays(1));
        User unitAdmin = user(8L, "user", "unit_admin", 3L);
        Signup signup = new Signup();
        signup.setStatus("pending");
        when(participationMapper.findById(6L)).thenReturn(participation);
        when(eventMapper.findById(5L)).thenReturn(event);
        when(intentionMapper.countEffectiveByEventAndUnit(5L, 3L)).thenReturn(0);
        when(signupMapper.findByEventIdAndUnitId(5L, 3L)).thenReturn(signup);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.cancel(6L, null, unitAdmin));

        assertEquals("该赛事存在待审核或已通过的正式报名，请先处理报名后再取消参赛", error.getMessage());
        verify(participationMapper, never()).updateCancelled(participation);
    }

    private EventUnitParticipation participation() {
        EventUnitParticipation participation = new EventUnitParticipation();
        participation.setId(6L);
        participation.setEventId(5L);
        participation.setUnitId(3L);
        participation.setStatus("confirmed");
        return participation;
    }

    private Event event(LocalDateTime signupEnd) {
        Event event = new Event();
        event.setId(5L);
        event.setSignupEnd(signupEnd);
        return event;
    }

    private User user(Long id, String role, String userType, Long unitId) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setUserType(userType);
        user.setUnitId(unitId);
        user.setEnabled(1);
        return user;
    }
}
