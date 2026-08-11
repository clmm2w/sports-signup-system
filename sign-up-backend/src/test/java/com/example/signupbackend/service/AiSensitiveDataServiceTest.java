package com.example.signupbackend.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiSensitiveDataServiceTest {
    private final AiSensitiveDataService service = new AiSensitiveDataService();

    @Test
    void redactsCommonSecretsBeforeSendingToProvider() {
        String input = "我的手机号是13800138000，身份证11010519491231002X，"
                + "邮箱test@example.com，密码:hello123，密钥sk-testsecret123456789";

        AiSensitiveDataService.RedactionResult result = service.redact(input);

        assertTrue(result.changed());
        assertTrue(result.text().contains("[手机号已隐藏]"));
        assertTrue(result.text().contains("[证件号码已隐藏]"));
        assertTrue(result.text().contains("[邮箱已隐藏]"));
        assertTrue(result.text().contains("[密码已隐藏]"));
        assertTrue(result.text().contains("[API密钥已隐藏]"));
        assertFalse(result.text().contains("13800138000"));
        assertFalse(result.text().contains("hello123"));
    }

    @Test
    void leavesNormalSystemQuestionUnchanged() {
        AiSensitiveDataService.RedactionResult result = service.redact("报名后还能修改吗？");

        assertFalse(result.changed());
        assertTrue(result.text().contains("报名后还能修改吗"));
    }
}
