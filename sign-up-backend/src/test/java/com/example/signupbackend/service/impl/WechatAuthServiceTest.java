package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.service.SmsVerificationService;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class WechatAuthServiceTest {
    @Test
    void onlyEnabledUnitAdminsIncludingLegacyUsersCanBindOrLogin() {
        User user = new User();
        user.setEnabled(1);
        user.setRole("user");
        user.setUnitId(2L);
        WechatAuthService.requireAdmin(user);
        user.setUserType("unit_admin");
        WechatAuthService.requireAdmin(user);
        for (String role : new String[]{"admin", "organizer"}) {
            user.setRole(role);
            assertThrows(SecurityException.class, () -> WechatAuthService.requireAdmin(user));
        }
        user.setRole("user");
        user.setUserType("athlete");
        assertThrows(SecurityException.class, () -> WechatAuthService.requireAdmin(user));
        user.setUserType("unit_admin");
        user.setEnabled(0);
        assertThrows(SecurityException.class, () -> WechatAuthService.requireAdmin(user));
        user.setEnabled(1);
        user.setUnitId(null);
        assertThrows(SecurityException.class, () -> WechatAuthService.requireAdmin(user));
    }

    @Test
    void publicRegistrationCannotBypassSmsWithClientFlags() {
        var service = new UserServiceImpl();
        var sms = mock(SmsVerificationService.class);
        ReflectionTestUtils.setField(service, "smsVerificationService", sms);
        when(sms.normalizePhone("13800000000")).thenReturn("13800000000");
        var result = service.registerUnitApplicant(Map.of("phone", "13800000000", "realName", "张老师",
                "verified", "true", "ticket", "untrusted", "verifiedPhone", "13800000000"));
        assertEquals("SMS_CODE_REQUIRED", result.get("error"));
    }

    @Test
    void verifiedRegistrationIgnoresClientPhoneAndChecksForExistingAccount() {
        var service = new UserServiceImpl();
        var sms = mock(SmsVerificationService.class);
        var mapper = mock(UserMapper.class);
        ReflectionTestUtils.setField(service, "smsVerificationService", sms);
        ReflectionTestUtils.setField(service, "userMapper", mapper);
        when(sms.normalizePhone("13800000000")).thenReturn("13800000000");
        when(mapper.findByPhone("13800000000")).thenReturn(new User());
        var result = service.createUnitAccount(Map.of("phone", "13900000000", "realName", "张老师",
                "password", "unit-password", "unitName", "测试学校"), "13800000000");
        assertEquals("PHONE_EXISTS", result.get("error"));
        verify(mapper, never()).insert(any());
    }

    @Test
    void exchangesSeparateLoginAndPhoneCodesAndValidatesAppId() {
        var builder = RestClient.builder().baseUrl("https://api.weixin.qq.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new WechatClient("demo", "secret");
        ReflectionTestUtils.setField(client, "api", builder.build());
        server.expect(requestTo("https://api.weixin.qq.com/sns/jscode2session?appid=demo&secret=secret&js_code=login&grant_type=authorization_code"))
                .andRespond(withSuccess("{\"openid\":\"wx-id\"}", MediaType.TEXT_PLAIN));
        server.expect(requestTo("https://api.weixin.qq.com/cgi-bin/stable_token"))
                .andRespond(withSuccess("{\"access_token\":\"access\",\"expires_in\":7200}", MediaType.APPLICATION_JSON));
        String phone = """
                {"phone_info":{"countryCode":"86","purePhoneNumber":"13800000000","watermark":{"appid":"demo"}}}
                """;
        String url = "https://api.weixin.qq.com/wxa/business/getuserphonenumber?access_token=access";
        server.expect(requestTo(url)).andRespond(withSuccess(phone, MediaType.APPLICATION_JSON));
        server.expect(requestTo(url)).andRespond(withSuccess(phone.replace("demo", "other"), MediaType.APPLICATION_JSON));
        assertEquals("wx-id", client.openId("login"));
        assertEquals("13800000000", client.phone("phone"));
        assertThrows(IllegalArgumentException.class, () -> client.phone("wrong-app"));
        server.verify();
    }

    @Test
    void missingSecretLeavesPasswordLoginAvailableAndWechatClosed() {
        assertThrows(IllegalArgumentException.class, () -> new WechatClient("test", "").openId("code"));
    }
}
