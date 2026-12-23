package com.example.signupbackend.config;

import com.example.signupbackend.utils.Response;
import com.example.signupbackend.service.SmsServiceException;
import com.example.signupbackend.service.SignupConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.dao.DuplicateKeyException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    public Response<?> handleIllegalArgumentException(IllegalArgumentException e) {
        return Response.error(400, e.getMessage());
    }

    @ExceptionHandler(SecurityException.class)
    public Response<?> handleSecurityException(SecurityException e) {
        return Response.error(403, e.getMessage());
    }

    @ExceptionHandler(SignupConflictException.class)
    public Response<?> handleSignupConflict(SignupConflictException e) {
        return Response.error(409, e.getMessage());
    }

    @ExceptionHandler(SmsServiceException.class)
    public Response<?> handleSmsServiceException(SmsServiceException e) {
        log.warn("短信服务调用失败: {}", e.getMessage());
        return Response.error(503, e.getMessage());
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public Response<?> handleDuplicateKeyException(DuplicateKeyException e) {
        String message = e.getMostSpecificCause() == null ? "" : e.getMostSpecificCause().getMessage();
        if (message.contains("uk_signup_event_unit")) {
            return Response.error(409, "该单位已提交过该赛事报名，请刷新后修改原报名");
        }
        if (message.contains("uk_si_active")) {
            return Response.error(409, "该运动员已存在有效报名意向，请勿重复提交");
        }
        if (message.contains("uk_unit_name")) {
            return Response.error(409, "该单位名称已存在，请直接申请加入或更换名称");
        }
        return Response.error(409, "数据已被其他操作更新，请刷新后重试");
    }

    @ExceptionHandler(Exception.class)
    public Response<?> handleException(Exception e) {
        log.error("Unhandled API exception", e);
        return Response.error(e.getMessage());
    }
}
