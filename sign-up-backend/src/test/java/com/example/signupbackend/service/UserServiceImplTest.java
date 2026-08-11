package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserIdentityChangeLog;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserIdentityChangeLogMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.impl.UserServiceImpl;
import com.example.signupbackend.utils.IdentityDocumentUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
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
    @Mock
    private UserIdentityChangeLogMapper identityChangeLogMapper;
    @InjectMocks
    private UserServiceImpl userService;

    @Test
    void backendCreateCannotCreateAthleteAccountAndAlwaysUsesPhoneAsStaffUsername() {
        User athlete = new User();
        athlete.setRole("user");
        athlete.setUserType("athlete");
        athlete.setPhone("13900000001");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> userService.createUser(athlete));

        assertEquals("运动员和单位账号必须由本人注册或单位申请流程创建", error.getMessage());
        verify(userMapper, never()).insert(any(User.class));

        User staff = new User();
        staff.setUsername("arbitrary-name");
        staff.setPassword("secret");
        staff.setRole("organizer");
        staff.setPhone("13900000002");

        userService.createUser(staff);

        assertEquals("13900000002", staff.getUsername());
        verify(userMapper).insert(staff);
    }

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
        when(athleteMapper.findById(12L)).thenReturn(athlete);

        userService.updateCurrentUserInfo(payload, currentUser);

        assertEquals("Alice Chen", athlete.getName());
        assertEquals(IdentityDocumentUtils.PASSPORT, athlete.getIdentityType());
        assertEquals("AU", athlete.getIssuingCountry());
        verify(athleteMapper).update(athlete);
    }

    @Test
    void identityChangeUnbindsAthleteAndKeepsExistingArchiveUntouched() {
        String oldIdCard = "11010519491231002X";
        String newIdCard = "500101201001010018";
        User currentUser = new User();
        currentUser.setId(103L);
        currentUser.setEnabled(1);

        User storedUser = new User();
        storedUser.setId(103L);
        storedUser.setUsername(oldIdCard);
        storedUser.setNickname("小明");
        storedUser.setRealName("旧姓名");
        storedUser.setPhone("13900000001");
        storedUser.setIdCard(oldIdCard);
        storedUser.setIdentityType(IdentityDocumentUtils.MAINLAND_ID_CARD);
        storedUser.setIssuingCountry("CN");
        storedUser.setGender("女");
        storedUser.setBirthdate(LocalDate.of(1949, 12, 31));
        storedUser.setRole("user");
        storedUser.setUserType("athlete");

        User payload = new User();
        payload.setNickname("小明");
        payload.setRealName("新姓名");
        payload.setPhone("13900000001");
        payload.setIdCard(newIdCard);
        payload.setGender("男");
        payload.setBirthdate(LocalDate.of(2010, 1, 1));

        when(userMapper.findById(103L)).thenReturn(storedUser);
        when(bindingMapper.unbindActiveByUserId(103L, "用户自助更正证件信息")).thenReturn(2);
        doAnswer(invocation -> {
            UserIdentityChangeLog log = invocation.getArgument(0);
            log.setId(1L);
            return null;
        }).when(identityChangeLogMapper).insert(any(UserIdentityChangeLog.class));

        User updated = userService.updateCurrentUserInfo(payload, currentUser);

        assertEquals(newIdCard, updated.getIdCard());
        assertEquals("13900000001", updated.getUsername());
        assertEquals(2, updated.getReleasedBindingCount());
        assertTrue(updated.getReLoginRequired());
        verify(bindingMapper).unbindActiveByUserId(103L, "用户自助更正证件信息");
        verify(userMapper).updateUnitId(103L, null);
        verify(athleteMapper, never()).update(any(Athlete.class));
        ArgumentCaptor<UserIdentityChangeLog> logCaptor = ArgumentCaptor.forClass(UserIdentityChangeLog.class);
        verify(identityChangeLogMapper).insert(logCaptor.capture());
        assertEquals(oldIdCard, logCaptor.getValue().getOldIdCard());
        assertEquals(newIdCard, logCaptor.getValue().getNewIdCard());
        verify(identityChangeLogMapper).updateReleasedBindingCount(1L, 2);
    }

    @Test
    void backendUserEditCannotOverwriteIdentityOrUnitBinding() {
        String existingIdCard = "11010519491231002X";
        User existing = new User();
        existing.setId(104L);
        existing.setUsername("13900000001");
        existing.setPassword("secret");
        existing.setNickname("运动员");
        existing.setPhone("13900000001");
        existing.setIdCard(existingIdCard);
        existing.setIdentityType(IdentityDocumentUtils.MAINLAND_ID_CARD);
        existing.setIssuingCountry("CN");
        existing.setGender("女");
        existing.setBirthdate(LocalDate.of(1949, 12, 31));
        existing.setRole("user");
        existing.setUserType("athlete");
        existing.setEnabled(1);
        existing.setUnitId(2L);

        User identityOverwrite = new User();
        identityOverwrite.setId(104L);
        identityOverwrite.setUsername("13900000001");
        identityOverwrite.setIdCard("500101201001010018");
        identityOverwrite.setUnitId(99L);

        when(userMapper.findById(104L)).thenReturn(existing);

        assertThrows(IllegalArgumentException.class, () -> userService.updateUser(identityOverwrite));
        verify(userMapper, never()).update(any(User.class));

        User bindingOverwrite = new User();
        bindingOverwrite.setId(104L);
        bindingOverwrite.setUsername("13900000001");
        bindingOverwrite.setNickname("新昵称");
        bindingOverwrite.setPhone("13900000001");
        bindingOverwrite.setIdCard(existingIdCard);
        bindingOverwrite.setUnitId(99L);

        userService.updateUser(bindingOverwrite);

        ArgumentCaptor<User> updateCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).update(updateCaptor.capture());
        assertEquals(2L, updateCaptor.getValue().getUnitId());
        assertEquals(existingIdCard, updateCaptor.getValue().getIdCard());
    }
}
