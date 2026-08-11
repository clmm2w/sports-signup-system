package com.example.signupbackend.service;

import com.example.signupbackend.entity.SmsVerificationCode;
import com.example.signupbackend.mapper.SmsVerificationCodeMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.utils.RequestRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.regex.Pattern;

@Service
public class SmsVerificationService {
    public static final String PURPOSE_REGISTER = "register";
    public static final String PURPOSE_RESET_PASSWORD = "reset_password";

    private static final Pattern CHINA_MOBILE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    private final SmsVerificationCodeMapper codeMapper;
    private final UserMapper userMapper;
    private final SmsSender smsSender;
    private final RequestRateLimiter rateLimiter;
    private final SecureRandom secureRandom = new SecureRandom();
    private final String codeSecret;
    private final int codeTtlSeconds;
    private final int sendCooldownSeconds;
    private final int maxSendsPerHour;
    private final int maxAttempts;
    private final int maxIpSendsPerHour;

    public SmsVerificationService(
            SmsVerificationCodeMapper codeMapper,
            UserMapper userMapper,
            SmsSender smsSender,
            RequestRateLimiter rateLimiter,
            @Value("${app.sms.code-secret:}") String codeSecret,
            @Value("${app.sms.code-ttl-seconds:300}") int codeTtlSeconds,
            @Value("${app.sms.send-cooldown-seconds:60}") int sendCooldownSeconds,
            @Value("${app.sms.max-sends-per-hour:5}") int maxSendsPerHour,
            @Value("${app.sms.max-attempts:5}") int maxAttempts,
            @Value("${app.sms.max-ip-sends-per-hour:20}") int maxIpSendsPerHour) {
        this.codeMapper = codeMapper;
        this.userMapper = userMapper;
        this.smsSender = smsSender;
        this.rateLimiter = rateLimiter;
        this.codeSecret = codeSecret;
        this.codeTtlSeconds = Math.max(60, codeTtlSeconds);
        this.sendCooldownSeconds = Math.max(1, sendCooldownSeconds);
        this.maxSendsPerHour = Math.max(1, maxSendsPerHour);
        this.maxAttempts = Math.max(1, maxAttempts);
        this.maxIpSendsPerHour = Math.max(1, maxIpSendsPerHour);
    }

    public void sendCode(String rawPhone, String purpose, String clientIp) {
        String phone = normalizePhone(rawPhone);
        validatePurpose(purpose);
        ensureConfigured();

        String ipKey = "sms:send:ip:" + (clientIp == null || clientIp.isBlank() ? "unknown" : clientIp);
        if (!rateLimiter.tryAcquire(ipKey, maxIpSendsPerHour, Duration.ofHours(1))) {
            throw new IllegalArgumentException("短信发送过于频繁，请稍后再试");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime latestCreatedAt = codeMapper.findLatestCreatedAtByPhone(phone);
        if (latestCreatedAt != null && !latestCreatedAt.isBefore(now.minusSeconds(sendCooldownSeconds))) {
            throw new IllegalArgumentException("验证码发送过于频繁，请稍后再试");
        }
        if (codeMapper.countCreatedSince(phone, now.minusHours(1)) >= maxSendsPerHour) {
            throw new IllegalArgumentException("验证码发送次数已达上限，请稍后再试");
        }

        boolean phoneAccountExists = userMapper.findByPhone(phone) != null;
        boolean accountExists = phoneAccountExists || userMapper.findByUsername(phone) != null;
        if (PURPOSE_REGISTER.equals(purpose) && accountExists) {
            throw new IllegalArgumentException("该手机号已被注册");
        }
        if (PURPOSE_RESET_PASSWORD.equals(purpose) && !phoneAccountExists) {
            // 找回密码不暴露账号是否存在；前端仍显示统一的发送提示。
            return;
        }

        String code = generateCode();
        SmsVerificationCode record = new SmsVerificationCode();
        record.setPhone(phone);
        record.setPurpose(purpose);
        record.setCodeHash(hashCode(phone, purpose, code));
        record.setStatus("PENDING");
        record.setAttemptCount(0);
        record.setExpiresAt(now.plusSeconds(codeTtlSeconds));
        codeMapper.invalidateActive(phone, purpose);
        codeMapper.insert(record);

        try {
            smsSender.sendVerificationCode(phone, purpose, code);
            if (codeMapper.markSent(record.getId()) != 1) {
                codeMapper.markFailed(record.getId());
                throw new SmsServiceException("验证码状态保存失败，请稍后重试");
            }
        } catch (RuntimeException e) {
            codeMapper.markFailed(record.getId());
            throw e;
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long verifyCode(String rawPhone, String purpose, String rawCode) {
        String phone = normalizePhone(rawPhone);
        validatePurpose(purpose);
        ensureConfigured();
        String code = rawCode == null ? "" : rawCode.trim();
        if (!code.matches("^\\d{6}$")) {
            return null;
        }

        SmsVerificationCode record = codeMapper.findLatestAvailableForUpdate(phone, purpose, maxAttempts);
        if (record == null) {
            return null;
        }

        boolean matches = MessageDigest.isEqual(
                hashCode(phone, purpose, code).getBytes(StandardCharsets.UTF_8),
                record.getCodeHash().getBytes(StandardCharsets.UTF_8));
        if (!matches) {
            codeMapper.incrementAttempt(record.getId());
            codeMapper.markExhaustedIfNeeded(record.getId(), maxAttempts);
            return null;
        }
        return record.getId();
    }

    public void consumeCode(Long codeId) {
        if (codeId == null || codeMapper.markUsed(codeId, maxAttempts) != 1) {
            throw new IllegalArgumentException("验证码错误或已过期");
        }
    }

    public String normalizePhone(String rawPhone) {
        String phone = rawPhone == null ? "" : rawPhone.trim();
        if (!CHINA_MOBILE_PATTERN.matcher(phone).matches()) {
            throw new IllegalArgumentException("请输入正确的手机号格式");
        }
        return phone;
    }

    private void validatePurpose(String purpose) {
        if (!PURPOSE_REGISTER.equals(purpose) && !PURPOSE_RESET_PASSWORD.equals(purpose)) {
            throw new IllegalArgumentException("验证码用途不正确");
        }
    }

    private void ensureConfigured() {
        if (codeSecret == null || codeSecret.isBlank()) {
            throw new SmsServiceException("短信验证码服务未配置，请联系管理员");
        }
    }

    private String generateCode() {
        return String.format("%06d", secureRandom.nextInt(1_000_000));
    }

    private String hashCode(String phone, String purpose, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(codeSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal((phone + ":" + purpose + ":" + code).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new SmsServiceException("验证码处理失败，请稍后重试", e);
        }
    }
}
