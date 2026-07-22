package com.example.signupbackend.config;

import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupDetail;
import com.example.signupbackend.entity.SignupSubmissionRequest;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SignupDraftSafetyAdviceTest {

    @Test
    void blocksEmptyDraftWhenExistingSignupContainsDetails() {
        SignupMapper signupMapper = mock(SignupMapper.class);
        SignupDetailMapper detailMapper = mock(SignupDetailMapper.class);
        Signup existingSignup = new Signup();
        existingSignup.setId(64L);
        when(signupMapper.findByEventIdAndUnitId(11L, 75L)).thenReturn(existingSignup);
        when(detailMapper.findBySignupId(64L)).thenReturn(List.of(new SignupDetail()));

        SignupDraftSafetyAdvice advice = new SignupDraftSafetyAdvice(signupMapper, detailMapper);
        SignupSubmissionRequest request = requestWithItems(List.of());

        assertThrows(IllegalArgumentException.class,
                () -> advice.afterBodyRead(request, draftHttpInput(), null, null, null));
    }

    @Test
    void allowsDraftWhenItContainsACompleteItem() {
        SignupMapper signupMapper = mock(SignupMapper.class);
        SignupDetailMapper detailMapper = mock(SignupDetailMapper.class);
        SignupDraftSafetyAdvice advice = new SignupDraftSafetyAdvice(signupMapper, detailMapper);

        SignupSubmissionRequest.Item item = new SignupSubmissionRequest.Item();
        item.setContestGroupId(1L);
        item.setItem("个人竞技");
        item.setAthleteIds(List.of(10L));

        assertDoesNotThrow(() -> advice.afterBodyRead(
                requestWithItems(List.of(item)), draftHttpInput(), null, null, null));
    }

    private SignupSubmissionRequest requestWithItems(List<SignupSubmissionRequest.Item> items) {
        SignupSubmissionRequest request = new SignupSubmissionRequest();
        request.setEventId(11L);
        request.setUnitId(75L);
        request.setItems(items);
        return request;
    }

    private ServletServerHttpRequest draftHttpInput() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/signup/draft");
        return new ServletServerHttpRequest(request);
    }
}
