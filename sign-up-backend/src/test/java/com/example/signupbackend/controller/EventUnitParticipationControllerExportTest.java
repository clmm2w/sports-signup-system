package com.example.signupbackend.controller;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventUnitParticipationService;
import com.example.signupbackend.service.IncompleteSignupUnitExportService;
import com.example.signupbackend.utils.AuthUserResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class EventUnitParticipationControllerExportTest {
    @Mock
    private EventUnitParticipationService participationService;
    @Mock
    private AuthUserResolver authUserResolver;
    @Mock
    private IncompleteSignupUnitExportService exportService;

    @InjectMocks
    private EventUnitParticipationController controller;

    @Test
    void exportsWordDocumentWithUtf8Filename() {
        User admin = admin();
        when(authUserResolver.resolve("Bearer valid")).thenReturn(admin);
        when(exportService.generate(8L, admin)).thenReturn(new IncompleteSignupUnitExportService.ExportFile(
                "docx".getBytes(),
                "测试赛事_未完成报名单位名单.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        ));

        ResponseEntity<byte[]> response = controller.exportIncompleteSignupUnits("Bearer valid", 8L);

        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getHeaders().getFirst("Content-Disposition").contains("filename*=UTF-8''"));
        assertEquals("docx", new String(response.getBody()));
    }

    @Test
    void rejectsUnauthenticatedRequest() {
        ResponseEntity<byte[]> response = controller.exportIncompleteSignupUnits(null, 8L);

        assertEquals(401, response.getStatusCode().value());
        verify(exportService, never()).generate(8L, null);
    }

    @Test
    void returnsForbiddenWhenOrganizerDoesNotManageEvent() {
        User admin = admin();
        when(authUserResolver.resolve("Bearer valid")).thenReturn(admin);
        when(exportService.generate(8L, admin)).thenThrow(new SecurityException("无权导出"));

        ResponseEntity<byte[]> response = controller.exportIncompleteSignupUnits("Bearer valid", 8L);

        assertEquals(403, response.getStatusCode().value());
        assertEquals("无权导出", new String(response.getBody()));
    }

    private User admin() {
        User user = new User();
        user.setId(1L);
        user.setRole("admin");
        user.setEnabled(1);
        return user;
    }
}
