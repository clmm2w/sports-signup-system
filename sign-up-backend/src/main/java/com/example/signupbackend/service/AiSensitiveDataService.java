package com.example.signupbackend.service;

import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

@Service
public class AiSensitiveDataService {
    private static final Pattern API_KEY = Pattern.compile("(?i)\\bsk-[a-z0-9_-]{12,}\\b");
    private static final Pattern CHINESE_ID_CARD = Pattern.compile("(?<!\\d)\\d{17}[\\dXx](?!\\d)");
    private static final Pattern MOBILE_PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile(
            "(?i)\\b[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}\\b"
    );
    private static final Pattern PASSWORD = Pattern.compile(
            "(?i)(密码|password|passwd|pwd)(\\s*[:：=]\\s*)([^\\s,，;；]{4,})"
    );

    public RedactionResult redact(String input) {
        String value = input == null ? "" : input;
        String redacted = API_KEY.matcher(value).replaceAll("[API密钥已隐藏]");
        redacted = CHINESE_ID_CARD.matcher(redacted).replaceAll("[证件号码已隐藏]");
        redacted = MOBILE_PHONE.matcher(redacted).replaceAll("[手机号已隐藏]");
        redacted = EMAIL.matcher(redacted).replaceAll("[邮箱已隐藏]");
        redacted = PASSWORD.matcher(redacted).replaceAll("$1$2[密码已隐藏]");
        return new RedactionResult(redacted, !redacted.equals(value));
    }

    public record RedactionResult(String text, boolean changed) {
    }
}
