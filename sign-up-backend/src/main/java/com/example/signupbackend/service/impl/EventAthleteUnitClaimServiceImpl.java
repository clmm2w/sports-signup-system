package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.EventAthleteUnitClaim;
import com.example.signupbackend.mapper.EventAthleteUnitClaimMapper;
import com.example.signupbackend.service.EventAthleteUnitClaimService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Service
public class EventAthleteUnitClaimServiceImpl implements EventAthleteUnitClaimService {
    @Autowired
    private EventAthleteUnitClaimMapper claimMapper;

    @Override
    public void claim(Long eventId, Long unitId, List<Athlete> athletes) {
        identityKeys(athletes).forEach(identityKey -> claimOne(eventId, unitId, identityKey));
    }

    @Override
    public void releaseIfUnused(Long eventId, Long unitId, List<Athlete> athletes) {
        identityKeys(athletes).forEach(identityKey -> releaseOneIfUnused(eventId, unitId, identityKey));
    }

    private void claimOne(Long eventId, Long unitId, String identityKey) {
        claimMapper.insertIgnore(eventId, identityKey, unitId);
        EventAthleteUnitClaim claim = claimMapper.findForUpdate(eventId, identityKey);
        Long otherEffectiveUnit = claimMapper.findOtherEffectiveUnit(eventId, unitId, identityKey);
        if (otherEffectiveUnit != null) {
            throw new IllegalArgumentException("该运动员已代表其他单位参加当前赛事：" + identityKey);
        }
        if (claim == null || Objects.equals(claim.getUnitId(), unitId)) {
            return;
        }
        if (claimMapper.countEffectiveRepresentation(eventId, claim.getUnitId(), identityKey) > 0) {
            throw new IllegalArgumentException("该运动员已代表其他单位参加当前赛事：" + identityKey);
        }
        claimMapper.updateUnit(claim.getId(), unitId);
    }

    private void releaseOneIfUnused(Long eventId, Long unitId, String identityKey) {
        EventAthleteUnitClaim claim = claimMapper.findForUpdate(eventId, identityKey);
        if (claim == null || !Objects.equals(claim.getUnitId(), unitId)) {
            return;
        }
        if (claimMapper.countEffectiveRepresentation(eventId, unitId, identityKey) == 0) {
            claimMapper.delete(claim.getId());
        }
    }

    private List<String> identityKeys(List<Athlete> athletes) {
        if (athletes == null) {
            return List.of();
        }
        return athletes.stream()
                .filter(Objects::nonNull)
                .map(Athlete::getIdCard)
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .distinct()
                .sorted()
                .toList();
    }
}
