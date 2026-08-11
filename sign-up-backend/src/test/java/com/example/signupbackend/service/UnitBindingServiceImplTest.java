package com.example.signupbackend.service;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.impl.UnitBindingServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UnitBindingServiceImplTest {
    @Mock
    private UserUnitBindingMapper bindingMapper;
    @Mock
    private UserMapper userMapper;
    @InjectMocks
    private UnitBindingServiceImpl service;

    @Test
    void athleteCanSelectOneOfMultipleActiveUnits() {
        User user = athleteUser(10L, 1L);
        UserUnitBinding binding = binding(22L, 10L, 2L);
        when(bindingMapper.findById(22L)).thenReturn(binding);

        UserUnitBinding selected = service.select(22L, user);

        assertEquals(2L, selected.getUnitId());
        verify(userMapper).updateUnitId(10L, 2L);
    }

    @Test
    void unbindingCurrentUnitSelectsRemainingActiveUnitWithoutDeletingRoster() {
        User user = athleteUser(10L, 1L);
        UserUnitBinding current = binding(21L, 10L, 1L);
        current.setAthleteId(101L);
        UserUnitBinding fallback = binding(22L, 10L, 2L);
        when(bindingMapper.findById(21L)).thenReturn(current);
        when(bindingMapper.findActiveByUserIdExcluding(10L, 21L)).thenReturn(fallback);

        service.unbind(21L, "test", user);

        verify(bindingMapper).unbindById(21L, "test");
        verify(userMapper).updateUnitId(10L, 2L);
    }

    private User athleteUser(Long id, Long unitId) {
        User user = new User();
        user.setId(id);
        user.setUnitId(unitId);
        user.setRole("user");
        user.setUserType("athlete");
        user.setEnabled(1);
        return user;
    }

    private UserUnitBinding binding(Long id, Long userId, Long unitId) {
        UserUnitBinding binding = new UserUnitBinding();
        binding.setId(id);
        binding.setUserId(userId);
        binding.setUnitId(unitId);
        binding.setStatus("active");
        return binding;
    }
}
