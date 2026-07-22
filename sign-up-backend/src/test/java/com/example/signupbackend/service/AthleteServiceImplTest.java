package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.impl.AthleteServiceImpl;
import com.example.signupbackend.utils.IdentityDocumentUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AthleteServiceImplTest {
    @Mock
    private AthleteMapper athleteMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private UserUnitBindingMapper bindingMapper;
    @InjectMocks
    private AthleteServiceImpl athleteService;

    @Test
    void batchCreateAcceptsMainlandIdCardAndDerivesBirthdate() {
        Athlete athlete = athlete("小明", "11010519491231002X");
        doAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(100L);
            return null;
        }).when(userMapper).insert(any(User.class));

        athleteService.batchCreate(List.of(athlete));

        ArgumentCaptor<Athlete> captor = ArgumentCaptor.forClass(Athlete.class);
        verify(athleteMapper).insert(captor.capture());
        Athlete saved = captor.getValue();
        assertEquals("11010519491231002X", saved.getIdCard());
        assertEquals("女", saved.getGender());
        assertEquals(LocalDate.of(1949, 12, 31), saved.getBirthdate());
    }

    @Test
    void batchCreateRejectsHongKongIdCardEvenWhenBirthdateProvided() {
        Athlete athlete = athlete("小港", "A123456(3)");
        athlete.setGender("男");
        athlete.setBirthdate(LocalDate.of(2010, 1, 1));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> athleteService.batchCreate(List.of(athlete)));

        assertEquals("批量导入仅支持大陆居民身份证", error.getMessage());
        verify(athleteMapper, never()).insert(any(Athlete.class));
    }

    @Test
    void batchCreateRejectsMacauIdCardEvenWhenBirthdateProvided() {
        Athlete athlete = athlete("小澳", "1/234567/8");
        athlete.setGender("女");
        athlete.setBirthdate(LocalDate.of(2011, 2, 2));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> athleteService.batchCreate(List.of(athlete)));

        assertEquals("批量导入仅支持大陆居民身份证", error.getMessage());
        verify(athleteMapper, never()).insert(any(Athlete.class));
    }

    @Test
    void batchCreateRejectsHomeReturnPermitEvenWhenBirthdateProvided() {
        Athlete athlete = athlete("小港", "H60673130");
        athlete.setGender("男");
        athlete.setBirthdate(LocalDate.of(2019, 2, 15));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> athleteService.batchCreate(List.of(athlete)));

        assertEquals("批量导入仅支持大陆居民身份证", error.getMessage());
        verify(athleteMapper, never()).insert(any(Athlete.class));
    }

    @Test
    void createAthleteStillAcceptsHongKongIdCardWhenProfileFieldsProvided() {
        Athlete athlete = athlete("小港", "A123456(3)");
        athlete.setGender("男");
        athlete.setBirthdate(LocalDate.of(2010, 1, 1));
        doAnswer(invocation -> {
            Athlete saved = invocation.getArgument(0);
            saved.setId(10L);
            return null;
        }).when(athleteMapper).insert(any(Athlete.class));
        doAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(100L);
            return null;
        }).when(userMapper).insert(any(User.class));
        when(athleteMapper.findById(10L)).thenReturn(athlete);

        assertDoesNotThrow(() -> athleteService.createAthlete(athlete));

        ArgumentCaptor<Athlete> captor = ArgumentCaptor.forClass(Athlete.class);
        verify(athleteMapper).insert(captor.capture());
        assertEquals("A1234563", captor.getValue().getIdCard());
        assertEquals(LocalDate.of(2010, 1, 1), captor.getValue().getBirthdate());
    }

    @Test
    void createAthleteAcceptsHomeReturnPermitWhenProfileFieldsProvided() {
        Athlete athlete = athlete("邱奕诚", "H60673130");
        athlete.setGender("男");
        athlete.setBirthdate(LocalDate.of(2019, 2, 15));
        doAnswer(invocation -> {
            Athlete saved = invocation.getArgument(0);
            saved.setId(10L);
            return null;
        }).when(athleteMapper).insert(any(Athlete.class));
        doAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(100L);
            return null;
        }).when(userMapper).insert(any(User.class));
        when(athleteMapper.findById(10L)).thenReturn(athlete);

        assertDoesNotThrow(() -> athleteService.createAthlete(athlete));

        ArgumentCaptor<Athlete> captor = ArgumentCaptor.forClass(Athlete.class);
        verify(athleteMapper).insert(captor.capture());
        assertEquals("H60673130", captor.getValue().getIdCard());
        assertEquals(LocalDate.of(2019, 2, 15), captor.getValue().getBirthdate());
    }

    @Test
    void createAthleteAcceptsAustralianPassportAndCreatesMatchingAccount() {
        Athlete athlete = athlete("Alice", "p 1234567");
        athlete.setIdentityType(IdentityDocumentUtils.PASSPORT);
        athlete.setIssuingCountry("au");
        athlete.setGender("女");
        athlete.setBirthdate(LocalDate.of(2012, 3, 4));
        doAnswer(invocation -> {
            Athlete saved = invocation.getArgument(0);
            saved.setId(10L);
            return null;
        }).when(athleteMapper).insert(any(Athlete.class));
        doAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(100L);
            return null;
        }).when(userMapper).insert(any(User.class));
        when(athleteMapper.findById(10L)).thenReturn(athlete);

        athleteService.createAthlete(athlete);

        assertEquals("P1234567", athlete.getIdCard());
        assertEquals("AU", athlete.getIssuingCountry());
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(userCaptor.capture());
        assertEquals("P1234567", userCaptor.getValue().getUsername());
        assertEquals(IdentityDocumentUtils.PASSPORT, userCaptor.getValue().getIdentityType());
        assertEquals("AU", userCaptor.getValue().getIssuingCountry());
    }

    @Test
    void createAthleteRejectsDuplicatePassportNumberAcrossCountries() {
        Athlete existing = athlete("Existing", "P1234567");
        existing.setIdentityType(IdentityDocumentUtils.PASSPORT);
        existing.setIssuingCountry("NZ");
        Athlete athlete = athlete("Alice", "P1234567");
        athlete.setIdentityType(IdentityDocumentUtils.PASSPORT);
        athlete.setIssuingCountry("AU");
        athlete.setGender("女");
        athlete.setBirthdate(LocalDate.of(2012, 3, 4));
        when(athleteMapper.findByIdCard("P1234567")).thenReturn(existing);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> athleteService.createAthlete(athlete));

        assertEquals("证件号已存在：P1234567", error.getMessage());
        verify(athleteMapper, never()).insert(any(Athlete.class));
    }

    @Test
    void batchCreateRejectsPassportEvenWhenTypeAndCountryAreProvided() {
        Athlete athlete = athlete("Alice", "P1234567");
        athlete.setIdentityType(IdentityDocumentUtils.PASSPORT);
        athlete.setIssuingCountry("AU");
        athlete.setGender("女");
        athlete.setBirthdate(LocalDate.of(2012, 3, 4));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> athleteService.batchCreate(List.of(athlete)));

        assertEquals("批量导入仅支持大陆居民身份证", error.getMessage());
        verify(athleteMapper, never()).insert(any(Athlete.class));
    }

    @Test
    void updateAthleteDerivesMainlandGenderAndSyncsLinkedAccount() {
        String idCard = "11010519491231002X";
        Athlete existing = athlete("旧姓名", idCard);
        existing.setId(10L);
        existing.setUnitId(1L);
        existing.setGender("女");
        existing.setBirthdate(LocalDate.of(1949, 12, 31));

        Athlete payload = athlete("新姓名", idCard);
        payload.setId(10L);
        payload.setUnitId(1L);
        payload.setPhone("13900000001");
        payload.setGender("男");
        payload.setBirthdate(LocalDate.of(1949, 12, 31));

        User user = linkedUser(100L, idCard, 1L);
        UserUnitBinding binding = binding(200L, user.getId(), payload.getId(), 1L);
        when(athleteMapper.findById(10L)).thenReturn(existing, payload);
        when(athleteMapper.findByIdCard(idCard)).thenReturn(existing);
        when(athleteMapper.update(payload)).thenReturn(1);
        when(bindingMapper.findActiveByAthleteId(10L)).thenReturn(binding);
        when(userMapper.findById(100L)).thenReturn(user);
        when(userMapper.findByIdCard(idCard)).thenReturn(user);

        Athlete updated = athleteService.updateAthlete(payload);

        assertEquals("女", updated.getGender());
        assertEquals("女", user.getGender());
        assertEquals("新姓名", user.getRealName());
        assertEquals("13900000001", user.getPhone());
        verify(userMapper).updateProfile(user);
    }

    @Test
    void updateAthleteKeepsLinkedLoginAndUnitBindingConsistent() {
        String oldIdCard = "11010519491231002X";
        String newIdCard = "110105194912310011";
        Athlete existing = athlete("旧姓名", oldIdCard);
        existing.setId(10L);
        existing.setUnitId(1L);
        existing.setGender("女");
        existing.setBirthdate(LocalDate.of(1949, 12, 31));

        Athlete payload = athlete("新姓名", newIdCard);
        payload.setId(10L);
        payload.setUnitId(2L);
        payload.setPhone("13900000002");
        payload.setGender("女");
        payload.setBirthdate(LocalDate.of(1949, 12, 31));

        User user = linkedUser(100L, oldIdCard, 1L);
        UserUnitBinding binding = binding(200L, user.getId(), payload.getId(), 1L);
        when(athleteMapper.findById(10L)).thenReturn(existing, payload);
        when(athleteMapper.update(payload)).thenReturn(1);
        when(bindingMapper.findActiveByAthleteId(10L)).thenReturn(binding);
        when(userMapper.findById(100L)).thenReturn(user);

        athleteService.updateAthlete(payload);

        assertEquals(newIdCard, user.getUsername());
        assertEquals(newIdCard, user.getIdCard());
        assertEquals("男", user.getGender());
        assertEquals(2L, user.getUnitId());
        verify(userMapper).updateProfile(user);
        verify(bindingMapper).updateUnitId(200L, 2L);
    }

    private Athlete athlete(String name, String idCard) {
        Athlete athlete = new Athlete();
        athlete.setUnitId(1L);
        athlete.setName(name);
        athlete.setIdCard(idCard);
        return athlete;
    }

    private User linkedUser(Long id, String idCard, Long unitId) {
        User user = new User();
        user.setId(id);
        user.setUsername(idCard);
        user.setNickname("运动员");
        user.setRealName("旧姓名");
        user.setIdCard(idCard);
        user.setGender("女");
        user.setBirthdate(LocalDate.of(1949, 12, 31));
        user.setRole("user");
        user.setUserType("athlete");
        user.setUnitId(unitId);
        user.setEnabled(1);
        return user;
    }

    private UserUnitBinding binding(Long id, Long userId, Long athleteId, Long unitId) {
        UserUnitBinding binding = new UserUnitBinding();
        binding.setId(id);
        binding.setUserId(userId);
        binding.setAthleteId(athleteId);
        binding.setUnitId(unitId);
        binding.setStatus("active");
        return binding;
    }
}
