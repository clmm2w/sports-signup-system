package com.example.signupbackend.service;

import com.example.signupbackend.entity.AiAction;
import com.example.signupbackend.mapper.AiKnowledgeMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiKnowledgeServiceTest {
    @Test
    void fallsBackToBuiltInKnowledgeWhenMigrationHasNotRun() {
        AiKnowledgeMapper mapper = mock(AiKnowledgeMapper.class);
        when(mapper.findEnabled()).thenThrow(new DataAccessResourceFailureException("missing table"));
        AiKnowledgeService service = new AiKnowledgeService(mapper);

        List<AiKnowledgeService.KnowledgeMatch> matches =
                service.findRelevant("在哪里添加运动员？", "user", 4);

        assertFalse(matches.isEmpty());
        assertEquals("在哪里添加运动员", matches.get(0).knowledge().getTitle());
        AiAction action = service.toAction(matches.get(0).knowledge(), null);
        assertNotNull(action);
        assertEquals("/unit-detail", action.getRoute());
        assertEquals("athlete", action.getQuery().get("tab"));
    }

    @Test
    void filtersKnowledgeByRole() {
        AiKnowledgeMapper mapper = mock(AiKnowledgeMapper.class);
        when(mapper.findEnabled()).thenReturn(List.of());
        AiKnowledgeService service = new AiKnowledgeService(mapper);

        assertEquals(
                0,
                service.findRelevant("在哪里审核报名？", "user", 4).size()
        );
        assertFalse(service.findRelevant("在哪里审核报名？", "admin", 4).isEmpty());
    }
}
