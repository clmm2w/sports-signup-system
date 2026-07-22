package com.example.signupbackend.config;

import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupSubmissionRequest;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupMapper;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Type;
import java.util.List;

@RestControllerAdvice
public class SignupDraftSafetyAdvice extends RequestBodyAdviceAdapter {

    private final SignupMapper signupMapper;
    private final SignupDetailMapper signupDetailMapper;

    public SignupDraftSafetyAdvice(SignupMapper signupMapper, SignupDetailMapper signupDetailMapper) {
        this.signupMapper = signupMapper;
        this.signupDetailMapper = signupDetailMapper;
    }

    @Override
    public boolean supports(MethodParameter methodParameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return SignupSubmissionRequest.class.isAssignableFrom(methodParameter.getParameterType());
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        if (!(body instanceof SignupSubmissionRequest request)
                || !(inputMessage instanceof ServletServerHttpRequest servletRequest)
                || !servletRequest.getServletRequest().getRequestURI().endsWith("/signup/draft")) {
            return body;
        }

        List<SignupSubmissionRequest.Item> items = request.getItems();
        if (items != null && items.stream().anyMatch(this::isCompleteSignupItem)) {
            return body;
        }
        if (request.getEventId() == null || request.getUnitId() == null) {
            return body;
        }

        Signup existingSignup = signupMapper.findByEventIdAndUnitId(request.getEventId(), request.getUnitId());
        if (existingSignup != null
                && !signupDetailMapper.findBySignupId(existingSignup.getId()).isEmpty()) {
            throw new IllegalArgumentException("原报名包含项目，不能用空草稿覆盖，请刷新后重试");
        }
        return body;
    }

    private boolean isCompleteSignupItem(SignupSubmissionRequest.Item item) {
        return item != null
                && item.getContestGroupId() != null
                && item.getItem() != null
                && !item.getItem().trim().isEmpty()
                && item.getAthleteIds() != null
                && item.getAthleteIds().stream().anyMatch(id -> id != null);
    }
}
