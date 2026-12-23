package com.example.signupbackend.builder;

import com.example.signupbackend.service.KimiAiClient;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.extension.AfterTestExecutionCallback;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.opentest4j.TestAbortedException;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static org.mockito.Mockito.*;

/** Explicit opt-in for pre-reviewed synthetic fixtures. Do not inherit the application's provider settings. */
abstract class LiveBuilderFixture extends BuilderDatabaseFixture {
    static final boolean LIVE = Boolean.getBoolean("builder.samples.live");
    @MockitoSpyBean KimiAiClient modelClient;
    @Autowired MeterRegistry metrics;
    final List<Long> times = new ArrayList<>();
    long pauseTime;
    String sample;

    @RegisterExtension
    final AfterTestExecutionCallback pipeline = context -> {
        if (!LIVE || sample == null || context.getExecutionException().orElse(null) instanceof TestAbortedException) return;
        var error = context.getExecutionException();
        var report = Files.createDirectories(Path.of("target","builder-live","pipeline"));
        Files.writeString(report.resolve(sample+".json"),json.writeValueAsString(Map.of(
                "sample",sample,"passed",error.isEmpty(),"calls",times.size(),
                "failureType",error.map(e -> e.getClass().getSimpleName()).orElse(""))));
    };

    private static long nextRequest;

    // Test labels describe an expected scope and number. The runtime ID also binds the exact source.
    static String questionType(String id) {
        return id.replaceFirst("^((?:speed|quota:[0-9]+):)[0-9a-f]{16}:(\\d+)$","$1$2");
    }

    private record Usage(long reports, long input, long cached, long output) {
        Usage since(Usage before) {
            return new Usage(reports-before.reports, input-before.input, cached-before.cached, output-before.output);
        }
    }

    private Usage usage(String operation) {
        return new Usage((long) metrics.counter("ai.builder.usage.reports","operation",operation).count(),
                tokens(operation,"input"),tokens(operation,"cached"),tokens(operation,"output"));
    }

    private long tokens(String operation, String type) {
        return (long) metrics.counter("ai.builder.tokens","operation",operation,"type",type).count();
    }

    @DynamicPropertySource
    static void enableSampleGeneration(DynamicPropertyRegistry registry) {
        if (!LIVE) return;
        String key = System.getenv("BUILDER_KIMI_TEST_KEY");
        if (key == null || key.isBlank()) throw new IllegalArgumentException("请为真实复测设置 BUILDER_KIMI_TEST_KEY");
        registry.add("app.ai.api-key", () -> key);
        registry.add("app.ai.model", () -> "kimi-k2.6");
        registry.add("app.ai.base-url", () -> "https://api.moonshot.cn/v1");
        registry.add("app.ai.builder-model-enabled", () -> true);
    }

    // Space requests so a batch does not exhaust a small provider quota.
    private static synchronized void pace() throws InterruptedException {
        long wait = nextRequest - System.nanoTime();
        if (nextRequest != 0 && wait > 0) TimeUnit.NANOSECONDS.sleep(wait);
        nextRequest = System.nanoTime() + TimeUnit.SECONDS.toNanos(22);
    }

    /** One byte per reserved call across all JVMs and test batches, including failed attempts. */
    static synchronized void reserveCall(Path ledger, int maxCalls) throws IOException {
        try (var file = FileChannel.open(ledger, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = file.lock()) {
            long used = file.size();
            if (used >= maxCalls) throw new IllegalStateException("本轮模型调用额度已用完");
            file.position(used);
            if (file.write(ByteBuffer.wrap(new byte[]{'+'})) != 1) throw new IOException("未能登记模型请求");
            file.force(true);
        }
    }


    void selectSample(String id) {
        sample = id;
        var only = System.getProperty("builder.samples.only", "");
        Assumptions.assumeTrue(only.isEmpty() || Arrays.asList(only.split(",")).contains(id));
    }

    long elapsed(long start, long previousPause) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start - (pauseTime - previousPause));
    }

    @BeforeEach
    void timeModelCalls() {
        if (!LIVE) return;
        Answer<String> timed = invocation -> {
            long waiting = System.nanoTime();
            pace();
            long start = System.nanoTime();
            pauseTime += start - waiting;
            String operation = "builderJson".equals(invocation.getMethod().getName()) ? "turn" : "extract";
            var before = usage(operation);
            String status = "error";
            try {
                String ledger = System.getProperty("builder.samples.budgetFile");
                String limit = System.getProperty("builder.samples.maxCalls");
                if (ledger != null || limit != null) {
                    if (ledger == null || limit == null) throw new IllegalStateException("请同时指定计数文件和请求上限");
                    reserveCall(Path.of(ledger), Integer.parseInt(limit));
                }
                String result = (String) invocation.callRealMethod();
                String folder = System.getProperty("builder.samples.capture");
                if (folder != null) Files.writeString(Files.createDirectories(Path.of(folder))
                        .resolve(sample+"-"+times.size()+".json"), result);
                status = "ok";
                return result;
            } catch (KimiAiClient.AiProviderException rejected) {
                status = rejected.getCode();
                throw rejected;
            } finally {
                times.add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
                var delta = usage(operation).since(before);
                var call = Map.of("sample", sample, "call", times.size(), "operation", operation, "status", status,
                        "ms", times.get(times.size()-1), "usage", delta);
                Files.writeString(Files.createDirectories(Path.of("target","builder-live","calls"))
                        .resolve(sample+"-"+times.size()+".json"),json.writeValueAsString(call));
                System.out.printf("Model %s #%d %d ms %s %s%n",sample,times.size(),times.get(times.size()-1),status,delta);
            }
        };
        doAnswer(timed).when(modelClient).builderPlanJson(anyString(),anyString(),anyLong(),any());
        doAnswer(timed).when(modelClient).builderJson(anyString(),anyString(),anyLong(),any());
    }

    boolean modelAnswered(BuilderDraft.Turn turn) {
        return turn.origin() == BuilderDraft.Origin.KIMI;
    }

    void recordProposal(BuilderDraft.View initial) throws Exception {
        Path report = Files.createDirectories(Path.of("target", "builder-live"));
        Files.writeString(report.resolve(sample+"-initial.json"), json.writeValueAsString(Map.of(
                "plan", initial.plan(), "check", initial.check(), "manual", initial.manual(), "sources",initial.sources(),
                "suggestions",initial.suggestions(), "analysisMode",initial.analysisMode(), "modelMs",times, "coverage",initial.coverage(),
                "steps",initial.history().get(initial.history().size()-1).steps())));
    }
}
