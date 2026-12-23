package com.example.signupbackend.builder;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.ObjectMapper;

import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BuilderCapacityTest {
    private final EventBuilderService service = mock(EventBuilderService.class);
    private final AuthUserResolver auth = mock(AuthUserResolver.class);
    private final ThreadLocal<Long> caller = ThreadLocal.withInitial(() -> 1L);
    private final EventBuilderController controller = new EventBuilderController(
            service, auth, new ObjectMapper(), mock(DraftStore.class), null, new RequestRateLimiter());

    BuilderCapacityTest() {
        when(auth.resolve(null)).thenAnswer(call -> {
            var identity = new User();
            identity.setId(caller.get());
            identity.setRole("organizer");
            identity.setEnabled(1);
            return identity;
        });
    }

    private MockHttpServletResponse analyze(UUID job) {
        var response = new MockHttpServletResponse();
        controller.analyze(new MockMultipartFile("file",new byte[]{1}),"", job, response);
        return response;
    }

    @Test
    void sixDifferentAccountsCanWorkAndOnlyTheirOwnMatchingJobCanBeStopped() throws Exception {
        var pool = Executors.newFixedThreadPool(6);
        var busy = new CountDownLatch(6);
        var stops = new ConcurrentHashMap<Long,CompletableFuture<Void>>();
        var release = new CompletableFuture<Void>();
        var id = UUID.randomUUID();
        when(service.analyze(anyLong(),any(),anyString(),any())).thenAnswer(call -> {
            BuilderProgress progress = call.getArgument(3);
            var step = progress.andThen(title -> {});
            step.accept("读取");
            stops.put(call.getArgument(0), step.stopped());
            busy.countDown();
            CompletableFuture.anyOf(release, step.stopped()).get(10, TimeUnit.SECONDS);
            step.accept("保存");
            return null;
        });
        try {
            var requests = new ArrayList<Future<MockHttpServletResponse>>();
            for (long owner = 1; owner <= 6; owner++) {
                long current = owner;
                requests.add(pool.submit(() -> {
                    caller.set(current);
                    return analyze(id);
                }));
            }
            assertTrue(busy.await(5,TimeUnit.SECONDS));
            assertThrows(IllegalArgumentException.class, () -> analyze(UUID.randomUUID()));
            assertThrows(IllegalArgumentException.class, () -> analyze(id));
            controller.stop(UUID.randomUUID());
            caller.set(7L);
            controller.stop(id);
            assertTrue(stops.values().stream().noneMatch(Future::isDone));
            assertTrue(analyze(id).getContentAsString().contains("当前任务较多"));
            var manual = new MockHttpServletResponse();
            controller.turn(id, new BuilderDraft.Request(1,"",List.of(),true),id,manual);
            assertTrue(manual.getContentAsString().contains("event: done"));
            var commit = new MockHttpServletResponse();
            controller.commit(id,new EventPlanWriter.Confirmation(1,true,true,null),commit);
            assertTrue(commit.getContentAsString().contains("event: done"));
            caller.set(1L);
            controller.stop(id);
            var cancelled = requests.get(0).get(2,TimeUnit.SECONDS);
            assertTrue(stops.get(1L).isDone());
            assertFalse(cancelled.getContentAsString().contains("保存"));
            assertFalse(cancelled.getContentAsString().contains("event: done"));
            release.complete(null);
            for (int i=1; i<6; i++)
                assertTrue(requests.get(i).get(2,TimeUnit.SECONDS).getContentAsString().contains("保存"));
            assertTrue(analyze(id).getContentAsString().contains("event: done"));
        } finally {
            release.complete(null);
            pool.shutdownNow();
        }
    }

    @Test
    void rejectedInputReleasesCapacityAndRequestBudgetIsPerAccount() throws Exception {
        when(service.analyze(anyLong(),any(),anyString(),any())).thenThrow(new IllegalArgumentException("上传无效"));
        var id = UUID.randomUUID();
        for (int i=0; i<24; i++) assertTrue(analyze(id).getContentAsString().contains("上传无效"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> analyze(id)).getMessage().contains("过于频繁"));
        caller.set(2L);
        assertTrue(analyze(id).getContentAsString().contains("上传无效"));
    }
}
