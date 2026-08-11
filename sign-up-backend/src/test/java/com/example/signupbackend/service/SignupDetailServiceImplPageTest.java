package com.example.signupbackend.service;

import com.example.signupbackend.entity.ParticipantMemberRow;
import com.example.signupbackend.entity.SignupDetailPageResult;
import com.example.signupbackend.entity.SignupDetailStats;
import com.example.signupbackend.entity.SignupDetailVO;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.service.impl.SignupDetailServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupDetailServiceImplPageTest {
    @Mock
    private SignupDetailMapper signupDetailMapper;
    @Mock
    private SignupMapper signupMapper;
    @Mock
    private AthleteMapper athleteMapper;
    @Mock
    private ContestGroupMapper contestGroupMapper;
    @Mock
    private ContestGroupItemMapper contestGroupItemMapper;
    @Mock
    private SignupParticipantService signupParticipantService;
    @InjectMocks
    private SignupDetailServiceImpl signupDetailService;

    @Test
    void findPageLoadsMembersOnlyForParticipantsOnCurrentPageAndReturnsGlobalStats() {
        SignupDetailVO team = new SignupDetailVO();
        team.setId(9L);
        team.setParticipantId(55L);
        team.setSignupType("team");
        team.setParticipantName("甲队");
        team.setItem("团体品势");

        ParticipantMemberRow first = member(55L, 101L, "甲");
        ParticipantMemberRow second = member(55L, 102L, "乙");
        SignupDetailStats stats = new SignupDetailStats();
        stats.setUnitCount(8);
        stats.setIndividualCount(31);
        stats.setTeamMixedCount(6);

        when(signupDetailMapper.findPage(11L, "长青", 3L, null, 7L, 20, 20))
                .thenReturn(List.of(team));
        when(signupDetailMapper.findParticipantMemberRows(List.of(55L)))
                .thenReturn(List.of(first, second));
        when(signupDetailMapper.countPage(11L, "长青", 3L, null, 7L)).thenReturn(37L);
        when(signupDetailMapper.findStats(11L, "长青", 3L, null, 7L)).thenReturn(stats);
        when(signupDetailMapper.countDistinctAthletes(11L, "长青", 3L, null, 7L)).thenReturn(35L);

        SignupDetailPageResult result = signupDetailService.findPage(
                11L, "  长青  ", 3L, null, 2, 20, 7L);

        assertEquals(37L, result.getTotal());
        assertEquals(2, result.getPage());
        assertEquals(2, result.getPages());
        assertEquals(35L, result.getStats().getAthleteCount());
        assertEquals(2, result.getItems().get(0).getMembers().size());
        assertEquals("甲队", result.getItems().get(0).getAthleteName());
        assertEquals("团队", result.getItems().get(0).getAthleteGender());
        verify(signupDetailMapper).findParticipantMemberRows(List.of(55L));
    }

    @Test
    void findPageDoesNotRunMemberQueryForEmptyPage() {
        SignupDetailStats stats = new SignupDetailStats();
        when(signupDetailMapper.findPage(11L, null, null, null, null, 0, 20)).thenReturn(List.of());
        when(signupDetailMapper.countPage(11L, null, null, null, null)).thenReturn(0L);
        when(signupDetailMapper.findStats(11L, null, null, null, null)).thenReturn(stats);
        when(signupDetailMapper.countDistinctAthletes(11L, null, null, null, null)).thenReturn(0L);

        SignupDetailPageResult result = signupDetailService.findPage(
                11L, " ", null, "", 1, 20, null);

        assertTrue(result.getItems().isEmpty());
        assertEquals(0, result.getPages());
        verify(signupDetailMapper, never()).findParticipantMemberRows(anyList());
    }

    @Test
    void findGroupedListPagesByProjectAndReturnsAllRowsForSelectedProjects() {
        SignupDetailVO first = new SignupDetailVO();
        first.setId(1L);
        first.setParticipantId(51L);
        SignupDetailVO second = new SignupDetailVO();
        second.setId(2L);
        second.setParticipantId(52L);
        SignupDetailStats stats = new SignupDetailStats();

        when(signupDetailMapper.findGroupedContestIds(11L, null, null, null, null, 0, 5))
                .thenReturn(List.of(3L, 4L));
        when(signupDetailMapper.findGroupedList(11L, null, null, null, null, List.of(3L, 4L)))
                .thenReturn(List.of(first, second));
        when(signupDetailMapper.findParticipantMemberRows(List.of(51L, 52L))).thenReturn(List.of());
        when(signupDetailMapper.findStats(11L, null, null, null, null)).thenReturn(stats);
        when(signupDetailMapper.countDistinctAthletes(11L, null, null, null, null)).thenReturn(2L);
        when(signupDetailMapper.countGroupedContests(11L, null, null, null, null)).thenReturn(2L);

        SignupDetailPageResult result = signupDetailService.findGroupedList(
                11L, null, null, null, 1, 5, true, null);

        assertEquals(2L, result.getTotal());
        assertEquals(1, result.getPages());
        assertEquals(2, result.getItems().size());
        assertEquals(2L, result.getStats().getAthleteCount());
    }

    @Test
    void findGroupedListSkipsGlobalStatsOnPageNavigation() {
        when(signupDetailMapper.findGroupedContestIds(11L, null, null, null, null, 5, 5))
                .thenReturn(List.of());
        when(signupDetailMapper.countGroupedContests(11L, null, null, null, null)).thenReturn(8L);

        SignupDetailPageResult result = signupDetailService.findGroupedList(
                11L, null, null, null, 2, 5, false, null);

        assertTrue(result.getItems().isEmpty());
        assertEquals(8L, result.getTotal());
        assertEquals(2, result.getPages());
        verify(signupDetailMapper, never()).findStats(11L, null, null, null, null);
        verify(signupDetailMapper, never()).countDistinctAthletes(11L, null, null, null, null);
    }

    private ParticipantMemberRow member(Long participantId, Long athleteId, String name) {
        ParticipantMemberRow row = new ParticipantMemberRow();
        row.setParticipantId(participantId);
        row.setAthleteId(athleteId);
        row.setName(name);
        return row;
    }
}
