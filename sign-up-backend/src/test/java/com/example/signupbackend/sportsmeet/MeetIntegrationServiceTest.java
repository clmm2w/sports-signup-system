package com.example.signupbackend.sportsmeet;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MeetIntegrationServiceTest {
    final MeetIntegrationStore store=mock(MeetIntegrationStore.class);
    final MeetStore meets=mock(MeetStore.class);
    final MeetService meetService=mock(MeetService.class);
    final EventMapper events=mock(EventMapper.class);
    final ObjectMapper json=new ObjectMapper();
    final List<JsonNode> requests=new ArrayList<>();
    final AtomicReference<String> remoteBody=new AtomicReference<>();
    final AtomicReference<String> remoteQuery=new AtomicReference<>();
    final AtomicReference<String> remotePerson=new AtomicReference<>();
    final java.util.concurrent.atomic.AtomicInteger remoteStatus=new java.util.concurrent.atomic.AtomicInteger(200);
    HttpServer server; MeetIntegrationService service;
    Event event; User organizer;

    @BeforeEach void init() throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/api/integration/sports-meet/12/34", exchange -> {
            remoteQuery.set(exchange.getRequestURI().getRawQuery());
            remotePerson.set(exchange.getRequestHeaders().getFirst("X-Sports-Meet-Result-Person"));
            if(!"secret".equals(exchange.getRequestHeaders().getFirst("X-Integration-Key"))) {exchange.sendResponseHeaders(401,-1);return;}
            if("POST".equals(exchange.getRequestMethod())) requests.add(json.readTree(exchange.getRequestBody()));
            byte[] bytes=remoteBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type","application/json"); exchange.sendResponseHeaders(remoteStatus.get(),bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        }); server.start();
        service=new MeetIntegrationService(store,meets,meetService,events,"secret","http://127.0.0.1:"+server.getAddress().getPort()+"/api");
        event=new Event();event.setId(1L);event.setName("运动会");event.setRegistrationMode("SPORTS_MEET");event.setAuditStatus("approved");event.setOrganizerId(2L);
        organizer=new User();organizer.setId(2L);organizer.setRole("organizer");organizer.setEnabled(1);
        when(events.findByIdForUpdate(1L)).thenReturn(event);when(events.findById(1L)).thenReturn(event);
    }
    @AfterEach void stop(){server.stop(0);}
    MeetIntegrationStore.Link link(boolean confirmed){var link=new MeetIntegrationStore.Link();link.setEventId(1L);link.setTrackOwnerId(12L);link.setTrackGameId(34L);link.setSourceId("source");link.setConfirmed(confirmed);return link;}
    @Test void previewAndCommitReuseExactPayloadAndRequireSameManagerAndVersion() {
        when(store.link(1L)).thenReturn(link(true));
        var view=MeetReviewExportTest.fixture();when(meetService.exportView(1L,organizer,8)).thenReturn(view);
        remoteBody.set("{\"code\":200,\"data\":{\"token\":\"preview-token\",\"errors\":[],\"resetCounts\":{}}}");
        var result=service.preview(1L,organizer,new MeetIntegrationService.PreviewRequest(8,Map.of("M-100M",42L)));
        var captor=ArgumentCaptor.forClass(MeetIntegrationStore.Preview.class);verify(store).savePreview(captor.capture());
        var saved=captor.getValue();when(store.lockPreview(1L)).thenReturn(saved);
        remoteBody.set("{\"code\":200,\"data\":{\"unchanged\":false}}");
        service.commit(1L,organizer,new MeetIntegrationService.CommitRequest((String)result.get("previewId")));
        assertEquals(requests.get(0).get("document"),requests.get(1).get("document"));
        assertEquals(requests.get(0).get("mapping"),requests.get(1).get("mapping"));
        assertEquals("preview-token",requests.get(1).path("token").asText());
        verify(meetService,times(2)).exportView(1L,organizer,8);
        var other=new User();other.setId(3L);other.setRole("admin");other.setEnabled(1);
        assertThrows(IllegalArgumentException.class,()->service.commit(1L,other,new MeetIntegrationService.CommitRequest(saved.getPreviewId())));
    }
    @Test void unpublishedAndUnlinkedNeverExposeDataAndPublicProjectionOmitsStudentNumber() {
        when(store.link(1L)).thenReturn(null,link(false),link(true),link(true));
        assertEquals("UNLINKED",service.publicData(1L,"schedule").get("status"));
        assertEquals("UNLINKED",service.publicData(1L,"schedule").get("status"));
        remoteBody.set("{\"code\":200,\"data\":{\"status\":\"UNPUBLISHED\",\"items\":[{\"studentNo\":\"secret\"}]}}");
        assertEquals(List.of(),service.publicData(1L,"schedule").get("items"));
        remoteBody.set("{\"code\":200,\"data\":{\"status\":\"AVAILABLE\",\"items\":[{\"eventName\":\"100米\",\"pendingQualification\":true,\"studentNo\":\"bad\",\"participants\":[{\"name\":\"张三\",\"unit\":\"学院\",\"studentNo\":\"bad\"}]}]}}");
        String output=json.valueToTree(service.publicData(1L,"schedule")).toString();
        assertTrue(output.contains("张三"));assertTrue(output.contains("\"pendingQualification\":true"));assertFalse(output.contains("studentNo"));assertFalse(output.contains("bad"));
    }
    @Test void remoteConflictHasSafeActionableMessageWithoutLeakingRemoteResponse() {
        when(store.link(1L)).thenReturn(link(true));
        when(meetService.exportView(1L,organizer,8)).thenReturn(MeetReviewExportTest.fixture());
        remoteStatus.set(409);remoteBody.set("{\"code\":409,\"message\":\"private backend details\"}");
        var error=assertThrows(IllegalArgumentException.class,()->service.preview(1L,organizer,new MeetIntegrationService.PreviewRequest(8,Map.of())));
        assertTrue(error.getMessage().contains("重新预览"));assertFalse(error.getMessage().contains("private"));
    }
    @Test void resultPagesAreValidatedForwardedAndReturned() {
        when(store.link(1L)).thenReturn(link(true));
        remoteBody.set("{\"code\":200,\"data\":{\"status\":\"AVAILABLE\",\"items\":[{\"name\":\"张三\"}],\"page\":2,\"pageSize\":20,\"total\":44}}");
        var response=service.publicData(1L,"results",2,20);
        assertEquals("page=2&pageSize=20",remoteQuery.get());
        assertEquals(2,response.get("page"));assertEquals(20,response.get("pageSize"));assertEquals(44L,response.get("total"));
        assertThrows(IllegalArgumentException.class,()->service.publicData(1L,"results",0,20));
        assertThrows(IllegalArgumentException.class,()->service.publicData(1L,"results",1,101));
    }
    @Test void assistantSendsTheNameOutsideTheUrlAndKeepsIdentityKeysOffThePublicResponse() {
        when(store.link(1L)).thenReturn(link(true));
        remoteBody.set("""
                {"code":200,"data":{"status":"AVAILABLE","items":[{"name":"张三","participantKey":"athlete-17",
                "projectId":19,"studentNo":"secret"}],"page":1,"pageSize":100,"total":1}}
                """);
        var assisted=service.publicResultsForAssistant(1L,1,100,"100m","张三");
        assertEquals("page=1&pageSize=100&assistant=true&project=100m",remoteQuery.get());
        assertEquals("张三",new String(Base64.getUrlDecoder().decode(remotePerson.get()),StandardCharsets.UTF_8));
        assertTrue(json.valueToTree(assisted).toString().contains("athlete-17"));
        assertFalse(json.valueToTree(assisted).toString().contains("studentNo"));
        var publicResult=service.publicData(1L,"results",1,100);
        assertNull(remotePerson.get());
        assertFalse(json.valueToTree(publicResult).toString().contains("participantKey"));
        assertFalse(json.valueToTree(publicResult).toString().contains("projectId"));
    }
    @Test void consumedCodeCanRecoverAfterExpiryOnlyForSameTarget() {
        var code=new MeetIntegrationStore.Code();code.setEventId(1L);code.setExpiresAt(LocalDateTime.now().minusDays(2));code.setClaimedAt(LocalDateTime.now().minusDays(3));code.setClaimedOwnerId(12L);code.setClaimedGameId(34L);
        when(store.lockCode(anyString())).thenReturn(code);when(store.link(1L)).thenReturn(link(false));
        var snap=new MeetStore.Snapshot();snap.setSourceId("source");when(meets.find(1L)).thenReturn(snap);
        String raw="a".repeat(32);
        assertEquals("source",service.inspect(new MeetIntegrationService.Claim(raw,12L,34L),"secret").sourceId());
        assertThrows(IllegalArgumentException.class,()->service.claim(new MeetIntegrationService.Claim(raw,12L,35L),"secret"));
        assertThrows(SecurityException.class,()->service.inspect(new MeetIntegrationService.Claim(raw,12L,34L),"wrong"));
    }
    @Test void abortOnlyAllowsTheUnconfirmedMatchingTargetAndInvalidatesCodes() {
        var code=new MeetIntegrationStore.Code();code.setEventId(1L);code.setExpiresAt(LocalDateTime.now().minusDays(2));code.setClaimedAt(LocalDateTime.now());code.setClaimedOwnerId(12L);code.setClaimedGameId(34L);
        when(store.lockCode(anyString())).thenReturn(code);when(store.link(1L)).thenReturn(link(false));when(store.deletePending(1L)).thenReturn(1);
        var snapshot=new MeetStore.Snapshot();snapshot.setSourceId("source");when(meets.find(1L)).thenReturn(snapshot);
        var request=new MeetIntegrationService.Claim("a".repeat(32),12L,34L);
        service.abort(request,"secret");verify(store).deletePending(1L);verify(store).deleteCodes(1L);
        reset(store);when(store.lockCode(anyString())).thenReturn(code);when(store.link(1L)).thenReturn(link(true));
        assertThrows(IllegalArgumentException.class,()->service.abort(request,"secret"));verify(store,never()).deletePending(anyLong());
    }
    @Test void pendingStateBlocksSyncAndCanIssueRecoveryCodeOnlyForSameTarget() {
        when(store.link(1L)).thenReturn(link(false));
        assertTrue(service.linkState(1L,organizer).pending());
        assertThrows(IllegalArgumentException.class,()->service.preview(1L,organizer,new MeetIntegrationService.PreviewRequest(8,Map.of())));
        service.issueCode(1L,organizer);
        verify(store).insertRecoveryCode(anyString(),eq(1L),any(),eq(2L),eq(12L),eq(34L));
    }
}
