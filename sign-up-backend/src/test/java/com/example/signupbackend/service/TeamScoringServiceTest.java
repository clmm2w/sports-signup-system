package com.example.signupbackend.service;

import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.EventMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TeamScoringServiceTest {
    private final EventMapper events = mock(EventMapper.class);
    private final ContestMapper contests = mock(ContestMapper.class);
    private final ContestGroupMapper groups = mock(ContestGroupMapper.class);
    private final TeamScoringService service = new TeamScoringService(events, contests, groups, new ObjectMapper());

    TeamScoringServiceTest() {
        var project = new Contest();
        project.setId(3L);
        project.setProjectCode(1);
        var group = new ContestGroup();
        group.setId(4L);
        group.setContestId(3L);
        when(contests.findByEventId(1L)).thenReturn(List.of(project));
        when(groups.findByEventId(1L)).thenReturn(List.of(group));
    }

    @Test void distinguishesLegacyFromBlankAndRoundTripsRules() {
        assertTrue(service.load(1L).legacy());
        when(events.getTeamScoring(1L)).thenReturn("[]");
        var blank = service.load(1L);
        assertFalse(blank.legacy());
        var points = new ArrayList<>(blank.projects().get(0).points());
        points.set(2, new BigDecimal("5.5"));
        service.save(1L, List.of(new TeamScoringService.Rule(3L, points, Set.of(4L))));
        var saved = ArgumentCaptor.forClass(String.class);
        verify(events).saveTeamScoring(eq(1L), saved.capture());
        when(events.getTeamScoring(1L)).thenReturn(saved.getValue());
        var loaded = service.load(1L).projects().get(0);
        assertEquals(points, loaded.points());
        assertEquals(Set.of(4L), loaded.excluded());
    }

    @Test void rejectsForeignIdsAndInvalidScores() {
        var points = service.load(1L).projects().get(0).points();
        for (var rule : List.of(
                new TeamScoringService.Rule(3L, points, Set.of(9L)),
                new TeamScoringService.Rule(9L, points, Set.of()),
                new TeamScoringService.Rule(3L, Collections.nCopies(8, new BigDecimal("-1")), Set.of()),
                new TeamScoringService.Rule(3L, Collections.nCopies(8, new BigDecimal("1.001")), Set.of()))) {
            assertThrows(IllegalArgumentException.class, () -> service.save(1L, List.of(rule)));
        }
        verify(events, never()).saveTeamScoring(anyLong(), anyString());
    }
}
