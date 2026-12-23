package com.example.signupbackend.service;

import com.example.signupbackend.entity.BadgeDownloadVO;
import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeExportSnapshot;
import com.example.signupbackend.entity.BadgeExportTask;
import com.example.signupbackend.entity.BadgeExportTaskVO;
import com.example.signupbackend.entity.BadgeTemplateRef;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.BadgeExportTaskMapper;
import com.example.signupbackend.mapper.BadgeExportTaskTemplateMapper;
import com.example.signupbackend.service.impl.BadgeExportServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

@Service
public class BadgeExportTaskService {
    private static final Logger log = LoggerFactory.getLogger(BadgeExportTaskService.class);
    private static final Duration FILE_RETENTION = Duration.ofHours(24);
    private static final Duration DOWNLOAD_VALIDITY = Duration.ofMinutes(5);

    private final BadgeExportTaskMapper taskMapper;
    private final BadgeExportTaskTemplateMapper taskTemplateMapper;
    private final BadgeExportServiceImpl badgeExportService;
    private final BadgeExportStorageService storageService;
    private final EventService eventService;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .findAndRegisterModules()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final ExecutorService worker;
    private final Set<String> scheduledTaskIds = ConcurrentHashMap.newKeySet();

    public BadgeExportTaskService(BadgeExportTaskMapper taskMapper,
                                  BadgeExportServiceImpl badgeExportService,
                                  BadgeExportStorageService storageService,
                                  EventService eventService) {
        this(taskMapper, null, badgeExportService, storageService, eventService, 1);
    }

    @Autowired
    public BadgeExportTaskService(BadgeExportTaskMapper taskMapper,
                                  BadgeExportTaskTemplateMapper taskTemplateMapper,
                                  BadgeExportServiceImpl badgeExportService,
                                  BadgeExportStorageService storageService,
                                  EventService eventService,
                                  @Value("${app.badge.task-workers:2}") int workerCount) {
        this.taskMapper = taskMapper;
        this.taskTemplateMapper = taskTemplateMapper;
        this.badgeExportService = badgeExportService;
        this.storageService = storageService;
        this.eventService = eventService;
        int poolSize = Math.max(1, Math.min(workerCount, 2));
        AtomicInteger workerSequence = new AtomicInteger();
        this.worker = Executors.newFixedThreadPool(poolSize, runnable -> {
            Thread thread = new Thread(
                    runnable,
                    "badge-export-worker-" + workerSequence.incrementAndGet()
            );
            thread.setDaemon(true);
            return thread;
        });
    }

