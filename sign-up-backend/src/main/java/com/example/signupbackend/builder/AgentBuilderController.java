package com.example.signupbackend.builder;

import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnProperty(name = "app.ai.builder-v2-enabled", havingValue = "true")
@RequestMapping("/ai/event-builder-v2")
class AgentBuilderController extends BuilderEndpoints {
    private final AgentBuilderService agent;

    AgentBuilderController(EventBuilderService service, AuthUserResolver auth, ObjectMapper json,
                           DraftStore drafts, AgentBuilderService agent, RequestRateLimiter limiter) {
        super(2, agent, service, auth, json, drafts, limiter);
        this.agent = agent;
    }

    boolean modelAvailable() { return agent.available(); }
    boolean modelEnabled() { return true; }
}
