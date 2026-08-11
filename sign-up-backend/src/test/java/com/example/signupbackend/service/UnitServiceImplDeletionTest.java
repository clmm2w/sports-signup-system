package com.example.signupbackend.service;

import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.CoachMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitJoinRequestMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.impl.UnitServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UnitServiceImplDeletionTest {
    @Mock private UnitMapper unitMapper;
    @Mock private AthleteMapper athleteMapper;
    @Mock private CoachMapper coachMapper;
    @Mock private SignupMapper signupMapper;
    @Mock private UserUnitBindingMapper bindingMapper;
    @Mock private UnitJoinRequestMapper joinRequestMapper;
    @Mock private UserMapper userMapper;
    @InjectMocks private UnitServiceImpl unitService;

    @Test
    void deleteUnitRefusesToEraseAnyUnitWithAthleteArchives() {
        when(athleteMapper.countAllByUnitId(9L)).thenReturn(1);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> unitService.deleteUnit(9L));

        assertEquals("单位仍有关联业务数据，不能物理删除；请保留单位以保护运动员档案和历史记录", error.getMessage());
        verify(unitMapper, never()).delete(9L);
    }

    @Test
    void deleteUnitOnlyDeletesCompletelyEmptyUnit() {
        unitService.deleteUnit(10L);

        verify(unitMapper).delete(10L);
    }
}
