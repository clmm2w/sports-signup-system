package com.example.signupbackend.service;

import com.example.signupbackend.entity.SmsVerificationCode;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.SmsVerificationCodeMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;

class SmsVerificationServiceTest {
    private SmsVerificationCodeMapper codeMapper;
    private UserMapper userMapper;
    private SmsSender smsSender;
    private RequestRateLimiter rateLimiter;
    private SmsVerificationService service;

    @BeforeEach
    void setUp() {
        codeMapper = mock(SmsVerificationCodeMapper.class);
        userMapper = mock(UserMapper.class);
        smsSender = mock(SmsSender.class);
        rateLimiter = mock(RequestRateLimiter.class);
        service = new SmsVerificationService(
                codeMapper,
                userMapper,
                smsSender,
                rateLimiter,
                "test-code-secret",
                300,
                60,
                5,
                5,
                20);

        when(rateLimiter.tryAcquire(any(), anyInt(), any())).thenReturn(true);
        when(codeMapper.findLatestCreatedAtByPhone(any())).thenReturn(null);
        when(codeMapper.countCreatedSince(any(), any())).thenReturn(0);
        when(userMapper.findByPhone(any())).thenReturn(null);
        when(userMapper.findByUsername(any())).thenReturn(null);
        when(codeMapper.markSent(any())).thenReturn(1);
        when(codeMapper.markUsed(any(), anyInt())).thenReturn(1);
    }

    @Test
    void sendsHashedCodeAndMarksItSent() {
        AtomicReference<SmsVerificationCode> saved = new AtomicReference<>();
        doAnswer(invocation -> {
            SmsVerificationCode code = invocation.getArgument(0);
            code.setId(42L);
            saved.set(code);
            return null;
        }).when(codeMapper).insert(any(SmsVerificationCode.class));

        ArgumentCaptor<String> sentCode = ArgumentCaptor.forClass(String.class);
        service.sendCode("13800138000", SmsVerificationService.PURPOSE_REGISTER, "127.0.0.1");

        verify(smsSender).sendVerificationCode(
                eq("13800138000"),
                eq(SmsVerificationService.PURPOSE_REGISTER),
                sentCode.capture());
        verify(codeMapper).invalidateActive("13800138000", SmsVerificationService.PURPOSE_REGISTER);
        verify(codeMapper).markSent(42L);
        assertEquals("PENDING", saved.get().getStatus());
        assertEquals(64, saved.get().getCodeHash().length());
        assertNotEquals(sentCode.getValue(), saved.get().getCodeHash());
    }

    @Test
    void rejectsRegistrationSmsForAnExistingPhone() {
        when(userMapper.findByPhone("13800138000")).thenReturn(new User());

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.sendCode("13800138000", SmsVerificationService.PURPOSE_REGISTER, "127.0.0.1"));

        assertEquals("该手机号已被注册", error.getMessage());
        verify(smsSender, never()).sendVerificationCode(any(), any(), any());
    }

    @Test
    void rejectsSmsWhenThePhoneIsStillInsideTheCooldownWindow() {
        when(codeMapper.findLatestCreatedAtByPhone("13800138000"))
                .thenReturn(LocalDateTime.now().minusSeconds(10));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> service.sendCode("13800138000", SmsVerificationService.PURPOSE_REGISTER, "127.0.0.1"));

        assertEquals("验证码发送过于频繁，请稍后再试", error.getMessage());
        verify(smsSender, never()).sendVerificationCode(any(), any(), any());
    }

    @Test
    void doesNotSendResetSmsForUnknownPhone() {
        service.sendCode("13800138000", SmsVerificationService.PURPOSE_RESET_PASSWORD, "127.0.0.1");

        verify(smsSender, never()).sendVerificationCode(any(), any(), any());
        verify(codeMapper, never()).insert(any(SmsVerificationCode.class));
    }

    @Test
    void wrongCodeIncrementsAttemptsAndDoesNotVerify() {
        AtomicReference<SmsVerificationCode> saved = new AtomicReference<>();
        AtomicReference<String> actualCode = new AtomicReference<>();
        doAnswer(invocation -> {
            SmsVerificationCode code = invocation.getArgument(0);
            code.setId(7L);
            saved.set(code);
            return null;
        }).when(codeMapper).insert(any(SmsVerificationCode.class));
        doAnswer(invocation -> {
            actualCode.set(invocation.getArgument(2));
            return null;
        }).when(smsSender).sendVerificationCode(any(), any(), any());

        service.sendCode("13800138000", SmsVerificationService.PURPOSE_REGISTER, "127.0.0.1");
        when(codeMapper.findLatestAvailableForUpdate("13800138000", SmsVerificationService.PURPOSE_REGISTER, 5))
                .thenReturn(saved.get());

        String wrongCode = "000000".equals(actualCode.get()) ? "000001" : "000000";
        assertNull(service.verifyCode("13800138000", SmsVerificationService.PURPOSE_REGISTER, wrongCode));

        verify(codeMapper).incrementAttempt(7L);
        verify(codeMapper).markExhaustedIfNeeded(7L, 5);
    }

    @Test
    void validCodeReturnsIdAndCanBeConsumedOnce() {
        AtomicReference<SmsVerificationCode> saved = new AtomicReference<>();
        AtomicReference<String> actualCode = new AtomicReference<>();
        when(userMapper.findByPhone("13800138000")).thenReturn(new User());
        doAnswer(invocation -> {
            SmsVerificationCode code = invocation.getArgument(0);
            code.setId(9L);
            saved.set(code);
            return null;
        }).when(codeMapper).insert(any(SmsVerificationCode.class));
        doAnswer(invocation -> {
            actualCode.set(invocation.getArgument(2));
            return null;
        }).when(smsSender).sendVerificationCode(any(), any(), any());

        service.sendCode("13800138000", SmsVerificationService.PURPOSE_RESET_PASSWORD, "127.0.0.1");
        when(codeMapper.findLatestAvailableForUpdate("13800138000", SmsVerificationService.PURPOSE_RESET_PASSWORD, 5))
                .thenReturn(saved.get());

        assertEquals(9L, service.verifyCode(
                "13800138000", SmsVerificationService.PURPOSE_RESET_PASSWORD, actualCode.get()));
        service.consumeCode(9L);
        verify(codeMapper).markUsed(9L, 5);
    }
}
