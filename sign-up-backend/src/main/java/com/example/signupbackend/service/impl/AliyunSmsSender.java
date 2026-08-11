package com.example.signupbackend.service.impl;

import com.aliyun.dypnsapi20170525.Client;
import com.aliyun.dypnsapi20170525.models.SendSmsVerifyCodeRequest;
import com.aliyun.dypnsapi20170525.models.SendSmsVerifyCodeResponse;
import com.example.signupbackend.service.SmsSender;
import com.example.signupbackend.service.SmsServiceException;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class AliyunSmsSender implements SmsSender {
    private static final Logger log = LoggerFactory.getLogger(AliyunSmsSender.class);

    private final Client client;
    private final String signName;
    private final String schemeName;
    private final String registerTemplateCode;
    private final String resetTemplateCode;
    private final long codeTtlSeconds;
    private final long sendCooldownSeconds;

    public AliyunSmsSender(
            Client client,
            @Value("${aliyun.sms.sign-name:}") String signName,
            @Value("${aliyun.sms.scheme-name:}") String schemeName,
            @Value("${aliyun.sms.register-template-code:}") String registerTemplateCode,
            @Value("${aliyun.sms.reset-template-code:}") String resetTemplateCode,
            @Value("${app.sms.code-ttl-seconds:300}") long codeTtlSeconds,
            @Value("${app.sms.send-cooldown-seconds:60}") long sendCooldownSeconds) {
        this.client = client;
        this.signName = signName;
        this.schemeName = schemeName;
        this.registerTemplateCode = registerTemplateCode;
        this.resetTemplateCode = resetTemplateCode;
        this.codeTtlSeconds = Math.max(60L, codeTtlSeconds);
        this.sendCooldownSeconds = Math.max(1L, sendCooldownSeconds);
    }

    @Override
    public void sendVerificationCode(String phone, String purpose, String code) {
        String templateCode = templateCodeFor(purpose);
        if (isBlank(signName) || isBlank(templateCode)) {
            throw new SmsServiceException("短信认证服务未配置，请联系管理员");
        }

        long validMinutes = Math.max(1L, (codeTtlSeconds + 59L) / 60L);
        String templateParam = toTemplateParam(code, validMinutes);
        SendSmsVerifyCodeRequest request = new SendSmsVerifyCodeRequest()
                .setCountryCode("86")
                .setPhoneNumber(phone)
                .setSignName(signName)
                .setTemplateCode(templateCode)
                .setTemplateParam(templateParam)
                .setCodeLength(6L)
                .setCodeType(1L)
                .setValidTime(codeTtlSeconds)
                .setInterval(sendCooldownSeconds)
                .setDuplicatePolicy(1L)
                .setReturnVerifyCode(false);
        if (!isBlank(schemeName)) {
            request.setSchemeName(schemeName);
        }

        try {
            SendSmsVerifyCodeResponse response = client.sendSmsVerifyCode(request);
            String providerCode = response == null || response.body == null ? null : response.body.code;
            if (!"OK".equalsIgnoreCase(providerCode)) {
                String providerMessage = response == null || response.body == null ? "无响应" : response.body.message;
                log.warn("阿里云短信发送失败 code={}, message={}", providerCode, providerMessage);
                throw new SmsServiceException("短信发送失败，请检查阿里云短信认证签名和模板配置");
            }
        } catch (SmsServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new SmsServiceException("短信发送服务暂不可用，请稍后重试", e);
        }
    }

    private String templateCodeFor(String purpose) {
        if (com.example.signupbackend.service.SmsVerificationService.PURPOSE_REGISTER.equals(purpose)) {
            return registerTemplateCode;
        }
        if (com.example.signupbackend.service.SmsVerificationService.PURPOSE_RESET_PASSWORD.equals(purpose)) {
            return resetTemplateCode;
        }
        return "";
    }

    private String toTemplateParam(String code, long validMinutes) {
        return "{\"code\":\"" + escapeJson(code) + "\",\"min\":\"" + validMinutes + "\"}";
    }

    private String escapeJson(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
