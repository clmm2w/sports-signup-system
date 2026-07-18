package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.impl.AthleteServiceImpl;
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

    private Athlete athlete(String name, String idCard) {
        Athlete athlete = new Athlete();
        athlete.setUnitId(1L);
        athlete.setName(name);
        athlete.setIdCard(idCard);
        return athlete;
    }
}
