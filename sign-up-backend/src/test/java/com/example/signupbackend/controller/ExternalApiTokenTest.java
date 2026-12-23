package com.example.signupbackend.controller;

import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.SignupService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExternalApiTokenTest {
    @Test void unconfiguredBlankAndIncorrectTokensNeverReachData() {
        var events = new EventController();
        var signups = new SignupController();
        var eventService = mock(EventService.class);
        var signupService = mock(SignupService.class);
        ReflectionTestUtils.setField(events, "eventService", eventService);
        ReflectionTestUtils.setField(signups, "signupService", signupService);
        for (String configured : new String[]{null, "", "  ", "configured-secret"}) {
            ReflectionTestUtils.setField(events, "externalApiToken", configured);
            ReflectionTestUtils.setField(signups, "externalApiToken", configured);
            for (String supplied : new String[]{null, "", "  ", "wrong"}) {
                assertEquals(401, events.getActiveApprovedEventsByOrganizerAccount(supplied, "organizer").getCode());
                assertEquals(401, signups.getBriefInfosByEventId(supplied, 1L).getCode());
            }
        }
        verifyNoInteractions(eventService, signupService);
    }

    @Test void explicitlyConfiguredTokenPreservesExternalIntegration() {
        var events = new EventController();
        var signups = new SignupController();
        var eventService = mock(EventService.class);
        var signupService = mock(SignupService.class);
        ReflectionTestUtils.setField(events, "eventService", eventService);
        ReflectionTestUtils.setField(signups, "signupService", signupService);
        ReflectionTestUtils.setField(events, "externalApiToken", "configured-secret");
        ReflectionTestUtils.setField(signups, "externalApiToken", "configured-secret");
        assertEquals(200, events.getActiveApprovedEventsByOrganizerAccount("configured-secret", "organizer").getCode());
        assertEquals(200, signups.getBriefInfosByEventId("configured-secret", 1L).getCode());
        verify(eventService).findActiveApprovedByOrganizerAccount("organizer");
        verify(signupService).getBriefInfosByEventId(1L);
    }
}
