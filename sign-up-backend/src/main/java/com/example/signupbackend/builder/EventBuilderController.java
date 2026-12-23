package com.example.signupbackend.builder;

import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnProperty(name = "app.ai.builder-enabled", havingValue = "true")
@RequestMapping("/ai/event-builder")
class EventBuilderController extends BuilderEndpoints {
    private final BuilderModel model;

    EventBuilderController(EventBuilderService service, AuthUserResolver auth, ObjectMapper json,
                           DraftStore drafts, BuilderModel model, RequestRateLimiter limiter) {
        super(1, service, service, auth, json, drafts, limiter);
        this.model = model;
    }

    boolean modelAvailable() { return model.available(); }
    boolean modelEnabled() { return model.enabled(); }
}
