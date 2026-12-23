package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.EventAthleteUnitClaim;
import com.example.signupbackend.mapper.EventAthleteUnitClaimMapper;
import com.example.signupbackend.service.impl.EventAthleteUnitClaimServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventAthleteUnitClaimServiceImplTest {
    private static final String ID_CARD = "11010519491231002X";

    @Mock
    private EventAthleteUnitClaimMapper claimMapper;
    @InjectMocks
    private EventAthleteUnitClaimServiceImpl service;

    @Test
    void rejectsIdentityAlreadyRepresentingAnotherUnit() {
        EventAthleteUnitClaim claim = claim(1L, 1L);
        when(claimMapper.findForUpdate(8L, ID_CARD)).thenReturn(claim);
        when(claimMapper.findOtherEffectiveUnit(8L, 2L, ID_CARD, false)).thenReturn(1L);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.claim(8L, 2L, List.of(athlete())));

        assertEquals("该运动员已代表其他单位参加当前赛事，请核对参赛名单", error.getMessage());
    }

    @Test
    void reassignsStaleClaimWhenNoEffectiveRegistrationRemains() {
        EventAthleteUnitClaim claim = claim(1L, 1L);
        when(claimMapper.findForUpdate(8L, ID_CARD)).thenReturn(claim);
        when(claimMapper.findOtherEffectiveUnit(8L, 2L, ID_CARD, false)).thenReturn(null);
        when(claimMapper.countEffectiveRepresentation(8L, 1L, ID_CARD, false)).thenReturn(0);

        service.claim(8L, 2L, List.of(athlete()));

        verify(claimMapper).updateUnit(1L, 2L);
    }

    @Test
    void releasesClaimAfterLastEffectiveRegistrationEnds() {
        EventAthleteUnitClaim claim = claim(1L, 2L);
        when(claimMapper.findForUpdate(8L, ID_CARD)).thenReturn(claim);
        when(claimMapper.countEffectiveRepresentation(8L, 2L, ID_CARD, false)).thenReturn(0);

        service.releaseIfUnused(8L, 2L, List.of(athlete()));

        verify(claimMapper).delete(1L);
    }

    private Athlete athlete() {
        Athlete athlete = new Athlete();
        athlete.setIdCard(ID_CARD);
        return athlete;
    }

    private EventAthleteUnitClaim claim(Long id, Long unitId) {
        EventAthleteUnitClaim claim = new EventAthleteUnitClaim();
        claim.setId(id);
        claim.setEventId(8L);
        claim.setIdentityKey(ID_CARD);
        claim.setUnitId(unitId);
        return claim;
    }
}
