package com.example.signupbackend.controller;

import com.example.signupbackend.entity.BatchAuditRequest;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.SignupRosterExportService;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupControllerBatchAuditTest {
    @Mock
    private SignupService signupService;
    @Mock
    private SignupRosterExportService signupRosterExportService;
    @Mock
    private EventService eventService;
    @Mock
    private AuthUserResolver authUserResolver;
    @InjectMocks
    private SignupController controller;

    @Test
    void adminCanApproveAnyBatch() {
        User admin = user(1L, "admin");
        when(authUserResolver.resolve("Bearer valid")).thenReturn(admin);

        Response<?> response = controller.approveBatch("Bearer valid", List.of(10L, 11L));

        assertEquals(200, response.getCode());
        verify(signupService).approveBatch(List.of(10L, 11L), 1L);
        verify(signupService, never()).getSignupById(10L);
    }

    @Test
    void organizerCanRejectBatchForOwnedEvents() {
        User organizer = user(7L, "organizer");
        when(authUserResolver.resolve("Bearer valid")).thenReturn(organizer);
        when(signupService.getSignupById(10L)).thenReturn(signup(10L, 20L));
        when(signupService.getSignupById(11L)).thenReturn(signup(11L, 21L));
        when(eventService.findById(20L)).thenReturn(event(7L, null));
        when(eventService.findById(21L)).thenReturn(event(null, 7L));
        BatchAuditRequest request = new BatchAuditRequest();
        request.setIds(List.of(10L, 11L));
        request.setReason("资料需要修正");

        Response<?> response = controller.rejectBatch("Bearer valid", request);

        assertEquals(200, response.getCode());
        verify(signupService).rejectBatch(List.of(10L, 11L), "资料需要修正", 7L);
    }

    @Test
    void organizerCannotApproveBatchContainingAnotherEvent() {
        User organizer = user(7L, "organizer");
        when(authUserResolver.resolve("Bearer valid")).thenReturn(organizer);
        when(signupService.getSignupById(10L)).thenReturn(signup(10L, 20L));
        when(signupService.getSignupById(11L)).thenReturn(signup(11L, 21L));
        when(eventService.findById(20L)).thenReturn(event(7L, null));
        when(eventService.findById(21L)).thenReturn(event(99L, null));

        Response<?> response = controller.approveBatch("Bearer valid", List.of(10L, 11L));

        assertEquals(403, response.getCode());
        verify(signupService, never()).approveBatch(List.of(10L, 11L), 7L);
    }

    @Test
    void organizerCannotAuditOneSignupForAnotherEvent() {
        User organizer = user(7L, "organizer");
        when(authUserResolver.resolve("Bearer valid")).thenReturn(organizer);
        when(signupService.getSignupById(10L)).thenReturn(signup(10L, 20L));
        when(eventService.findById(20L)).thenReturn(event(99L, null));

        Response<?> response = controller.auditSignup(
                "Bearer valid",
                10L,
                java.util.Map.of("status", "approved")
        );

        assertEquals(403, response.getCode());
        verify(signupService, never()).auditStatus(10L, "approved", null, 7L);
    }

    private User user(Long id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setEnabled(1);
        return user;
    }

    private Signup signup(Long id, Long eventId) {
        Signup signup = new Signup();
        signup.setId(id);
        signup.setEventId(eventId);
        return signup;
    }

    private Event event(Long organizerId, Long creatorId) {
        Event event = new Event();
        event.setOrganizerId(organizerId);
        event.setCreatorId(creatorId);
        return event;
    }
}
