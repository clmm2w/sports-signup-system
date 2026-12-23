package com.example.signupbackend.service;

import com.example.signupbackend.entity.BadgeTemplateVersion;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.BadgeExportTaskTemplateMapper;
import com.example.signupbackend.mapper.BadgeTemplateMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.multipart.MultipartFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BadgeTemplateServiceTest {
    @Mock
    private BadgeTemplateMapper templateMapper;
    @Mock
    private BadgeExportTaskTemplateMapper taskTemplateMapper;
    @Mock
    private BadgeTemplateStorageService storageService;
    @Mock
    private EventService eventService;
    @Mock
    private MultipartFile file;

    private BadgeTemplateService service;

    @BeforeEach
    void setUp() {
        service = new BadgeTemplateService(templateMapper, taskTemplateMapper, storageService, eventService);
    }

    @Test
    void defaultsPreserveUploadsAndRespectEventRoles() {
        Event event = event();
        event.setRegistrationMode("SPORTS_MEET");
        when(eventService.findById(11L)).thenReturn(event);
        BadgeTemplateVersion custom = new BadgeTemplateVersion();
        custom.setRole("coach");
        when(templateMapper.findCurrentByEvent(11L)).thenReturn(java.util.List.of(custom));

        service.applyDefaults(11L, user(8L, "organizer"));

        var versions = org.mockito.ArgumentCaptor.forClass(BadgeTemplateVersion.class);
        verify(templateMapper, org.mockito.Mockito.times(3)).insertVersion(versions.capture());
        assertEquals(java.util.List.of("athlete", "leader", "staff"),
                versions.getAllValues().stream().map(BadgeTemplateVersion::getRole).toList());
        for (BadgeTemplateVersion version : versions.getAllValues()) {
            assertEquals(64, version.getContentSha256().length());
            org.junit.jupiter.api.Assertions.assertTrue(BadgeTemplateStorageService.isDefault(version.getObjectKey()));
        }
        org.mockito.Mockito.verifyNoInteractions(storageService);
    }

    @Test
    void assignedOrganizerCanReplaceTemplate() {
        Event event = event();
        when(eventService.findById(11L)).thenReturn(event);
        when(storageService.upload(11L, "athlete", file)).thenReturn(stored());
        when(templateMapper.findMaxVersion(11L, "athlete")).thenReturn(2);
        doAnswer(invocation -> {
            BadgeTemplateVersion version = invocation.getArgument(0);
            version.setId(103L);
            return null;
        }).when(templateMapper).insertVersion(any());
        BadgeTemplateVersion current = new BadgeTemplateVersion();
        current.setId(103L);
        current.setVersion(3);
        current.setRole("athlete");
        when(templateMapper.findCurrent(11L, "athlete")).thenReturn(current);

        BadgeTemplateVersion saved = service.upload(11L, "athlete", file, user(8L, "organizer"));

        assertEquals(3, saved.getVersion());
        verify(templateMapper).switchCurrent(11L, "athlete", 103L);
    }

    @Test
    void unrelatedOrganizerCannotManageTemplates() {
        when(eventService.findById(11L)).thenReturn(event());

        assertThrows(SecurityException.class, () -> service.applyDefaults(11L, user(99L, "organizer")));
        assertThrows(
                SecurityException.class,
                () -> service.upload(11L, "athlete", file, user(99L, "organizer"))
        );
    }

    @Test
    void databaseFailureRemovesNewObject() {
        when(eventService.findById(11L)).thenReturn(event());
        when(storageService.upload(11L, "athlete", file)).thenReturn(stored());
        when(templateMapper.findMaxVersion(11L, "athlete")).thenReturn(0);
        doThrow(new IllegalStateException("database unavailable")).when(templateMapper).insertVersion(any());

        assertThrows(
                IllegalStateException.class,
                () -> service.upload(11L, "athlete", file, user(1L, "admin"))
        );

        verify(storageService).deleteQuietly("badge-templates/11/athlete/new.png");
    }

    private Event event() {
        Event event = new Event();
        event.setId(11L);
        event.setCreatorId(7L);
        event.setOrganizerId(8L);
        return event;
    }

    private User user(Long id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setEnabled(1);
        return user;
    }

    private BadgeTemplateStorageService.StoredTemplate stored() {
        return new BadgeTemplateStorageService.StoredTemplate(
                "badge-templates/11/athlete/new.png",
                "athlete.png",
                1000,
                1063,
                1535,
                "a".repeat(64)
        );
    }
}