    @Transactional(noRollbackFor = DuplicateKeyException.class)
    public BadgeExportTaskVO create(BadgeExportRequest request, User currentUser) {
        requireEnabledUser(currentUser);
        BadgeExportSnapshot snapshot = badgeExportService.prepareSnapshot(request, currentUser);
        BadgeExportTask reusable = taskMapper.findReusable(currentUser.getId(), request.getEventId(), snapshot.getContentHash());
        if (reusable != null) {
            return toVO(reusable);
        }

        String activeKey = sha256(currentUser.getId() + ":" + request.getEventId() + ":" + snapshot.getContentHash());
        BadgeExportTask active = taskMapper.findActive(activeKey);
        if (active != null) {
            return toVO(active);
        }

        BadgeExportTask task = new BadgeExportTask();
        task.setId(UUID.randomUUID().toString());
        task.setEventId(request.getEventId());
        task.setCreatorUserId(currentUser.getId());
        task.setRequestJson(writeJson(request));
        task.setSnapshotJson(writeJson(snapshot));
        task.setContentHash(snapshot.getContentHash());
        task.setActiveKey(activeKey);
        task.setStatus("queued");
        task.setStage("queued");
        task.setProgress(0);
        task.setTotalBadges(snapshot.getPeople().size());
        task.setCompletedBadges(0);
        task.setSkippedPhotoCount(0);
        task.setFileName(badgeExportService.fileName(snapshot));
        try {
            taskMapper.insert(task);
            if (taskTemplateMapper != null && snapshot.getTemplates() != null) {
                for (BadgeTemplateRef template : snapshot.getTemplates().values()) {
                    taskTemplateMapper.insert(task.getId(), template.versionId());
                }
            }
        } catch (DuplicateKeyException e) {
            BadgeExportTask existing = taskMapper.findActive(activeKey);
            if (existing != null) {
                return toVO(existing);
            }
            throw e;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    enqueue(task.getId());
                }
            });
        } else {
            enqueue(task.getId());
        }
        return toVO(taskMapper.findById(task.getId()));
    }

    public BadgeExportTaskVO find(String taskId, User currentUser) {
        return toVO(requireAccessibleTask(taskId, currentUser));
    }

    public List<BadgeExportTaskVO> findRecent(Long eventId, User currentUser) {
        requireEnabledUser(currentUser);
        return taskMapper.findRecent(currentUser.getId(), eventId, 10).stream().map(this::toVO).toList();
    }

    public BadgeDownloadVO createDownload(String taskId, User currentUser) {
        BadgeExportTask task = requireDownloadableTask(taskId, currentUser);
        BadgeExportStorageService.SignedDownload signed = storageService.createDownloadUrl(
                task.getObjectKey(), DOWNLOAD_VALIDITY);
        return new BadgeDownloadVO(signed.url(), signed.expiresAt());
    }

    public void streamDownload(String taskId, User currentUser, OutputStream output) throws IOException {
        streamDownload(taskId, currentUser, output, ignored -> { });
    }

    public void streamDownload(String taskId, User currentUser, OutputStream output,
                               Consumer<String> setFileName) throws IOException {
        BadgeExportTask task = requireDownloadableTask(taskId, currentUser);
        setFileName.accept(firstNonBlank(task.getFileName(), "badges.zip"));
        storageService.writeDownload(task.getObjectKey(), output);
    }

    private BadgeExportTask requireDownloadableTask(String taskId, User currentUser) {
        BadgeExportTask task = requireAccessibleTask(taskId, currentUser);
        if (!"succeeded".equals(task.getStatus()) || task.getObjectKey() == null) {
            throw new IllegalStateException("名牌文件尚未生成完成");
        }
        if (task.getExpiresAt() == null || !task.getExpiresAt().isAfter(LocalDateTime.now())) {
            storageService.deleteQuietly(task.getObjectKey());
            taskMapper.markExpired(task.getId());
            throw new IllegalStateException("名牌文件已过期，请重新导出");
        }
        if (task.getSnapshotJson() != null) {
            try {
                BadgeExportSnapshot snapshot = objectMapper.readValue(task.getSnapshotJson(), BadgeExportSnapshot.class);
                badgeExportService.requireCurrentEventStaffRoster(snapshot, currentUser);
                badgeExportService.requireCurrentSignupRevisions(snapshot);
            } catch (com.fasterxml.jackson.core.JsonProcessingException invalidSnapshot) {
                throw new IllegalStateException("无法确认名牌名单版本，请重新导出");
            }
        }
        return task;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverTasks() {
        taskMapper.requeueRunning();
        dispatchQueued();
    }

    @Scheduled(fixedDelay = 5000)
    public void dispatchQueued() {
        for (BadgeExportTask task : taskMapper.findQueued(50)) {
            enqueue(task.getId());
        }
    }

    @Scheduled(fixedDelay = 3600000)
    public void cleanExpired() {
        for (BadgeExportTask task : taskMapper.findExpired(100)) {
            storageService.deleteQuietly(task.getObjectKey());
            taskMapper.markExpired(task.getId());
        }
        taskMapper.deleteOld();
    }

    private void enqueue(String taskId) {
        if (!scheduledTaskIds.add(taskId)) {
            return;
        }
        worker.submit(() -> {
            try {
                runTask(taskId);
            } finally {
                scheduledTaskIds.remove(taskId);
            }
        });
    }

    private void runTask(String taskId) {
        if (taskMapper.markRunning(taskId) != 1) {
            return;
        }
        BadgeExportTask task = taskMapper.findById(taskId);
        long started = System.nanoTime();
        Path archive = null;
        try {
            BadgeExportSnapshot snapshot = objectMapper.readValue(task.getSnapshotJson(), BadgeExportSnapshot.class);
            archive = Files.createTempFile("badge-export-" + taskId + "-", ".zip");
            AtomicInteger lastProgress = new AtomicInteger(2);
            AtomicInteger skippedPhotos = new AtomicInteger();
            BadgeExportServiceImpl.ArchiveResult result;
            try (BufferedOutputStream output = new BufferedOutputStream(Files.newOutputStream(archive), 1024 * 1024)) {
                result = badgeExportService.writeArchive(snapshot, output, progress -> {
                    int previous = lastProgress.get();
                    if (progress <= previous || !lastProgress.compareAndSet(previous, progress)) {
                        return;
                    }
                    String stage = progress < 35 ? "downloading_photos" : "rendering";
                    int completed = progress < 35 ? 0 : Math.min(task.getTotalBadges(),
                            (int) Math.round((progress - 35) * task.getTotalBadges() / 55.0));
                    taskMapper.updateProgress(taskId, stage, progress, completed, skippedPhotos.get());
                });
            }
            skippedPhotos.set(result.skippedPhotoCount());
            taskMapper.updateProgress(taskId, "uploading", 94, result.badgeCount(), result.skippedPhotoCount());
            BadgeExportStorageService.StoredExport stored = storageService.upload(
                    task.getEventId(), taskId, task.getFileName(), archive);
            LocalDateTime expiresAt = LocalDateTime.now().plus(FILE_RETENTION);
            taskMapper.markSucceeded(taskId, stored.objectKey(), stored.fileSize(), expiresAt, result.skippedPhotoCount());
            log.info("Badge export completed task={} event={} badges={} skippedPhotos={} bytes={} elapsedMs={}",
                    taskId, task.getEventId(), result.badgeCount(), result.skippedPhotoCount(), stored.fileSize(), elapsedMillis(started));
        } catch (Exception e) {
            String message = truncate(firstNonBlank(e.getMessage(), "生成名牌失败"), 500);
            taskMapper.markFailed(taskId, message);
            log.error("Badge export failed task={} event={} elapsedMs={}", taskId, task.getEventId(), elapsedMillis(started), e);
        } finally {
            if (archive != null) {
                try {
                    Files.deleteIfExists(archive);
                } catch (Exception ignored) {
                }
            }
        }
    }

    private BadgeExportTask requireAccessibleTask(String taskId, User currentUser) {
        requireEnabledUser(currentUser);
        BadgeExportTask task = taskMapper.findById(taskId);
        if (task == null) {
            throw new IllegalArgumentException("名牌导出任务不存在");
        }
        if (Objects.equals(task.getCreatorUserId(), currentUser.getId()) || "admin".equals(currentUser.getRole())) {
            return task;
        }
        if ("organizer".equals(currentUser.getRole())) {
            Event event = eventService.findById(task.getEventId());
            if (event != null && (Objects.equals(event.getOrganizerId(), currentUser.getId())
                    || Objects.equals(event.getCreatorId(), currentUser.getId()))) {
                return task;
            }
        }
        throw new SecurityException("无权访问该名牌导出任务");
    }

    private void requireEnabledUser(User user) {
        if (user == null || user.getId() == null || user.getEnabled() == null || user.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
    }

    private BadgeExportTaskVO toVO(BadgeExportTask task) {
        BadgeExportTaskVO vo = new BadgeExportTaskVO();
        vo.setId(task.getId());
        vo.setEventId(task.getEventId());
        vo.setStatus(task.getStatus());
        vo.setStage(task.getStage());
        vo.setProgress(task.getProgress());
        vo.setTotalBadges(task.getTotalBadges());
        vo.setCompletedBadges(task.getCompletedBadges());
        vo.setSkippedPhotoCount(task.getSkippedPhotoCount());
        vo.setFileName(task.getFileName());
        vo.setFileSize(task.getFileSize());
        vo.setErrorMessage(task.getErrorMessage());
        vo.setExpiresAt(task.getExpiresAt());
        vo.setCreatedAt(task.getCreatedAt());
        vo.setCompletedAt(task.getCompletedAt());
        return vo;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("保存名牌导出任务失败", e);
        }
    }

    private String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("计算导出任务标识失败", e);
        }
    }

    private long elapsedMillis(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }

    private String firstNonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    @PreDestroy
    void shutdown() {
        worker.shutdownNow();
    }
}
