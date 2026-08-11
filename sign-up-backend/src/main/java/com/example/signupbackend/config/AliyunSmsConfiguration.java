package com.example.signupbackend.config;

import com.aliyun.dypnsapi20170525.Client;
import com.aliyun.teaopenapi.models.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AliyunSmsConfiguration {
    @Bean
    public Client aliyunSmsClient(
            @Value("${aliyun.sms.endpoint:dypnsapi.aliyuncs.com}") String endpoint,
            @Value("${aliyun.sms.region-id:cn-hangzhou}") String regionId,
            @Value("${aliyun.sms.access-key-id:}") String accessKeyId,
            @Value("${aliyun.sms.access-key-secret:}") String accessKeySecret) throws Exception {
        Config config = new Config()
                .setAccessKeyId(accessKeyId)
                .setAccessKeySecret(accessKeySecret)
                .setRegionId(regionId)
                .setEndpoint(stripProtocol(endpoint))
                .setConnectTimeout(3000)
                .setReadTimeout(5000);
        return new Client(config);
    }

    private String stripProtocol(String endpoint) {
        if (endpoint == null) {
            return "dypnsapi.aliyuncs.com";
        }
        return endpoint.trim().replaceFirst("^https?://", "");
    }
}
