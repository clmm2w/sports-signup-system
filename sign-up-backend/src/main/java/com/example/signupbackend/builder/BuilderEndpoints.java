package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.SignupConflictException;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.RequestRateLimiter;
import com.example.signupbackend.utils.Response;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

interface BuilderWorkflow {
    View analyze(long owner, MultipartFile file, String message, BuilderProgress step);
    View turn(long owner, String id, Request request, BuilderProgress step);
    View recheck(long owner, String id, int revision, BuilderProgress step);
}

@RequiredArgsConstructor
@Slf4j
abstract class BuilderEndpoints {
    private final int version;
    private final BuilderWorkflow workflow;
    private final EventBuilderService service;
    private final AuthUserResolver auth;
    private final ObjectMapper json;
    private final DraftStore drafts;
    abstract boolean modelAvailable();
    abstract boolean modelEnabled();

    private long ownerOf(UUID id) {
        long owner = manager().getId();
        drafts.requireVersion(owner, id.toString(), version);
        return owner;
    }

    private final Semaphore slots = new Semaphore(6);
    private final ConcurrentMap<Long, Job> active = new ConcurrentHashMap<>();
    private final RequestRateLimiter rateLimiter;

    private record Job(UUID id, CompletableFuture<Void> stopped) {}

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Response<?>> invalidRequest() {
        return ResponseEntity.badRequest().body(Response.error(400,"请求格式有误，请刷新草稿后重试。"));
    }

    private User manager() {
        User u = auth.resolve(null);
        if (u == null || !Integer.valueOf(1).equals(u.getEnabled()) ||
                !("admin".equals(u.getRole()) || "organizer".equals(u.getRole())))
            throw new SecurityException("仅管理员和编排员可使用赛事搭建助手");
        return u;
    }

    @GetMapping
    Response<?> list() {
        return Response.success(Map.of("drafts", drafts.list(manager().getId(), version), "model", modelAvailable(), "modelEnabled", modelEnabled()));
    }

    @GetMapping("/{id}")
    Response<View> load(@PathVariable UUID id) {
        return Response.success(service.load(ownerOf(id), id.toString()));
    }

    @GetMapping("/{id}/source")
    ResponseEntity<byte[]> source(@PathVariable UUID id) {
        var file = drafts.source(ownerOf(id), id.toString());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.name(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(file.bytes());
    }

    @DeleteMapping("/{id}")
    Response<?> delete(@PathVariable UUID id, @RequestParam int revision) {
        drafts.delete(ownerOf(id), id.toString(), revision);
        return Response.success();
    }

    @GetMapping("/manual/{eventId}")
    Response<List<String>> manual(@PathVariable long eventId) {
        var user = manager();
        return Response.success(drafts.manual(user.getId(), "admin".equals(user.getRole()), eventId));
    }

    @PostMapping("/analyze")
    void analyze(@RequestParam MultipartFile file, @RequestParam(defaultValue = "") String message,
                 @RequestParam UUID job, HttpServletResponse response) {
        long owner = manager().getId();
        stream(owner, job, true, response, progress -> workflow.analyze(owner, file, message, progress));
    }

    @PostMapping("/{id}/turn")
    void turn(@PathVariable UUID id, @RequestBody Request body, @RequestParam UUID job, HttpServletResponse response) {
        long owner = ownerOf(id);
        boolean needsModel = !body.undo() && (body.edits() == null || body.edits().isEmpty());
        stream(owner, job, needsModel, response, progress -> workflow.turn(owner, id.toString(), body, progress));
    }

    record Recheck(int revision) {}

    @PostMapping("/{id}/recheck")
    void recheck(@PathVariable UUID id, @RequestBody Recheck body, @RequestParam UUID job, HttpServletResponse response) {
        long owner = ownerOf(id);
        stream(owner, job, true, response, progress -> workflow.recheck(owner,id.toString(),body.revision(),progress));
    }

    @PostMapping("/{id}/commit")
    void commit(@PathVariable UUID id, @RequestBody EventPlanWriter.Confirmation body, HttpServletResponse response) {
        User user = manager();
        drafts.requireVersion(user.getId(), id.toString(), version);
        stream(user.getId(), null, false, response, progress -> service.commit(user, id.toString(), body, progress));
    }

    @PostMapping("/stop/{job}")
    Response<?> stop(@PathVariable UUID job) {
        Job current = active.get(manager().getId());
        if (current != null && job.equals(current.id())) current.stopped().complete(null);
        return Response.success();
    }

    private void stream(long owner, UUID jobId, boolean expensive, HttpServletResponse response,
                        Function<BuilderProgress, View> action) {
        if (!rateLimiter.tryAcquire("event-builder:" + owner, 24, Duration.ofMinutes(1)))
            throw new IllegalArgumentException("操作过于频繁，请一分钟后再试");
        Job job = new Job(jobId, new CompletableFuture<>());
        // Confirmation has its own transaction and idempotency check. It never waits for Kimi.
        if (jobId != null && active.putIfAbsent(owner, job) != null)
            throw new IllegalArgumentException("当前账号已有任务在处理，请等它结束或先停止该任务。");
        boolean acquired = false;
        try {
            response.setContentType("text/event-stream;charset=UTF-8");
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Accel-Buffering", "no");
            if (expensive) {
                acquired = slots.tryAcquire();
                if (!acquired) throw new IllegalArgumentException("当前任务较多，请稍后重试");
            }
            var result = action.apply(BuilderProgress.watching(job.stopped(), message -> emit(response, "meta", message)));
            emit(response, "done", result);
        } catch (CancellationException stopped) {
            // Draft writes only happen after the last cancellable step.
        } catch (SecurityException | IllegalArgumentException | SignupConflictException e) {
            emit(response, "error", e.getMessage());
        } catch (DuplicateKeyException duplicate) {
            emit(response, "error", "已存在相同配置的赛事，请刷新赛事列表");
        } catch (RuntimeException error) {
            Throwable cause = org.springframework.core.NestedExceptionUtils.getMostSpecificCause(error);
            log.error("Event builder failed for owner {} ({}, {})", owner, cause.getClass().getSimpleName(),
                    Arrays.stream(error.getStackTrace()).filter(frame -> frame.getClassName().startsWith("com.example.signupbackend.builder"))
                            .findFirst().orElse(null));
            emit(response, "error", "任务未完成，请重新打开草稿核对状态后重试。");
        } finally {
            if (jobId != null) active.remove(owner, job);
            if (acquired) slots.release();
        }
    }

    private void emit(HttpServletResponse response, String type, Object data) {
        try {
            String frame = "event: " + type + "\ndata: " + json.writeValueAsString(data) + "\n\n";
            response.getOutputStream().write(frame.getBytes(StandardCharsets.UTF_8));
            response.flushBuffer();
        } catch (IOException closed) {
            throw new CancellationException();
        }
    }
}
