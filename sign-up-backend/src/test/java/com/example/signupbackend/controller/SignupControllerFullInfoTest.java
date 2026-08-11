package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.SignupFullInfoVO;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupControllerFullInfoTest {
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
    void adminCanReadOneSignupWithoutLoadingAllEventSignups() {
        mockLogin(user(1L, "admin", null));
        SignupFullInfoVO info = signupInfo(12L, 20L, 3L);
        when(signupService.getFullInfoBySignupId(12L)).thenReturn(info);

        Response<SignupFullInfoVO> response = controller.getFullInfoBySignupId("Bearer valid", 12L);

        assertEquals(200, response.getCode());
        assertSame(info, response.getData());
        verify(eventService, never()).findById(20L);
    }

    @Test
    void unitAdminCanReadOnlyOwnUnitSignup() {
        mockLogin(user(2L, "user", 3L));
        SignupFullInfoVO info = signupInfo(12L, 20L, 3L);
        when(signupService.getFullInfoBySignupId(12L)).thenReturn(info);

        Response<SignupFullInfoVO> response = controller.getFullInfoBySignupId("Bearer valid", 12L);

        assertEquals(200, response.getCode());
        assertSame(info, response.getData());
    }

    @Test
    void organizerCanReadSignupForOwnedEvent() {
        mockLogin(user(7L, "organizer", null));
        SignupFullInfoVO info = signupInfo(12L, 20L, 3L);
        Event event = new Event();
        event.setOrganizerId(7L);
        when(signupService.getFullInfoBySignupId(12L)).thenReturn(info);
        when(eventService.findById(20L)).thenReturn(event);

        Response<SignupFullInfoVO> response = controller.getFullInfoBySignupId("Bearer valid", 12L);

        assertEquals(200, response.getCode());
        assertSame(info, response.getData());
    }

    @Test
    void rejectsUnitAdminForAnotherUnit() {
        mockLogin(user(2L, "user", 99L));
        when(signupService.getFullInfoBySignupId(12L)).thenReturn(signupInfo(12L, 20L, 3L));

        Response<SignupFullInfoVO> response = controller.getFullInfoBySignupId("Bearer valid", 12L);

        assertEquals(403, response.getCode());
    }

    @Test
    void rejectsUnauthenticatedRequestBeforeLoadingSignup() {
        Response<SignupFullInfoVO> response = controller.getFullInfoBySignupId(null, 12L);

        assertEquals(401, response.getCode());
        verify(signupService, never()).getFullInfoBySignupId(12L);
    }

    @Test
    void returnsNotFoundWhenSignupDoesNotExist() {
        mockLogin(user(1L, "admin", null));
        when(signupService.getFullInfoBySignupId(404L)).thenReturn(null);

        Response<SignupFullInfoVO> response = controller.getFullInfoBySignupId("Bearer valid", 404L);

        assertEquals(404, response.getCode());
    }

    private void mockLogin(User user) {
        when(authUserResolver.resolve("Bearer valid")).thenReturn(user);
    }

    private User user(Long id, String role, Long unitId) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setUnitId(unitId);
        user.setEnabled(1);
        if ("user".equals(role)) {
            user.setUserType("unit_admin");
        }
        return user;
    }

    private SignupFullInfoVO signupInfo(Long id, Long eventId, Long unitId) {
        SignupFullInfoVO info = new SignupFullInfoVO();
        info.setId(id);
        info.setEventId(eventId);
        info.setUnitId(unitId);
        return info;
    }
}
