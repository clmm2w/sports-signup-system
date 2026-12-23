package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.EventAthleteUnitClaim;
import com.example.signupbackend.mapper.EventAthleteUnitClaimMapper;
import com.example.signupbackend.service.EventAthleteUnitClaimService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

@Service
public class EventAthleteUnitClaimServiceImpl implements EventAthleteUnitClaimService {
    @Autowired
    private EventAthleteUnitClaimMapper claimMapper;

    @Value("${app.signup.intention-enabled:false}")
    private boolean signupIntentionEnabled;

    @Override
    public void claim(Long eventId, Long unitId, List<Athlete> athletes) {
        athleteNamesByIdentity(athletes).forEach((identityKey, name) -> claimOne(eventId, unitId, identityKey, name));
    }

    @Override
    public void releaseIfUnused(Long eventId, Long unitId, List<Athlete> athletes) {
        athleteNamesByIdentity(athletes).keySet().forEach(identityKey -> releaseOneIfUnused(eventId, unitId, identityKey));
    }

    private void claimOne(Long eventId, Long unitId, String identityKey, String name) {
        claimMapper.insertIgnore(eventId, identityKey, unitId);
        EventAthleteUnitClaim claim = claimMapper.findForUpdate(eventId, identityKey);
        Long otherEffectiveUnit = claimMapper.findOtherEffectiveUnit(eventId, unitId, identityKey, signupIntentionEnabled);
        if (otherEffectiveUnit != null) {
            throw representationConflict(name);
        }
        if (claim == null || Objects.equals(claim.getUnitId(), unitId)) {
            return;
        }
        if (claimMapper.countEffectiveRepresentation(eventId, claim.getUnitId(), identityKey, signupIntentionEnabled) > 0) {
            throw representationConflict(name);
        }
        claimMapper.updateUnit(claim.getId(), unitId);
    }

    private IllegalArgumentException representationConflict(String name) {
        String displayName = name == null || name.isBlank() ? "该运动员" : "运动员「" + name + "」";
        return new IllegalArgumentException(displayName + "已代表其他单位参加当前赛事，请核对参赛名单");
    }

    private void releaseOneIfUnused(Long eventId, Long unitId, String identityKey) {
        EventAthleteUnitClaim claim = claimMapper.findForUpdate(eventId, identityKey);
        if (claim == null || !Objects.equals(claim.getUnitId(), unitId)) {
            return;
        }
        if (claimMapper.countEffectiveRepresentation(eventId, unitId, identityKey, signupIntentionEnabled) == 0) {
            claimMapper.delete(claim.getId());
        }
    }

    private Map<String, String> athleteNamesByIdentity(List<Athlete> athletes) {
        Map<String, String> identities = new TreeMap<>();
        if (athletes != null) {
            for (Athlete athlete : athletes) {
                if (athlete != null && athlete.getIdCard() != null && !athlete.getIdCard().isBlank()) {
                    identities.putIfAbsent(athlete.getIdCard().trim(), athlete.getName());
                }
            }
        }
        return identities;
    }
}
