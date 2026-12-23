package com.example.signupbackend.service.impl;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WechatClientHttpTest {
    // MockRestServiceServer replaces the transport and cannot detect chunked requests.
    @Test
    void tokenAndPhonePostsHaveAnExplicitContentLength() throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var paths = new CopyOnWriteArrayList<String>();
        server.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                paths.add(path);
                var headers = exchange.getRequestHeaders();
                int size = exchange.getRequestBody().readAllBytes().length;
                if (!"POST".equals(exchange.getRequestMethod()) || size == 0
                        || headers.containsKey("Transfer-Encoding")
                        || !Integer.toString(size).equals(headers.getFirst("Content-Length"))) {
                    exchange.sendResponseHeaders(411, -1);
                    return;
                }
                String response = path.equals("/cgi-bin/stable_token")
                        ? "{\"access_token\":\"local-test\",\"expires_in\":7200}"
                        : """
                          {"phone_info":{"purePhoneNumber":"13800000000","countryCode":"86","watermark":{"appid":"demo"}}}
                          """;
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var client = new WechatClient("demo", "test-only");
            var transport = (RestClient) ReflectionTestUtils.getField(client, "api");
            var local = new DefaultUriBuilderFactory("http://127.0.0.1:" + server.getAddress().getPort());
            ReflectionTestUtils.setField(client, "api", transport.mutate().uriBuilderFactory(local).build());
            assertEquals("13800000000", client.phone("phone-test"));
            assertEquals(List.of("/cgi-bin/stable_token", "/wxa/business/getuserphonenumber"), paths);
        } finally {
            server.stop(0);
        }
    }
}
