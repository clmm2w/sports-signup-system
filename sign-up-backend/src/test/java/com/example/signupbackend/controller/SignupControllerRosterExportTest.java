package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.SignupRosterExportService;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.utils.AuthUserResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupControllerRosterExportTest {
    @Mock
    private SignupService signupService;
    @Mock
    private SignupRosterExportService rosterExportService;
    @Mock
    private EventService eventService;
    @Mock
    private AuthUserResolver authUserResolver;

    @InjectMocks
    private SignupController controller;

    private User unitAdmin;

    @BeforeEach
    void setUp() {
        unitAdmin = new User();
        unitAdmin.setId(9L);
        unitAdmin.setRole("user");
        unitAdmin.setUserType("unit_admin");
        unitAdmin.setUnitId(3L);
        unitAdmin.setEnabled(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending", "approved", "rejected"})
    void exportsRosterForSupportedStatus(String status) {
        mockLogin(unitAdmin);
        when(signupService.getSignupById(12L)).thenReturn(signup(12L, 3L, status));
        when(rosterExportService.generateRoster(12L)).thenReturn(new SignupRosterExportService.ExportFile(
                "docx".getBytes(), "赛事_单位_报名名单.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"));

        ResponseEntity<byte[]> response = controller.exportSignupRoster("Bearer valid", 12L);

        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getHeaders().getFirst("Content-Disposition").contains("filename*=UTF-8''"));
        assertEquals("docx", new String(response.getBody()));
    }

    @Test
    void rejectsUnauthenticatedRequest() {
        ResponseEntity<byte[]> response = controller.exportSignupRoster(null, 12L);

        assertEquals(401, response.getStatusCode().value());
        verify(rosterExportService, never()).generateRoster(12L);
    }

    @Test
    void rejectsOtherUnit() {
        mockLogin(unitAdmin);
        when(signupService.getSignupById(12L)).thenReturn(signup(12L, 88L, "approved"));

        ResponseEntity<byte[]> response = controller.exportSignupRoster("Bearer valid", 12L);

        assertEquals(403, response.getStatusCode().value());
        verify(rosterExportService, never()).generateRoster(12L);
    }

    @Test
    void exportsRosterForSystemAdmin() {
        User admin = new User();
        admin.setId(7L);
        admin.setRole("admin");
        admin.setEnabled(1);
        mockLogin(admin);
        when(signupService.getSignupById(12L)).thenReturn(signup(12L, 3L, "approved"));
        when(rosterExportService.generateRoster(12L)).thenReturn(exportFile());

        ResponseEntity<byte[]> response = controller.exportSignupRoster("Bearer valid", 12L);

        assertEquals(200, response.getStatusCode().value());
    }

    @Test
    void exportsRosterForAssignedOrganizer() {
        User organizer = new User();
        organizer.setId(7L);
        organizer.setRole("organizer");
        organizer.setEnabled(1);
        mockLogin(organizer);
        when(signupService.getSignupById(12L)).thenReturn(signup(12L, 3L, "approved"));
        when(eventService.findById(20L)).thenReturn(event(7L, 2L));
        when(rosterExportService.generateRoster(12L)).thenReturn(exportFile());

        ResponseEntity<byte[]> response = controller.exportSignupRoster("Bearer valid", 12L);

        assertEquals(200, response.getStatusCode().value());
    }

    @Test
    void rejectsOrganizerForOtherEvent() {
        User organizer = new User();
        organizer.setId(7L);
        organizer.setRole("organizer");
        organizer.setEnabled(1);
        mockLogin(organizer);
        when(signupService.getSignupById(12L)).thenReturn(signup(12L, 3L, "approved"));
        when(eventService.findById(20L)).thenReturn(event(8L, 2L));

        ResponseEntity<byte[]> response = controller.exportSignupRoster("Bearer valid", 12L);

        assertEquals(403, response.getStatusCode().value());
        verify(rosterExportService, never()).generateRoster(12L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"draft", "withdrawn"})
    void rejectsSignupThatIsNotExportable(String status) {
        mockLogin(unitAdmin);
        when(signupService.getSignupById(12L)).thenReturn(signup(12L, 3L, status));

        ResponseEntity<byte[]> response = controller.exportSignupRoster("Bearer valid", 12L);

        assertEquals(409, response.getStatusCode().value());
        verify(rosterExportService, never()).generateRoster(12L);
    }

    @Test
    void returnsNotFoundForMissingSignup() {
        mockLogin(unitAdmin);
        when(signupService.getSignupById(404L)).thenReturn(null);

        ResponseEntity<byte[]> response = controller.exportSignupRoster("Bearer valid", 404L);

        assertEquals(404, response.getStatusCode().value());
    }

    private void mockLogin(User user) {
        when(authUserResolver.resolve("Bearer valid")).thenReturn(user);
    }

    private Signup signup(Long id, Long unitId, String status) {
        Signup signup = new Signup();
        signup.setId(id);
        signup.setUnitId(unitId);
        signup.setEventId(20L);
        signup.setStatus(status);
        return signup;
    }

    private Event event(Long organizerId, Long creatorId) {
        Event event = new Event();
        event.setOrganizerId(organizerId);
        event.setCreatorId(creatorId);
        return event;
    }

    private SignupRosterExportService.ExportFile exportFile() {
        return new SignupRosterExportService.ExportFile(
                "docx".getBytes(), "赛事_单位_报名名单.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }
}
