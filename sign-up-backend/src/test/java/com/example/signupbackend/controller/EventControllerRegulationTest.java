package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventRegulationStorageService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.OrderBookService;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.JwtUtils;
import com.example.signupbackend.utils.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventControllerRegulationTest {
    @Mock
    private EventService eventService;
    @Mock
    private UserService userService;
    @Mock
    private JwtUtils jwtUtils;
    @Mock
    private AuthUserResolver authUserResolver;
    @Mock
    private OrderBookService orderBookService;
    @Mock
    private EventRegulationStorageService storageService;

    @InjectMocks
    private EventController controller;

    private User admin;

    @BeforeEach
    void setUp() {
        admin = new User();
        admin.setId(1L);
        admin.setRole("admin");
        admin.setEnabled(1);
    }

    @Test
    void createReturnsGeneratedId() {
        Event event = new Event();
        when(authUserResolver.resolve("Bearer admin")).thenReturn(admin);
        when(eventService.createEvent(event)).thenReturn(88L);

        Response<?> response = controller.createEvent(event, "Bearer admin");

        assertEquals(200, response.getCode());
        assertEquals(88L, ((Map<?, ?>) response.getData()).get("id"));
    }

    @Test
    void rejectedOrganizerEventCanBeResubmittedAndIsForcedBackToPending() {
        User organizer = new User();
        organizer.setId(2L);
        organizer.setRole("organizer");
        organizer.setEnabled(1);
        Event existing = event(10L, "rejected", 2L, null);
        Event update = event(10L, "approved", 99L, null);
        when(authUserResolver.resolve("Bearer organizer")).thenReturn(organizer);
        when(eventService.findById(10L)).thenReturn(existing);

        Response<?> response = controller.updateEvent("Bearer organizer", update);

        assertEquals(200, response.getCode());
        verify(eventService).updateEvent(argThat(event ->
                "pending".equals(event.getAuditStatus())
                        && Long.valueOf(2L).equals(event.getOrganizerId())));
    }

    @Test
    void approvedOrganizerEventStillCannotBeEdited() {
        User organizer = new User();
        organizer.setId(2L);
        organizer.setRole("organizer");
        organizer.setEnabled(1);
        Event existing = event(10L, "approved", 2L, null);
        Event update = event(10L, "pending", 2L, null);
        when(authUserResolver.resolve("Bearer organizer")).thenReturn(organizer);
        when(eventService.findById(10L)).thenReturn(existing);

        Response<?> response = controller.updateEvent("Bearer organizer", update);

        assertEquals(403, response.getCode());
        verify(eventService, never()).updateEvent(any());
    }

    @Test
    void replacingRegulationUpdatesMetadataAndDeletesOldObject() {
        Event existing = event(10L, "approved", 2L, "old-key");
        Event updated = event(10L, "approved", 2L, "new-key");
        MockMultipartFile file = new MockMultipartFile(
                "file", "rules.pdf", "application/pdf", "%PDF-test".getBytes());
        when(authUserResolver.resolve("Bearer admin")).thenReturn(admin);
        when(eventService.findById(10L)).thenReturn(existing, updated);
        when(storageService.upload(10L, file))
                .thenReturn(new EventRegulationStorageService.StoredRegulation("new-key", "rules.pdf", file.getSize()));

        Response<Event> response = controller.uploadRegulation("Bearer admin", 10L, file);

        assertEquals(updated, response.getData());
        verify(eventService).updateRegulation(10L, "new-key", "rules.pdf", file.getSize());
        verify(storageService).deleteQuietly("old-key");
    }

    @Test
    void otherOrganizerCannotUpload() {
        User organizer = new User();
        organizer.setId(99L);
        organizer.setRole("organizer");
        organizer.setEnabled(1);
        when(authUserResolver.resolve("Bearer organizer")).thenReturn(organizer);
        when(eventService.findById(10L)).thenReturn(event(10L, "approved", 2L, null));

        assertThrows(SecurityException.class, () -> controller.uploadRegulation(
                "Bearer organizer", 10L,
                new MockMultipartFile("file", "rules.pdf", "application/pdf", "%PDF-test".getBytes())));
        verify(storageService, never()).upload(any(), any());
    }

    @Test
    void approvedRegulationIsPublicButPendingRegulationRequiresOwner() throws Exception {
        Event approved = event(10L, "approved", 2L, "approved-key");
        when(eventService.findById(10L)).thenReturn(approved);
        when(storageService.contentTypeForFileName("rules.pdf")).thenReturn("application/pdf");
        when(storageService.extensionForFileName("rules.pdf")).thenReturn(".pdf");
        MockHttpServletResponse publicResponse = new MockHttpServletResponse();

        controller.previewRegulation(null, 10L, publicResponse);

        assertEquals(200, publicResponse.getStatus());
        verify(storageService).writeTo("approved-key", publicResponse.getOutputStream());

        Event pending = event(11L, "pending", 2L, "pending-key");
        when(eventService.findById(11L)).thenReturn(pending);
        when(authUserResolver.resolve(null)).thenReturn(null);
        MockHttpServletResponse forbiddenResponse = new MockHttpServletResponse();

        controller.previewRegulation(null, 11L, forbiddenResponse);

        assertEquals(403, forbiddenResponse.getStatus());
        verify(storageService, never()).writeTo("pending-key", forbiddenResponse.getOutputStream());
    }

    @Test
    void wordRegulationUsesWordResponseMetadata() throws Exception {
        Event approved = event(12L, "approved", 2L, "word-key");
        approved.setRegulationFileName("rules.docx");
        when(eventService.findById(12L)).thenReturn(approved);
        when(storageService.contentTypeForFileName("rules.docx"))
                .thenReturn("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        when(storageService.extensionForFileName("rules.docx")).thenReturn(".docx");
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.previewRegulation(null, 12L, response);

        assertEquals("application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                response.getContentType());
        verify(storageService).writeTo("word-key", response.getOutputStream());
    }

    private Event event(Long id, String auditStatus, Long organizerId, String objectKey) {
        Event event = new Event();
        event.setId(id);
        event.setAuditStatus(auditStatus);
        event.setOrganizerId(organizerId);
        event.setRegulationObjectKey(objectKey);
        event.setRegulationFileName("rules.pdf");
        event.setRegulationFileSize(12L);
        return event;
    }
}
