package com.example.signupbackend.service;

import com.example.signupbackend.entity.AiChatRequest;
import com.example.signupbackend.entity.AiKnowledge;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.AiChatLogMapper;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.List;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AiAssistantStreamTest {
    private final AiKnowledgeService knowledge = mock(AiKnowledgeService.class);
    private final AiBusinessContextService context = mock(AiBusinessContextService.class);
    private final KimiAiClient provider = mock(KimiAiClient.class);
    private AiAssistantService service;
    private MockMvc mvc;

    @BeforeEach void setup() {
        service = new AiAssistantService(knowledge, context, new AiSensitiveDataService(), provider,
                mock(AiChatLogMapper.class), new RequestRateLimiter(), 12, 100, true, 90000, 1);
        mvc = MockMvcBuilders.standaloneSetup(new StreamEndpoint(service))
                .defaultResponseCharacterEncoding(java.nio.charset.StandardCharsets.UTF_8).build();
    }

    @AfterEach void stopWorker() { service.shutdown(); }

    @Test void knowledgeFailureSendsSafeErrorAndFinishesInsteadOfTimingOut() throws Exception {
        when(knowledge.findRelevant(anyString(), anyString(), anyInt()))
                .thenThrow(new DataAccessResourceFailureException("private database details"));
        assertCompletedError();
        verifyNoInteractions(context, provider);
    }

    @Test void contextFailureSendsSafeErrorAndFinishesInsteadOfTimingOut() throws Exception {
        when(knowledge.findRelevant(anyString(), anyString(), anyInt())).thenReturn(List.of());
        when(context.build(any(), any())).thenThrow(new DataAccessResourceFailureException("private database details"));
        assertCompletedError();
        verifyNoInteractions(provider);
    }

    @Test void normalKnowledgeAnswerStillFinishesWithDone() throws Exception {
        var item = new AiKnowledge(); item.setContent("已核对的操作说明");
        when(knowledge.findRelevant(anyString(), anyString(), anyInt()))
                .thenReturn(List.of(new AiKnowledgeService.KnowledgeMatch(item, 20)));
        when(context.build(any(), any())).thenReturn(new AiBusinessContextService.BusinessContext("", "", List.of(), null, null));
        MvcResult result = start();
        mvc.perform(asyncDispatch(result)).andExpect(status().isOk())
                .andExpect(content().string(containsString("event:done")))
                .andExpect(content().string(not(containsString("event:error"))));
        verify(provider).isConfigured();
        verifyNoMoreInteractions(provider);
    }

    private void assertCompletedError() throws Exception {
        MvcResult result = start();
        mvc.perform(asyncDispatch(result)).andExpect(status().isOk())
                .andExpect(content().string(containsString("event:error")))
                .andExpect(content().string(containsString("助手暂时不可用")))
                .andExpect(content().string(not(containsString("private database details"))));
    }

    private MvcResult start() throws Exception {
        MvcResult result = mvc.perform(get("/review/stream"))
                .andExpect(request().asyncStarted()).andReturn();
        result.getAsyncResult(2000); // The production timeout is 90 seconds; failure must finish promptly.
        return result;
    }

    @RestController
    static class StreamEndpoint {
        private final AiAssistantService service;
        StreamEndpoint(AiAssistantService service) { this.service = service; }
        @GetMapping(value = "/review/stream", produces = "text/event-stream")
        public SseEmitter stream() {
            var request = new AiChatRequest(); request.setMessage("如何使用系统");
            var user = new User(); user.setId(9001L); user.setEnabled(1); user.setRole("user");
            return service.stream(request, user);
        }
    }
}
