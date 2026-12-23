package com.example.signupbackend.config;

import com.example.signupbackend.controller.AiAssistantController;
import com.example.signupbackend.entity.MiniappAiAnswer;
import com.example.signupbackend.service.AiAssistantService;
import com.example.signupbackend.service.AiKnowledgeService;
import com.example.signupbackend.service.MiniappAiAssistantService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.RequestRateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MiniappAiEndpointContractTest {
    @Test
    void servesTheVersionedPublicEndpointAnonymouslyAndRecordsDegradedAnswersSeparately() throws Exception {
        var registry = new SimpleMeterRegistry();
        var assistant = mock(MiniappAiAssistantService.class);
        when(assistant.publicChat(any())).thenReturn(new MiniappAiAnswer("暂时无法读取赛果", List.of(), null,
                null, null, List.of(), false, null, List.of(), false, false, null, true));
        var controller = new AiAssistantController(mock(AiAssistantService.class), assistant,
                mock(AiKnowledgeService.class), mock(AuthUserResolver.class), new RequestRateLimiter());
        var mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiResponseMetricsAdvice(registry))
                .addFilters(new MiniappAiRequestMetricsFilter(registry), new JwtAuthenticationFilter())
                .build();

        mvc.perform(post("/api/ai/miniapp/public-chat").contextPath("/api")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"查看公开成绩\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Miniapp-Ai-Version", "2"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.upstreamUnavailable").value(true));
        mvc.perform(post("/api/ai/miniapp/chat").contextPath("/api")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"查看本单位名单\"}"))
                .andExpect(status().isUnauthorized());

        assertEquals(1, registry.get("ai.miniapp.responses").tags("entry", "public",
                "outcome", "upstream_unavailable").counter().count());
        assertEquals(1, registry.get("ai.miniapp.http.duration").tags("entry", "public", "status", "200").timer().count());
        assertEquals(1, registry.get("ai.miniapp.http.duration").tags("entry", "authenticated", "status", "401").timer().count());
    }
}
