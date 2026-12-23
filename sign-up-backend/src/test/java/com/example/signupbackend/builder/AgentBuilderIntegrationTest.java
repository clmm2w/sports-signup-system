package com.example.signupbackend.builder;

import com.example.signupbackend.builder.BuilderDraft.*;
import com.example.signupbackend.builder.EventPlanWriter.Confirmation;
import com.example.signupbackend.service.KimiAiClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static com.example.signupbackend.builder.BuilderAgentTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named = "builder.mysql.port", matches = "[1-9][0-9]{3,4}")
@TestPropertySource(properties = {"app.ai.builder-v2-enabled=true","app.ai.builder-enabled=false"})
class AgentBuilderIntegrationTest extends BuilderDatabaseFixture {
    @Autowired AgentBuilderService v2;
    @MockitoBean KimiAiClient provider;

    @Test
    void canEnableOnlyV2WhileAnOlderInsertStillDefaultsToV1(@Autowired ApplicationContext context) {
        assertTrue(context.getBeansOfType(EventBuilderController.class).isEmpty());
        assertEquals(1, context.getBeansOfType(AgentBuilderController.class).size());
        String id = java.util.UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO ai_event_draft(id,owner_id,title,file_name,state_json,updated_at)
                VALUES (?,?, '旧草稿','旧规程.docx','{}', NOW(3))
                """,id,user.getId());
        assertEquals(id,store.list(user.getId(),1).get(0).id());
        assertTrue(store.list(user.getId(),2).isEmpty());
        assertThrows(SecurityException.class, () -> store.requireVersion(user.getId(),id,2));
    }

    @Test
    void separatesVersionsAndOnlyWritesAfterExplicitConfirmation() throws Exception {
        var bytes = ProspectiveControlIntegrationTest.file(CONTENT);
        var file = new MockMultipartFile("file", "规程.docx", "application/octet-stream", bytes);
        long owner = user.getId();
        var old = builder.analyze(owner, file, "", s -> {});
        when(provider.isConfigured()).thenReturn(true);
        when(provider.builderAgentStep(any(),any(),anyLong(),any(),any()))
                .thenReturn(call("save_event_draft",INPUT),done(),call("propose_edits","""
                        {"operations":[{"field":"maxAthletesPerUnit","quote":"每校名额改为8人","value":"8"}]}
                        """),done());
        var fresh = v2.analyze(owner, file, "", s -> {});
        assertEquals(12, fresh.plan().unitLimit);
        assertEquals(List.of(old.id()), store.list(owner,1).stream().map(Summary::id).toList());
        assertEquals(List.of(fresh.id()), store.list(owner,2).stream().map(Summary::id).toList());
        assertThrows(SecurityException.class, () -> store.requireVersion(owner, fresh.id(),1));
        assertThrows(SecurityException.class, () -> store.requireVersion(owner, old.id(),2));
        assertThrows(SecurityException.class, () -> store.requireVersion(owner + 1, fresh.id(),2));
        var suggested = v2.turn(owner, fresh.id(), new Request(1,"每校名额改为8人",List.of(),false),s -> {});
        assertNotNull(suggested.pendingChange());
        assertEquals(12, suggested.plan().unitLimit);
        assertThrows(IllegalArgumentException.class, () -> builder.commit(user, fresh.id(),new Confirmation(2,true,true,null),s -> {}));
        var accept = new Edit("proposal",null,suggested.pendingChange().id(),"accept");
        var changed = v2.turn(owner, fresh.id(),new Request(2,"",List.of(accept),false),s -> {});
        assertEquals(8, changed.plan().unitLimit);
        var undo = v2.turn(owner, fresh.id(),new Request(3,"",List.of(),true),s -> {});
        assertEquals(12,undo.plan().unitLimit);
        var ready = v2.turn(owner, fresh.id(), new Request(4,"",List.of(Edit.set("contact","模拟组委会"),
                Edit.set("name", "草稿验收"+suffix)),false),s -> {});
        assertTrue(ready.check().ready(),ready.check().toString());
        assertThrows(IllegalArgumentException.class, () -> builder.commit(user,fresh.id(),new Confirmation(5,false,true,null),s -> {}));
        var confirmation = new Confirmation(5,true,true,null);
        var saved = builder.commit(user, fresh.id(),confirmation,s -> {});
        assertNotNull(saved.eventId());
        assertEquals("pending",events.findById(saved.eventId()).getAuditStatus());
        assertEquals(saved.eventId(),builder.commit(user,fresh.id(),confirmation,s -> {}).eventId());
        assertArrayEquals(bytes,store.source(owner, fresh.id()).bytes());
        assertEquals(4,countItems(saved.eventId()));
        assertNull(store.get(owner,old.id(),false).eventId());
        verify(provider,times(4)).builderAgentStep(any(),any(),anyLong(),any(),any());
    }

    @Test
    void failedProviderCannotFallBackToV1AndCanRecoverWithoutReplacingOriginal() throws Exception {
        var file = new MockMultipartFile("file","竞赛规程.docx","application/octet-stream",ProspectiveControlIntegrationTest.file(CONTENT));
        long owner = user.getId();
        when(provider.isConfigured()).thenReturn(true);
        when(provider.builderAgentStep(any(),any(),anyLong(),any(),any()))
                .thenThrow(new KimiAiClient.AiProviderException("timeout","time"))
                .thenReturn(call("save_event_draft", INPUT),done());
        var failed = v2.analyze(owner,file,"",s -> {});
        assertNotNull(failed.incomplete());
        assertTrue(failed.plan().projects.isEmpty());
        assertFalse(failed.check().ready());
        var recovered = v2.recheck(owner,failed.id(),1,s -> {});
        assertNull(recovered.incomplete());
        assertEquals(12,recovered.plan().unitLimit);
        assertArrayEquals(file.getBytes(),store.source(owner,recovered.id()).bytes());
    }
}
