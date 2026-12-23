package com.example.signupbackend.controller;

import com.example.signupbackend.service.SignupIntentionService;
import com.example.signupbackend.utils.AuthUserResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class SignupIntentionControllerTest {
    @Mock
    private SignupIntentionService intentionService;
    @Mock
    private AuthUserResolver authUserResolver;
    @InjectMocks
    private SignupIntentionController controller;

    @Test
    void pausedEndpointsRejectNewIntentionsAndAuditsBeforeWriting() {
        assertEquals(410, controller.create("Bearer token", null).getCode());
        assertEquals(410, controller.audit("Bearer token", 42L, null).getCode());
        verifyNoInteractions(intentionService, authUserResolver);
    }
}
