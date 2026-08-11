package com.example.signupbackend.service;

import com.aliyun.dypnsapi20170525.Client;
import com.aliyun.dypnsapi20170525.models.SendSmsVerifyCodeRequest;
import com.aliyun.dypnsapi20170525.models.SendSmsVerifyCodeResponse;
import com.aliyun.dypnsapi20170525.models.SendSmsVerifyCodeResponseBody;
import com.example.signupbackend.service.impl.AliyunSmsSender;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AliyunSmsSenderTest {
    @Test
    void rejectsProviderFailureWithoutExposingProviderDetails() throws Exception {
        Client client = mock(Client.class);
        SendSmsVerifyCodeResponse response = new SendSmsVerifyCodeResponse()
                .setBody(new SendSmsVerifyCodeResponseBody().setCode("isv.MOBILE_NUMBER_ILLEGAL"));
        when(client.sendSmsVerifyCode(org.mockito.ArgumentMatchers.any())).thenReturn(response);

        AliyunSmsSender sender = new AliyunSmsSender(
                client, "恒创联众", "", "100001", "100003", 300, 60);

        SmsServiceException error = assertThrows(
                SmsServiceException.class,
                () -> sender.sendVerificationCode(
                        "13800138000", SmsVerificationService.PURPOSE_REGISTER, "123456"));

        org.junit.jupiter.api.Assertions.assertEquals(
                "短信发送失败，请检查阿里云短信认证签名和模板配置", error.getMessage());
    }

    @Test
    void rejectsMissingSmsTemplateConfiguration() {
        AliyunSmsSender sender = new AliyunSmsSender(
                mock(Client.class), "", "", "", "", 300, 60);

        assertThrows(
                SmsServiceException.class,
                () -> sender.sendVerificationCode(
                        "13800138000", SmsVerificationService.PURPOSE_REGISTER, "123456"));
    }

    @Test
    void sendsCodeWithThePurposeSpecificGiftTemplate() throws Exception {
        Client client = mock(Client.class);
        when(client.sendSmsVerifyCode(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new SendSmsVerifyCodeResponse()
                        .setBody(new SendSmsVerifyCodeResponseBody().setCode("OK")));
        AliyunSmsSender sender = new AliyunSmsSender(
                client, "恒创联众", "", "100001", "100003", 300, 60);

        sender.sendVerificationCode(
                "13800138000", SmsVerificationService.PURPOSE_RESET_PASSWORD, "123456");

        ArgumentCaptor<SendSmsVerifyCodeRequest> request =
                ArgumentCaptor.forClass(SendSmsVerifyCodeRequest.class);
        org.mockito.Mockito.verify(client).sendSmsVerifyCode(request.capture());
        assertEquals("100003", request.getValue().templateCode);
        assertEquals("13800138000", request.getValue().phoneNumber);
        assertEquals(6L, request.getValue().codeLength);
        assertEquals(1L, request.getValue().codeType);
        assertTrue(request.getValue().templateParam.contains("123456"));
        assertTrue(request.getValue().templateParam.contains("5"));
    }
}
