package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Coach;
import com.example.signupbackend.entity.Contest;
import com.example.signupbackend.entity.ContestGroup;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.ParticipantMemberRow;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupCoach;
import com.example.signupbackend.entity.SignupDetail;
import com.example.signupbackend.entity.SignupFullInfoVO;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.CoachMapper;
import com.example.signupbackend.mapper.ContestGroupItemMapper;
import com.example.signupbackend.mapper.ContestGroupMapper;
import com.example.signupbackend.mapper.ContestMapper;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.SignupCoachMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupIntentionMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.service.impl.SignupServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupServiceImplFullInfoTest {
    @Mock private SignupMapper signupMapper;
    @Mock private SignupCoachMapper signupCoachMapper;
    @Mock private SignupDetailMapper signupDetailMapper;
    @Mock private UnitMapper unitMapper;
    @Mock private EventMapper eventMapper;
    @Mock private CoachMapper coachMapper;
    @Mock private AthleteMapper athleteMapper;
    @Mock private ContestMapper contestMapper;
    @Mock private ContestGroupMapper contestGroupMapper;
    @Mock private ContestGroupItemMapper contestGroupItemMapper;
    @Mock private SignupParticipantService signupParticipantService;
    @Mock private ProjectCatalogService projectCatalogService;
    @Mock private SignupIntentionMapper signupIntentionMapper;
    @Mock private EventAthleteUnitClaimService claimService;
    @InjectMocks private SignupServiceImpl signupService;

    @Test
    void buildsEventFullInfoWithBatchLookupsInsteadOfPerDetailQueries() {
        Signup firstSignup = signup(11L, 7L, 3L, "approved");
        Signup secondSignup = signup(12L, 7L, 4L, "pending");
        Event event = new Event();
        event.setId(7L);
        event.setName("测试赛事");

        when(signupMapper.findByEventId(7L)).thenReturn(List.of(firstSignup, secondSignup));
        when(eventMapper.findById(7L)).thenReturn(event);
        when(unitMapper.findByIds(List.of(3L, 4L))).thenReturn(List.of(unit(3L, "甲单位"), unit(4L, "乙单位")));
        when(signupCoachMapper.findBySignupIds(List.of(11L, 12L))).thenReturn(List.of(signupCoach(11L, 101L)));
        when(coachMapper.findByIds(List.of(101L))).thenReturn(List.of(coach(101L, "教练甲", "教练")));

        SignupDetail individual = detail(11L, 201L, 301L, "individual", 401L, "48kg");
        individual.setParticipantName("运动员甲");
        SignupDetail team = detail(12L, null, 302L, "team", 402L, "团体");
        team.setParticipantName("乙队");
        when(signupDetailMapper.findBySignupIds(List.of(11L, 12L))).thenReturn(List.of(individual, team));
        when(athleteMapper.findByIds(List.of(201L))).thenReturn(List.of(athlete(201L, "运动员甲", "男")));
        when(signupDetailMapper.findParticipantMemberRows(List.of(301L, 302L))).thenReturn(List.of(
                member(301L, 201L, "运动员甲"),
                member(302L, 202L, "队员乙"),
                member(302L, 203L, "队员丙")));
        when(contestGroupMapper.findByIds(List.of(401L, 402L))).thenReturn(List.of(
                group(401L, 501L, "少年组"), group(402L, 502L, "成年组")));
        when(contestMapper.findByIds(List.of(501L, 502L))).thenReturn(List.of(
                contest(501L, 1, "竞技"), contest(502L, 2, "品势")));

        List<SignupFullInfoVO> infos = signupService.getFullInfosByEventId(7L);

        assertEquals(2, infos.size());
        SignupFullInfoVO first = infos.get(0);
        assertEquals("测试赛事", first.getEventName());
        assertEquals("甲单位", first.getUnitName());
        assertEquals(1, first.getHeadCoaches().size());
        assertEquals("教练甲", first.getHeadCoaches().get(0).getName());
        assertEquals("竞技", first.getAthletes().get(0).getContestName());
        assertEquals("48kg", first.getAthletes().get(0).getLevel());
        assertEquals(1, first.getAthletes().get(0).getMembers().size());

        SignupFullInfoVO second = infos.get(1);
        assertEquals("乙队", second.getAthletes().get(0).getName());
        assertEquals("团队", second.getAthletes().get(0).getGender());
        assertEquals("品势", second.getAthletes().get(0).getContestName());
        assertEquals(2, second.getAthletes().get(0).getMembers().size());

        verify(coachMapper, never()).findById(any());
        verify(athleteMapper, never()).findById(any());
        verify(contestGroupMapper, never()).findById(any());
        verify(contestMapper, never()).findById(any());
        verify(signupParticipantService, never()).findMemberInfos(any());
    }

    @Test
    void buildsLegacyIndividualRosterWithoutParticipantIds() {
        when(signupMapper.findById(11L)).thenReturn(signup(11L, 7L, 3L, "pending"));
        when(signupDetailMapper.findBySignupIds(List.of(11L)))
                .thenReturn(List.of(detail(11L, 201L, null, "individual", 401L, "48kg")));
        when(athleteMapper.findByIds(List.of(201L))).thenReturn(List.of(athlete(201L, "运动员甲", "男")));

        SignupFullInfoVO.AthleteInfoVO athlete = signupService.getFullInfoBySignupId(11L).getAthletes().get(0);

        assertEquals("运动员甲", athlete.getName());
        assertTrue(athlete.getMembers().isEmpty());
        verify(signupDetailMapper, never()).findParticipantMemberRows(any());
    }

    private Signup signup(Long id, Long eventId, Long unitId, String status) {
        Signup signup = new Signup();
        signup.setId(id);
        signup.setEventId(eventId);
        signup.setUnitId(unitId);
        signup.setStatus(status);
        return signup;
    }

    private Unit unit(Long id, String name) {
        Unit unit = new Unit();
        unit.setId(id);
        unit.setName(name);
        return unit;
    }

    private SignupCoach signupCoach(Long signupId, Long coachId) {
        SignupCoach signupCoach = new SignupCoach();
        signupCoach.setSignupId(signupId);
        signupCoach.setCoachId(coachId);
        return signupCoach;
    }

    private Coach coach(Long id, String name, String role) {
        Coach coach = new Coach();
        coach.setId(id);
        coach.setName(name);
        coach.setRole(role);
        return coach;
    }

    private SignupDetail detail(Long signupId, Long athleteId, Long participantId, String type, Long groupId, String item) {
        SignupDetail detail = new SignupDetail();
        detail.setSignupId(signupId);
        detail.setAthleteId(athleteId);
        detail.setParticipantId(participantId);
        detail.setSignupType(type);
        detail.setContestGroupId(groupId);
        detail.setItem(item);
        detail.setParticipantNumber("P" + participantId);
        return detail;
    }

    private Athlete athlete(Long id, String name, String gender) {
        Athlete athlete = new Athlete();
        athlete.setId(id);
        athlete.setName(name);
        athlete.setGender(gender);
        return athlete;
    }

    private ParticipantMemberRow member(Long participantId, Long athleteId, String name) {
        ParticipantMemberRow member = new ParticipantMemberRow();
        member.setParticipantId(participantId);
        member.setAthleteId(athleteId);
        member.setName(name);
        return member;
    }

    private ContestGroup group(Long id, Long contestId, String name) {
        ContestGroup group = new ContestGroup();
        group.setId(id);
        group.setContestId(contestId);
        group.setName(name);
        return group;
    }

    private Contest contest(Long id, Integer projectCode, String name) {
        Contest contest = new Contest();
        contest.setId(id);
        contest.setProjectCode(projectCode);
        contest.setName(name);
        return contest;
    }
}
