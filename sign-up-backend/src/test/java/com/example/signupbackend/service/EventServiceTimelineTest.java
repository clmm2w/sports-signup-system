package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.service.impl.EventServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventServiceTimelineTest {
    @Mock
    private EventMapper eventMapper;
    @Mock
    private UserService userService;
    @Mock
    private EventRegulationStorageService storageService;

    @InjectMocks
    private EventServiceImpl eventService;

    @Test
    void createDerivesEventDateFromExactGameStart() {
        Event event = validEvent();
        event.setDate(LocalDate.of(2030, 1, 1));

        eventService.createEvent(event);

        assertEquals(LocalDate.of(2030, 6, 20), event.getDate());
        verify(eventMapper).insert(event);
    }

    @Test
    void createRejectsOverlappingSignupAndGameTimeline() {
        Event event = validEvent();
        event.setSignupEnd(event.getGameStart());

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> eventService.createEvent(event));

        assertEquals("报名结束时间必须早于比赛开始时间", error.getMessage());
        verify(eventMapper, never()).insert(event);
    }

    @Test
    void approvalRevalidatesStoredTimelineAndDoesNotMutateInvalidEvent() {
        Event event = validEvent();
        event.setGameEnd(event.getGameStart());
        when(eventMapper.findById(7L)).thenReturn(event);

        assertThrows(
                IllegalArgumentException.class,
                () -> eventService.updateAuditStatus(7L, "approved", null, 1L));

        verify(eventMapper, never()).updateAuditStatus(7L, "approved", null, 1L);
    }

    private Event validEvent() {
        Event event = new Event();
        event.setSignupStart(LocalDateTime.of(2030, 6, 1, 9, 0));
        event.setSignupEnd(LocalDateTime.of(2030, 6, 10, 18, 0));
        event.setGameStart(LocalDateTime.of(2030, 6, 20, 8, 30));
        event.setGameEnd(LocalDateTime.of(2030, 6, 21, 17, 45));
        return event;
    }
}
