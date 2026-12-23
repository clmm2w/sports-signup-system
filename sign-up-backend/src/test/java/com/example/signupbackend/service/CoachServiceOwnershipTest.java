package com.example.signupbackend.service;

import com.example.signupbackend.entity.Coach;
import com.example.signupbackend.mapper.CoachMapper;
import com.example.signupbackend.service.impl.CoachServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoachServiceOwnershipTest {
    @Test void unitCannotBeChangedThroughServiceUpdate() {
        CoachMapper mapper = mock(CoachMapper.class);
        CoachServiceImpl service = new CoachServiceImpl();
        ReflectionTestUtils.setField(service, "coachMapper", mapper);
        Coach stored = new Coach(); stored.setId(1L); stored.setUnitId(20L);
        when(mapper.findById(1L)).thenReturn(stored);
        Coach request = new Coach(); request.setId(1L); request.setUnitId(21L);
        assertThrows(IllegalArgumentException.class, () -> service.updateCoach(request));
        verify(mapper, never()).update(any());
    }
}
