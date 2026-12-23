package com.example.signupbackend.service;

import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeExportSnapshot;
import com.example.signupbackend.entity.BadgeExportTask;
import com.example.signupbackend.entity.BadgePerson;
import com.example.signupbackend.entity.BadgeTemplateRef;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.BadgeExportTaskMapper;
import com.example.signupbackend.mapper.BadgeExportTaskTemplateMapper;
import com.example.signupbackend.service.impl.BadgeExportServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BadgeExportTaskServiceTest {
    @Mock
    private BadgeExportTaskMapper taskMapper;
    @Mock
    private BadgeExportTaskTemplateMapper taskTemplateMapper;
    @Mock
    private BadgeExportServiceImpl badgeExportService;
    @Mock
    private BadgeExportStorageService storageService;
    @Mock
    private EventService eventService;

    private BadgeExportTaskService service;

    @BeforeEach
    void setUp() {
        service = new BadgeExportTaskService(
                taskMapper,
                taskTemplateMapper,
                badgeExportService,
                storageService,
                eventService,
                1
        );
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    @Test
    void createReusesSuccessfulTaskWithTheSameContentHash() {
        BadgeExportRequest request = request();
        BadgeExportSnapshot snapshot = snapshot();
        BadgeExportTask cached = task("cached", 1L, "succeeded");
        cached.setContentHash(snapshot.getContentHash());
        cached.setExpiresAt(LocalDateTime.now().plusHours(1));
        when(badgeExportService.prepareSnapshot(request, user(1L, "admin"))).thenReturn(snapshot);
        when(taskMapper.findReusable(1L, 11L, snapshot.getContentHash())).thenReturn(cached);

        assertEquals("cached", service.create(request, user(1L, "admin")).getId());

        verify(taskMapper, never()).insert(any());
    }

    @Test
    void applicationRecoveryRequeuesInterruptedTasks() {
        when(taskMapper.findQueued(50)).thenReturn(List.of());

        service.recoverTasks();

        verify(taskMapper).requeueRunning();
        verify(taskMapper).findQueued(50);
    }

    @Test
    void anotherUserCannotReadSomeoneElsesTask() {
        when(taskMapper.findById("private-task")).thenReturn(task("private-task", 1L, "running"));

        assertThrows(SecurityException.class,
                () -> service.find("private-task", user(2L, "user")));
    }

    @Test
    void streamsOnlyAnAccessibleUnexpiredBadgeArchive() throws Exception {
        BadgeExportTask archive = task("private-file", 1L, "succeeded");
        archive.setObjectKey("badge-exports/11/private-file.zip");
        archive.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        archive.setFileName("测试赛事_裁判长_名牌.zip");
        when(taskMapper.findById(archive.getId())).thenReturn(archive);
        var output = new ByteArrayOutputStream();
        var fileName = new AtomicReference<String>();

        assertThrows(SecurityException.class,
                () -> service.streamDownload(archive.getId(), user(2L, "user"), output, fileName::set));
        verify(storageService, never()).writeDownload(anyString(), any());
        service.streamDownload(archive.getId(), user(1L, "user"), output, fileName::set);
        assertEquals(archive.getFileName(), fileName.get());
        verify(storageService).writeDownload(archive.getObjectKey(), output);
    }

    @Test
    void staleStaffArchiveCannotBeSignedOrStreamed() throws Exception {
        BadgeExportSnapshot snapshot = snapshot();
        snapshot.setEventStaffRoleId(89L);
        snapshot.setEventStaffRosterHash("c".repeat(64));
        BadgeExportTask archive = task("stale-file", 1L, "succeeded");
        archive.setObjectKey("badge-exports/11/stale-file.zip");
        archive.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        archive.setSnapshotJson(new ObjectMapper().findAndRegisterModules().writeValueAsString(snapshot));
        when(taskMapper.findById(archive.getId())).thenReturn(archive);
        User admin = user(1L, "admin");
        doThrow(new IllegalStateException("主办方人员名单已更新，请重新生成名牌"))
                .when(badgeExportService).requireCurrentEventStaffRoster(any(BadgeExportSnapshot.class), eq(admin));

        assertThrows(IllegalStateException.class, () -> service.createDownload(archive.getId(), admin));
        assertThrows(IllegalStateException.class,
                () -> service.streamDownload(archive.getId(), admin, new ByteArrayOutputStream()));
        verify(storageService, never()).createDownloadUrl(anyString(), any());
        verify(storageService, never()).writeDownload(anyString(), any());
    }

    @Test
    void cleanupDeletesExpiredObjectAndOldTaskRecords() {
        BadgeExportTask expired = task("expired", 1L, "succeeded");
        expired.setObjectKey("badge-exports/11/expired.zip");
        when(taskMapper.findExpired(100)).thenReturn(List.of(expired));

        service.cleanExpired();

        verify(storageService).deleteQuietly("badge-exports/11/expired.zip");
        verify(taskMapper).markExpired("expired");
        verify(taskMapper).deleteOld();
    }

    @Test
    void ossFailureMarksTaskFailedInsteadOfLeavingItRunning() throws Exception {
        BadgeExportTask task = task("upload-failure", 1L, "queued");
        task.setSnapshotJson(new ObjectMapper().findAndRegisterModules().writeValueAsString(snapshot()));
        task.setFileName("测试赛事_名牌.zip");
        task.setTotalBadges(1);
        when(taskMapper.markRunning(task.getId())).thenReturn(1);
        when(taskMapper.findById(task.getId())).thenReturn(task);
        doAnswer(invocation -> {
            OutputStream output = invocation.getArgument(1);
            output.write(new byte[]{1, 2, 3});
            IntConsumer progress = invocation.getArgument(2);
            progress.accept(90);
            return new BadgeExportServiceImpl.ArchiveResult(1, 0);
        }).when(badgeExportService).writeArchive(any(), any(OutputStream.class), any(IntConsumer.class));
        when(storageService.upload(eq(11L), eq(task.getId()), eq(task.getFileName()), any()))
                .thenThrow(new IllegalStateException("OSS 上传失败"));

        ReflectionTestUtils.invokeMethod(service, "runTask", task.getId());

        verify(taskMapper).markFailed(eq(task.getId()), contains("OSS 上传失败"));
        verify(taskMapper, never()).markSucceeded(anyString(), anyString(), anyLong(), any(), anyInt());
    }

    private BadgeExportRequest request() {
        BadgeExportRequest request = new BadgeExportRequest();
        request.setEventId(11L);
        request.setSignupIds(List.of());
        return request;
    }

    private BadgeExportSnapshot snapshot() {
        Event event = new Event();
        event.setId(11L);
        event.setName("测试赛事");
        BadgePerson person = new BadgePerson(
                "athlete", "张三", "一队", "45KG", null, 61L,
                "athlete-758", "https://events.example.test/badge-verify?token=test");
        return new BadgeExportSnapshot(
                event,
                List.of(person),
                Map.of("athlete", new BadgeTemplateRef(
                        101L,
                        "athlete",
                        "badge-templates/11/athlete/101.png",
                        "b".repeat(64)
                )),
                "a".repeat(64)
        );
    }

    private BadgeExportTask task(String id, Long creatorId, String status) {
        BadgeExportTask task = new BadgeExportTask();
        task.setId(id);
        task.setEventId(11L);
        task.setCreatorUserId(creatorId);
        task.setStatus(status);
        task.setStage(status);
        task.setProgress("succeeded".equals(status) ? 100 : 10);
        task.setTotalBadges(1);
        task.setCompletedBadges(0);
        task.setSkippedPhotoCount(0);
        task.setCreatedAt(LocalDateTime.now());
        return task;
    }

    private User user(Long id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setEnabled(1);
        return user;
    }
}
