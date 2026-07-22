package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.impl.UserServiceImpl;
import com.example.signupbackend.utils.IdentityDocumentUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {
    @Mock
    private UserMapper userMapper;
    @Mock
    private AthleteMapper athleteMapper;
    @Mock
    private UserUnitBindingMapper bindingMapper;
    @InjectMocks
    private UserServiceImpl userService;

    @Test
    void updateCurrentUserInfoSyncsRealNameToBoundAthlete() {
        String idCard = "11010519491231002X";
        User currentUser = new User();
        currentUser.setId(100L);
        currentUser.setEnabled(1);

        User storedUser = new User();
        storedUser.setId(100L);
        storedUser.setUsername(idCard);
        storedUser.setNickname("小明");
        storedUser.setRealName("旧姓名");
        storedUser.setPhone("13900000001");
        storedUser.setIdCard(idCard);
        storedUser.setGender("女");
        storedUser.setBirthdate(LocalDate.of(1949, 12, 31));
        storedUser.setRole("user");
        storedUser.setUserType("athlete");

        User payload = new User();
        payload.setNickname("小明");
        payload.setRealName("新姓名");
        payload.setPhone("13900000001");
        payload.setIdCard(idCard);
        payload.setGender("女");
        payload.setBirthdate(LocalDate.of(1949, 12, 31));

        Athlete athlete = new Athlete();
        athlete.setId(10L);
        athlete.setUnitId(1L);
        athlete.setName("旧姓名");
        athlete.setIdCard(idCard);
        athlete.setGender("女");
        athlete.setBirthdate(LocalDate.of(1949, 12, 31));

        UserUnitBinding binding = new UserUnitBinding();
        binding.setUserId(100L);
        binding.setAthleteId(10L);
        binding.setUnitId(1L);

        when(userMapper.findById(100L)).thenReturn(storedUser);
        when(userMapper.findByPhone("13900000001")).thenReturn(storedUser);
        when(userMapper.findByIdCard(idCard)).thenReturn(storedUser);
        when(bindingMapper.findActiveByUserId(100L)).thenReturn(binding);
        when(athleteMapper.findByIdCard(idCard)).thenReturn(athlete);
        when(athleteMapper.findById(10L)).thenReturn(athlete);

        userService.updateCurrentUserInfo(payload, currentUser);

        assertEquals("新姓名", athlete.getName());
        verify(athleteMapper).update(athlete);
        verify(userMapper).updateProfile(storedUser);
    }

    @Test
    void updateCurrentUserInfoMovesPhoneBasedLoginToNewPhone() {
        User currentUser = new User();
        currentUser.setId(101L);
        currentUser.setEnabled(1);

        User storedUser = new User();
        storedUser.setId(101L);
        storedUser.setUsername("19002837462");
        storedUser.setNickname("报名方");
        storedUser.setRealName("报名方");
        storedUser.setPhone("19002837462");
        storedUser.setRole("user");
        storedUser.setUserType("unit_admin");

        User payload = new User();
        payload.setNickname("报名方");
        payload.setRealName("报名方");
        payload.setPhone("19002837463");

        when(userMapper.findById(101L)).thenReturn(storedUser);

        User updated = userService.updateCurrentUserInfo(payload, currentUser);

        assertEquals("19002837463", updated.getPhone());
        assertEquals("19002837463", updated.getUsername());
        verify(userMapper).updateProfile(storedUser);
    }

    @Test
    void updateCurrentUserInfoKeepsPassportIdentityAndSyncsAthlete() {
        User currentUser = new User();
        currentUser.setId(102L);
        currentUser.setEnabled(1);

        User storedUser = new User();
        storedUser.setId(102L);
        storedUser.setUsername("P1234567");
        storedUser.setNickname("Alice");
        storedUser.setRealName("Alice");
        storedUser.setIdentityType(IdentityDocumentUtils.PASSPORT);
        storedUser.setIssuingCountry("AU");
        storedUser.setIdCard("P1234567");
        storedUser.setGender("女");
        storedUser.setBirthdate(LocalDate.of(2012, 3, 4));
        storedUser.setRole("user");
        storedUser.setUserType("athlete");

        User payload = new User();
        payload.setNickname("Alice");
        payload.setRealName("Alice Chen");
        payload.setIdCard("p 1234567");
        payload.setGender("女");
        payload.setBirthdate(LocalDate.of(2012, 3, 4));

        Athlete athlete = new Athlete();
        athlete.setId(12L);
        athlete.setName("Alice");
        athlete.setIdentityType(IdentityDocumentUtils.PASSPORT);
        athlete.setIssuingCountry("AU");
        athlete.setIdCard("P1234567");

        UserUnitBinding binding = new UserUnitBinding();
        binding.setUserId(102L);
        binding.setAthleteId(12L);

        when(userMapper.findById(102L)).thenReturn(storedUser);
        when(userMapper.findByIdCard("P1234567")).thenReturn(storedUser);
        when(bindingMapper.findActiveByUserId(102L)).thenReturn(binding);
        when(athleteMapper.findByIdCard("P1234567")).thenReturn(athlete);
        when(athleteMapper.findById(12L)).thenReturn(athlete);

        userService.updateCurrentUserInfo(payload, currentUser);

        assertEquals("Alice Chen", athlete.getName());
        assertEquals(IdentityDocumentUtils.PASSPORT, athlete.getIdentityType());
        assertEquals("AU", athlete.getIssuingCountry());
        verify(athleteMapper).update(athlete);
    }
}
