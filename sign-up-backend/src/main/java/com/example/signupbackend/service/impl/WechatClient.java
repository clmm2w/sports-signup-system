package com.example.signupbackend.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class WechatClient {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final RestClient api;
    final String appId;
    private final String secret;
    private String token;
    private long refreshAt;

    public WechatClient(@Value("${WECHAT_MINI_APP_ID:wx210230e4acc3cba3}") String appId,
                        @Value("${WECHAT_MINI_APP_SECRET:}") String secret) {
        this.appId = appId;
        this.secret = secret;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(4));
        factory.setReadTimeout(Duration.ofSeconds(6));
        // Send JSON with Content-Length. WeChat can reject chunked POST requests.
        api = RestClient.builder().baseUrl("https://api.weixin.qq.com")
                .requestFactory(new BufferingClientHttpRequestFactory(factory)).build();
    }

    String openId(String code) {
        if (secret.isBlank() || appId.isBlank()) throw unavailable();
        var result = call(api.get().uri("/sns/jscode2session?appid={app}&secret={key}&js_code={code}&grant_type=authorization_code",
                appId, secret, requireCode(code)));
        if (result.get("openid") instanceof String id && !id.isBlank()) return id;
        throw new IllegalArgumentException("微信登录失败，请重试或使用账号密码登录");
    }

    private synchronized String accessToken() {
        if (System.currentTimeMillis() < refreshAt) return token;
        var result = call(api.post().uri("/cgi-bin/stable_token").body(Map.of(
                "appid", appId, "secret", secret, "grant_type", "client_credential")));
        if (!(result.get("access_token") instanceof String value)
                || !(result.get("expires_in") instanceof Number ttl)) throw unavailable();
        token = value;
        refreshAt = System.currentTimeMillis() + 1000L * (ttl.longValue() - 300);
        return token;
    }

    byte[] eventCode(long eventId) {
        if (secret.isBlank() || appId.isBlank()) throw unavailable();
        for (int attempt = 0; attempt < 2; attempt++) {
            String current = accessToken();
            try {
                byte[] data = api.post().uri("/wxa/getwxacode?access_token={token}", current)
                        .body(Map.of("path", "pages/event-detail/event-detail?eventId=" + eventId,
                                "width", 640, "env_version", "release"))
                        .retrieve().body(byte[].class);
                if (data == null || data.length < 8) break;
                if ((data[0] == (byte) 0xff && data[1] == (byte) 0xd8 && data[2] == (byte) 0xff)
                        || java.nio.ByteBuffer.wrap(data).getLong() == 0x89504e470d0a1a0aL) return data;
                int error = JSON.readTree(data).path("errcode").asInt();
                if (error != 40001 && error != 42001 && error != 40014) break;
                synchronized (this) {
                    if (current.equals(token)) refreshAt = 0;
                }
            } catch (RestClientException | IOException ignored) {
                break; // Never expose the access token in upstream URLs.
            }
        }
        throw unavailable();
    }

    String phone(String code) {
        requireCode(code);
        var result = call(api.post().uri("/wxa/business/getuserphonenumber?access_token={token}", accessToken())
                .body(Map.of("code", code)));
        if (result.get("errcode") instanceof Number error
                && (error.intValue() == 40001 || error.intValue() == 42001 || error.intValue() == 40014)) {
            synchronized (this) {
                refreshAt = 0;
            }
            throw new IllegalArgumentException("微信凭证已更新，请重新授权手机号");
        }
        if (result.get("phone_info") instanceof Map<?, ?> info
                && "86".equals(String.valueOf(info.get("countryCode")))
                && info.get("watermark") instanceof Map<?, ?> mark && appId.equals(mark.get("appid"))
                && info.get("purePhoneNumber") instanceof String phone && phone.matches("1[3-9][0-9]{9}")) {
            return phone;
        }
        throw new IllegalArgumentException("未获取到大陆手机号，请重试或使用短信注册");
    }

    private String requireCode(String code) {
        if (code == null || code.isBlank()) throw new IllegalArgumentException("请重新授权微信");
        return code;
    }

    private Map<?, ?> call(RestClient.RequestHeadersSpec<?> request) {
        try {
            // Some WeChat endpoints return JSON with a text/plain content type.
            byte[] body = request.retrieve().body(byte[].class);
            if (body != null) return JSON.readValue(body, Map.class);
        } catch (RestClientException | IOException ignored) {
            // Do not propagate upstream URLs containing credentials.
        }
        throw unavailable();
    }

    private IllegalArgumentException unavailable() {
        return new IllegalArgumentException("微信服务暂不可用，请使用账号密码登录");
    }
}
