package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupParticipant;
import com.example.signupbackend.entity.SignupParticipantMember;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupParticipantMapper;
import com.example.signupbackend.mapper.SignupParticipantMemberMapper;
import com.example.signupbackend.service.SignupParticipantService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class SignupParticipantServiceImpl implements SignupParticipantService {
    @Autowired
    private SignupParticipantMapper signupParticipantMapper;

    @Autowired
    private SignupParticipantMemberMapper signupParticipantMemberMapper;

    @Autowired
    private SignupDetailMapper signupDetailMapper;

    @Override
    @Transactional
    public SignupParticipant getOrCreateParticipant(Long signupId, Long eventId, Long unitId, String participantType, String name, List<Long> athleteIds) {
        List<Long> normalizedAthleteIds = normalizeAthleteIds(athleteIds);
        String type = normalizeType(participantType);
        String rosterKey = buildRosterKey(normalizedAthleteIds);
        String participantName = normalizeName(name, type, normalizedAthleteIds);

        for (int i = 0; i < 5; i++) {
            SignupParticipant existing = signupParticipantMapper.findByIdentity(eventId, unitId, type, participantName, rosterKey);
            if (existing != null) {
                existing.setMembers(signupParticipantMemberMapper.findMemberInfos(existing.getId()));
                return existing;
            }

            SignupParticipant participant = new SignupParticipant();
            participant.setEventId(eventId);
            participant.setUnitId(unitId);
            participant.setSignupId(signupId);
            participant.setParticipantType(type);
            participant.setName(participantName);
            participant.setRosterKey(rosterKey);
            participant.setParticipantNumber(generateNextNumber(eventId));

            try {
                signupParticipantMapper.insert(participant);
                replaceMembers(participant.getId(), normalizedAthleteIds);
                participant.setMembers(signupParticipantMemberMapper.findMemberInfos(participant.getId()));
                return participant;
            } catch (DuplicateKeyException e) {
                SignupParticipant saved = signupParticipantMapper.findByIdentity(eventId, unitId, type, participantName, rosterKey);
                if (saved != null) {
                    saved.setMembers(signupParticipantMemberMapper.findMemberInfos(saved.getId()));
                    return saved;
                }
            }
        }

        throw new IllegalStateException("生成参赛号码失败，请重试");
    }

    @Override
    public List<ParticipantMemberInfo> findMemberInfos(Long participantId) {
        if (participantId == null) {
            return List.of();
        }
        return signupParticipantMemberMapper.findMemberInfos(participantId);
    }

    @Override
    @Transactional
    public void deleteIfUnused(Long participantId) {
        if (participantId == null) {
            return;
        }
        if (signupDetailMapper.countByParticipantId(participantId) == 0) {
            signupParticipantMemberMapper.deleteByParticipantId(participantId);
            signupParticipantMapper.delete(participantId);
        }
    }

    private void replaceMembers(Long participantId, List<Long> athleteIds) {
        signupParticipantMemberMapper.deleteByParticipantId(participantId);
        for (int i = 0; i < athleteIds.size(); i++) {
            SignupParticipantMember member = new SignupParticipantMember();
            member.setParticipantId(participantId);
            member.setAthleteId(athleteIds.get(i));
            member.setMemberOrder(i + 1);
            signupParticipantMemberMapper.insert(member);
        }
    }

    private String generateNextNumber(Long eventId) {
        Integer maxNumber = signupParticipantMapper.findMaxNumberByEventId(eventId);
        int nextNumber = (maxNumber == null) ? 1 : maxNumber + 1;
        return String.format("%03d", nextNumber);
    }

    private List<Long> normalizeAthleteIds(List<Long> athleteIds) {
        if (athleteIds == null) {
            return new ArrayList<>();
        }
        return athleteIds.stream()
                .filter(id -> id != null)
                .distinct()
                .sorted(Comparator.naturalOrder())
                .collect(Collectors.toList());
    }

    private String buildRosterKey(List<Long> athleteIds) {
        return athleteIds.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private String normalizeType(String participantType) {
        if ("team".equals(participantType) || "mixed".equals(participantType)) {
            return participantType;
        }
        return "individual";
    }

    private String normalizeName(String name, String type, List<Long> athleteIds) {
        String trimmed = name == null ? "" : name.trim();
        if (!trimmed.isEmpty()) {
            return limitName(trimmed);
        }
        String suffix = athleteIds.stream().map(String::valueOf).collect(Collectors.joining("-"));
        if ("mixed".equals(type)) {
            return limitName("混双-" + suffix);
        }
        if ("team".equals(type)) {
            return limitName("团队-" + suffix);
        }
        return limitName("个人-" + suffix);
    }

    private String limitName(String name) {
        return name.length() <= 120 ? name : name.substring(0, 120);
    }
}
