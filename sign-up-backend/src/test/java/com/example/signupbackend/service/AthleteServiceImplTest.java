package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.SignupParticipantMapper;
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
    private SignupParticipantMapper signupParticipantMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private UserUnitBindingMapper bindingMapper;
    @InjectMocks
    private AthleteServiceImpl athleteService;

    @Test
    void batchCreateAcceptsMainlandIdCardAndDerivesBirthdate() {
        Athlete athlete = athlete("小明", "11010519491231002X");

        athleteService.batchCreate(List.of(athlete));

        ArgumentCaptor<Athlete> captor = ArgumentCaptor.forClass(Athlete.class);
        verify(athleteMapper).insert(captor.capture());
        Athlete saved = captor.getValue();
        assertEquals("11010519491231002X", saved.getIdCard());
        assertEquals("女", saved.getGender());
        assertEquals(LocalDate.of(1949, 12, 31), saved.getBirthdate());
    }

    @Test
    void batchCreateInSecondUnitCreatesOnlyAthleteArchive() {
        String idCard = "11010519491231002X";
        Athlete athlete = athlete("第二单位姓名", idCard);
        athlete.setUnitId(2L);
        athlete.setPhone("13900000002");
        doAnswer(invocation -> {
            Athlete saved = invocation.getArgument(0);
            saved.setId(20L);
            return null;
        }).when(athleteMapper).insert(any(Athlete.class));

        athleteService.batchCreate(List.of(athlete));

        verify(userMapper, never()).insert(any(User.class));
        verify(userMapper, never()).findByIdCard(idCard);
        verify(bindingMapper, never()).insert(any(UserUnitBinding.class));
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
        when(athleteMapper.findById(10L)).thenReturn(athlete);

        assertDoesNotThrow(() -> athleteService.createAthlete(athlete));

        ArgumentCaptor<Athlete> captor = ArgumentCaptor.forClass(Athlete.class);
        verify(athleteMapper).insert(captor.capture());
        assertEquals("H60673130", captor.getValue().getIdCard());
        assertEquals(LocalDate.of(2019, 2, 15), captor.getValue().getBirthdate());
    }

    @Test
    void createAthleteAcceptsAustralianPassportWithoutCreatingAccount() {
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
        when(athleteMapper.findById(10L)).thenReturn(athlete);

        athleteService.createAthlete(athlete);

        assertEquals("P1234567", athlete.getIdCard());
        assertEquals("AU", athlete.getIssuingCountry());
        verify(userMapper, never()).insert(any(User.class));
        verify(bindingMapper, never()).insert(any(UserUnitBinding.class));
    }

    @Test
    void createAthleteRejectsDuplicatePassportNumberInsideSameUnit() {
        Athlete existing = athlete("Existing", "P1234567");
        existing.setIdentityType(IdentityDocumentUtils.PASSPORT);
        existing.setIssuingCountry("NZ");
        Athlete athlete = athlete("Alice", "P1234567");
        athlete.setIdentityType(IdentityDocumentUtils.PASSPORT);
        athlete.setIssuingCountry("AU");
        athlete.setGender("女");
        athlete.setBirthdate(LocalDate.of(2012, 3, 4));
        when(athleteMapper.findByUnitIdAndIdCard(1L, "P1234567")).thenReturn(existing);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> athleteService.createAthlete(athlete));

        assertEquals("该运动员已存在于当前单位：P1234567", error.getMessage());
        verify(athleteMapper, never()).insert(any(Athlete.class));
    }

    @Test
    void createAthleteInSecondUnitDoesNotBindExistingAccount() {
        String idCard = "11010519491231002X";
        Athlete athlete = athlete("第二单位姓名", idCard);
        athlete.setUnitId(2L);
        athlete.setPhone("13900000002");

        doAnswer(invocation -> {
            Athlete saved = invocation.getArgument(0);
            saved.setId(20L);
            return null;
        }).when(athleteMapper).insert(any(Athlete.class));
        when(athleteMapper.findById(20L)).thenReturn(athlete);

        athleteService.createAthlete(athlete);

        verify(userMapper, never()).insert(any(User.class));
        verify(userMapper, never()).findByIdCard(idCard);
        verify(bindingMapper, never()).insert(any(UserUnitBinding.class));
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
    void updateAthleteDerivesMainlandGenderWithoutOverwritingAccount() {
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
        when(athleteMapper.findById(10L)).thenReturn(existing, payload);
        when(athleteMapper.update(payload)).thenReturn(1);

        Athlete updated = athleteService.updateAthlete(payload);

        assertEquals("女", updated.getGender());
        assertEquals("女", user.getGender());
        assertEquals("旧姓名", user.getRealName());
        verify(signupParticipantMapper).updateIndividualNamesByAthleteId(10L, "新姓名");
        verify(userMapper, never()).updateProfile(any(User.class));
    }

    @Test
    void updateAthleteDoesNotRewriteParticipantNamesWhenNameIsUnchanged() {
        String idCard = "11010519491231002X";
        Athlete existing = athlete("姓名未变", idCard);
        existing.setId(11L);
        existing.setUnitId(1L);
        existing.setGender("女");
        existing.setBirthdate(LocalDate.of(1949, 12, 31));

        Athlete payload = athlete("姓名未变", idCard);
        payload.setId(11L);
        payload.setUnitId(1L);
        payload.setGender("女");
        payload.setBirthdate(LocalDate.of(1949, 12, 31));

        when(athleteMapper.findById(11L)).thenReturn(existing, payload);
        when(athleteMapper.update(payload)).thenReturn(1);

        athleteService.updateAthlete(payload);

        verify(signupParticipantMapper, never()).updateIndividualNamesByAthleteId(any(), any());
    }

    @Test
    void updateAthleteRejectsChangingIdentityOrUnit() {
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

        when(athleteMapper.findById(10L)).thenReturn(existing);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> athleteService.updateAthlete(payload));

        assertEquals("不能将运动员档案移动到其他单位", error.getMessage());
        verify(athleteMapper, never()).update(any(Athlete.class));
    }

    @Test
    void deleteAthleteWithHistoryMarksArchiveRemovedInsteadOfDeletingIt() {
        Athlete athlete = athlete("有历史运动员", "11010519491231002X");
        athlete.setId(30L);
        athlete.setStatus("active");
        when(athleteMapper.findById(30L)).thenReturn(athlete);
        when(athleteMapper.countRetentionReferences(30L)).thenReturn(1);

        athleteService.deleteAthlete(30L);

        verify(bindingMapper).unbindActiveByAthleteId(30L, "单位移出运动员档案");
        verify(athleteMapper).markRemoved(30L, "单位移出运动员档案");
        verify(athleteMapper, never()).delete(30L);
    }

    @Test
    void deleteAthleteWithoutAnyReferencePhysicallyDeletesMistakenArchive() {
        Athlete athlete = athlete("误录运动员", "11010519491231002X");
        athlete.setId(31L);
        athlete.setStatus("active");
        when(athleteMapper.findById(31L)).thenReturn(athlete);
        when(athleteMapper.countRetentionReferences(31L)).thenReturn(0);

        athleteService.deleteAthlete(31L);

        verify(athleteMapper).delete(31L);
        verify(athleteMapper, never()).markRemoved(any(), any());
    }

    @Test
    void creatingPreviouslyRemovedArchiveReactivatesItWithoutCreatingAccount() {
        String idCard = "11010519491231002X";
        Athlete removed = athlete("旧档案", idCard);
        removed.setId(32L);
        removed.setStatus("removed");
        removed.setIdentityType(IdentityDocumentUtils.MAINLAND_ID_CARD);
        removed.setIssuingCountry("CN");
        Athlete incoming = athlete("旧档案", idCard);
        when(athleteMapper.findByUnitIdAndIdCard(1L, idCard)).thenReturn(removed);
        when(athleteMapper.findById(32L)).thenReturn(removed);

        athleteService.createAthlete(incoming);

        verify(athleteMapper).reactivate(32L);
        verify(athleteMapper, never()).insert(any(Athlete.class));
        verify(userMapper, never()).insert(any(User.class));
    }

    @Test
    void creatingPreviouslyRemovedArchiveWithDifferentNameRequiresManualVerification() {
        String idCard = "11010519491231002X";
        Athlete removed = athlete("旧档案", idCard);
        removed.setId(33L);
        removed.setStatus("removed");
        removed.setIdentityType(IdentityDocumentUtils.MAINLAND_ID_CARD);
        removed.setIssuingCountry("CN");
        Athlete incoming = athlete("新姓名", idCard);
        when(athleteMapper.findByUnitIdAndIdCard(1L, idCard)).thenReturn(removed);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> athleteService.createAthlete(incoming));

        assertEquals("该证件号存在姓名不一致的已移出档案，请先人工核验，不会自动恢复", error.getMessage());
        verify(athleteMapper, never()).reactivate(33L);
        verify(athleteMapper, never()).insert(any(Athlete.class));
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
