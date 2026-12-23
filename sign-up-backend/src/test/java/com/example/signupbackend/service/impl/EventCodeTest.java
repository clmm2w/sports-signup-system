package com.example.signupbackend.service.impl;

import com.example.signupbackend.controller.EventCodeController;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.service.EventService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EventCodeTest {
    @Test void sendsDetailPathAndRefreshesExpiredToken() {
        var builder = RestClient.builder().baseUrl("https://api.weixin.qq.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        var wx = new WechatClient("test", "test");
        ReflectionTestUtils.setField(wx, "api", builder.build());
        byte[] image = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0, 1, 2, 3, 4};
        for (String token : new String[]{"old", "new"}) {
            server.expect(requestTo("https://api.weixin.qq.com/cgi-bin/stable_token"))
                    .andRespond(withSuccess("{\"access_token\":\"" + token + "\",\"expires_in\":7200}", MediaType.APPLICATION_JSON));
            server.expect(requestTo("https://api.weixin.qq.com/wxa/getwxacode?access_token=" + token))
                    .andExpect(jsonPath("$.path").value("pages/event-detail/event-detail?eventId=128"))
                    .andExpect(jsonPath("$.env_version").value("release"))
                    .andRespond("old".equals(token) ? withSuccess("{\"errcode\":42001}", MediaType.TEXT_PLAIN)
                            : withSuccess(image, MediaType.IMAGE_JPEG));
        }
        assertArrayEquals(image, wx.eventCode(128));
        server.verify();
    }

    @Test void verifiesVisibilityBeforeServingCachedCodes() {
        var events = mock(EventService.class);
        var wx = mock(WechatClient.class);
        var api = new EventCodeController(new EventCodeService(events, wx));
        assertEquals(404, api.get(1).getStatusCode().value());
        var event = new Event();
        when(events.findById(1L)).thenReturn(event);
        assertEquals(404, api.get(1).getStatusCode().value());
        verifyNoInteractions(wx);
        event.setAuditStatus("approved");
        byte[] image = {(byte) 0xff, (byte) 0xd8};
        when(wx.eventCode(1)).thenThrow(new IllegalArgumentException()).thenReturn(image);
        assertEquals(503, api.get(1).getStatusCode().value());
        assertSame(image, api.get(1).getBody());
        assertSame(image, api.get(1).getBody());
        verify(wx, times(2)).eventCode(1);
        event.setAuditStatus("rejected");
        assertEquals(404, api.get(1).getStatusCode().value());
    }
}
