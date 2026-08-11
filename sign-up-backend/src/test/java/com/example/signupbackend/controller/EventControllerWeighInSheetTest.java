package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.WeighInSheetExportService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventControllerWeighInSheetTest {
    @Mock
    private EventService eventService;

    @Mock
    private AuthUserResolver authUserResolver;

    @Mock
    private RequestRateLimiter requestRateLimiter;

    @Mock
    private WeighInSheetExportService weighInSheetExportService;

    @InjectMocks
    private EventController controller;

    private User admin;
    private Event event;

    @BeforeEach
    void setUp() {
        admin = user(1L, "admin");
        event = new Event();
        event.setId(20L);
        event.setName("测试赛事");
    }

    @Test
    void adminCanExportWorkbookWithDownloadHeaders() {
        byte[] content = {1, 2, 3};
        when(authUserResolver.resolve("Bearer admin")).thenReturn(admin);
        when(eventService.findById(20L)).thenReturn(event);
        when(requestRateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).thenReturn(true);
        when(weighInSheetExportService.generate(20L)).thenReturn(
                new WeighInSheetExportService.ExportFile(
                        content,
                        "测试赛事_称重表.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                )
        );

        ResponseEntity<byte[]> response = controller.exportWeighInSheet("Bearer admin", 20L);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(content.length, response.getHeaders().getContentLength());
        assertEquals(content, response.getBody());
        assertTrue(response.getHeaders().getFirst("Content-Disposition").contains("UTF-8''"));
    }

    @Test
    void otherOrganizerCannotExportEvent() {
        User organizer = user(9L, "organizer");
        event.setOrganizerId(2L);
        when(authUserResolver.resolve("Bearer organizer")).thenReturn(organizer);
        when(eventService.findById(20L)).thenReturn(event);

        ResponseEntity<byte[]> response = controller.exportWeighInSheet("Bearer organizer", 20L);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals("无权操作该赛事", new String(response.getBody(), StandardCharsets.UTF_8));
        verify(weighInSheetExportService, never()).generate(any());
    }

    @Test
    void invalidGenderReturnsConflict() {
        when(authUserResolver.resolve("Bearer admin")).thenReturn(admin);
        when(eventService.findById(20L)).thenReturn(event);
        when(requestRateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).thenReturn(true);
        when(weighInSheetExportService.generate(20L))
                .thenThrow(new WeighInSheetExportService.InvalidDataException("性别未填写"));

        ResponseEntity<byte[]> response = controller.exportWeighInSheet("Bearer admin", 20L);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("性别未填写", new String(response.getBody(), StandardCharsets.UTF_8));
    }

    @Test
    void noEligibleAthletesReturnsNotFound() {
        when(authUserResolver.resolve("Bearer admin")).thenReturn(admin);
        when(eventService.findById(20L)).thenReturn(event);
        when(requestRateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).thenReturn(true);
        when(weighInSheetExportService.generate(20L))
                .thenThrow(new IllegalArgumentException("该赛事暂无可导出的称重运动员"));

        ResponseEntity<byte[]> response = controller.exportWeighInSheet("Bearer admin", 20L);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals("该赛事暂无可导出的称重运动员",
                new String(response.getBody(), StandardCharsets.UTF_8));
    }

    private User user(Long id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setEnabled(1);
        return user;
    }
}
