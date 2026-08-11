package com.example.signupbackend.service;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.UnitJoinAuditRequest;
import com.example.signupbackend.entity.UnitJoinRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.UnitJoinRequestMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.impl.UnitJoinRequestServiceImpl;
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
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UnitJoinRequestServiceImplTest {
    private static final String ID_CARD = "11010519491231002X";

    @Mock
    private UnitJoinRequestMapper requestMapper;
    @Mock
    private UserUnitBindingMapper bindingMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private UnitMapper unitMapper;
    @Mock
    private AthleteMapper athleteMapper;
    @InjectMocks
    private UnitJoinRequestServiceImpl service;

    @Test
    void approvalCreatesUnitScopedAthleteAndReusesApplicantAccount() {
        UnitJoinRequest request = new UnitJoinRequest();
        request.setId(30L);
        request.setUserId(100L);
        request.setUnitId(2L);
        request.setApplicantName("申请姓名");
        request.setIdCard(ID_CARD);
        request.setPhone("13900000002");
        request.setStatus("pending");

        User applicant = athleteUser(100L, null);
        User reviewer = athleteUser(200L, 2L);
        reviewer.setUserType("unit_admin");
        UnitJoinAuditRequest audit = new UnitJoinAuditRequest();
        audit.setStatus("approved");
        audit.setName("第二单位姓名");
        audit.setIdCard(ID_CARD);
        audit.setPhone("13900000002");
        audit.setGender("女");
        audit.setBirthdate(LocalDate.of(1949, 12, 31));

        when(requestMapper.findById(30L)).thenReturn(request);
        when(requestMapper.claimPendingForApproval(30L, 200L)).thenReturn(1);
        when(userMapper.findById(100L)).thenReturn(applicant);
        doAnswer(invocation -> {
            Athlete athlete = invocation.getArgument(0);
            athlete.setId(40L);
            return null;
        }).when(athleteMapper).insert(any(Athlete.class));

        service.audit(30L, audit, reviewer);

        ArgumentCaptor<Athlete> athleteCaptor = ArgumentCaptor.forClass(Athlete.class);
        verify(athleteMapper).insert(athleteCaptor.capture());
        assertEquals(2L, athleteCaptor.getValue().getUnitId());
        assertEquals(ID_CARD, athleteCaptor.getValue().getIdCard());
        ArgumentCaptor<UserUnitBinding> bindingCaptor = ArgumentCaptor.forClass(UserUnitBinding.class);
        verify(bindingMapper).insert(bindingCaptor.capture());
        assertEquals(100L, bindingCaptor.getValue().getUserId());
        assertEquals(40L, bindingCaptor.getValue().getAthleteId());
    }

    @Test
    void approvalBindsExistingMatchingAthleteWithoutCreatingDuplicate() {
        UnitJoinRequest request = new UnitJoinRequest();
        request.setId(31L);
        request.setUserId(101L);
        request.setUnitId(2L);
        request.setApplicantName("申请姓名");
        request.setIdCard(ID_CARD);
        request.setPhone("13900000002");
        request.setStatus("pending");

        User applicant = athleteUser(101L, null);
        User reviewer = athleteUser(200L, 2L);
        reviewer.setUserType("unit_admin");
        Athlete existing = new Athlete();
        existing.setId(41L);
        existing.setUnitId(2L);
        existing.setName("申请姓名");
        existing.setIdCard(ID_CARD);
        existing.setIdentityType(IdentityDocumentUtils.MAINLAND_ID_CARD);
        existing.setIssuingCountry("CN");

        UnitJoinAuditRequest audit = new UnitJoinAuditRequest();
        audit.setStatus("approved");
        audit.setIdCard(ID_CARD);

        when(requestMapper.findById(31L)).thenReturn(request);
        when(requestMapper.claimPendingForApproval(31L, 200L)).thenReturn(1);
        when(userMapper.findById(101L)).thenReturn(applicant);
        when(athleteMapper.findByUnitIdAndIdCardForUpdate(2L, ID_CARD)).thenReturn(existing);

        service.audit(31L, audit, reviewer);

        verify(athleteMapper, never()).insert(any(Athlete.class));
        ArgumentCaptor<UserUnitBinding> bindingCaptor = ArgumentCaptor.forClass(UserUnitBinding.class);
        verify(bindingMapper).insert(bindingCaptor.capture());
        assertEquals(41L, bindingCaptor.getValue().getAthleteId());
    }

    @Test
    void approvalStopsWhenAnotherReviewerHasClaimedTheRequest() {
        UnitJoinRequest request = new UnitJoinRequest();
        request.setId(32L);
        request.setUnitId(2L);
        request.setUserId(102L);
        request.setStatus("pending");

        User reviewer = athleteUser(200L, 2L);
        reviewer.setUserType("unit_admin");
        UnitJoinAuditRequest audit = new UnitJoinAuditRequest();
        audit.setStatus("approved");

        when(requestMapper.findById(32L)).thenReturn(request);
        when(requestMapper.claimPendingForApproval(32L, 200L)).thenReturn(0);

        assertThrows(IllegalArgumentException.class, () -> service.audit(32L, audit, reviewer));

        verify(athleteMapper, never()).insert(any(Athlete.class));
        verify(bindingMapper, never()).insert(any(UserUnitBinding.class));
    }

    @Test
    void approvalRejectsClaimWhenExistingArchiveIsAlreadyBoundToAnotherAccount() {
        UnitJoinRequest request = new UnitJoinRequest();
        request.setId(33L);
        request.setUserId(103L);
        request.setUnitId(2L);
        request.setApplicantName("申请姓名");
        request.setIdCard(ID_CARD);
        request.setPhone("13900000002");
        request.setStatus("pending");

        User applicant = athleteUser(103L, null);
        User reviewer = athleteUser(200L, 2L);
        reviewer.setUserType("unit_admin");
        Athlete existing = new Athlete();
        existing.setId(42L);
        existing.setUnitId(2L);
        existing.setName("申请姓名");
        existing.setIdCard(ID_CARD);
        existing.setIdentityType(IdentityDocumentUtils.MAINLAND_ID_CARD);
        existing.setIssuingCountry("CN");
        UserUnitBinding existingBinding = new UserUnitBinding();
        existingBinding.setUserId(999L);
        existingBinding.setAthleteId(42L);

        UnitJoinAuditRequest audit = new UnitJoinAuditRequest();
        audit.setStatus("approved");
        audit.setIdCard(ID_CARD);

        when(requestMapper.findById(33L)).thenReturn(request);
        when(requestMapper.claimPendingForApproval(33L, 200L)).thenReturn(1);
        when(userMapper.findById(103L)).thenReturn(applicant);
        when(athleteMapper.findByUnitIdAndIdCardForUpdate(2L, ID_CARD)).thenReturn(existing);
        when(bindingMapper.findActiveByAthleteIdForUpdate(42L)).thenReturn(existingBinding);

        assertThrows(IllegalArgumentException.class, () -> service.audit(33L, audit, reviewer));

        verify(athleteMapper, never()).insert(any(Athlete.class));
        verify(bindingMapper, never()).insert(any(UserUnitBinding.class));
    }

    @Test
    void approvalRequiresManualVerificationWhenMatchedArchiveNameDiffers() {
        UnitJoinRequest request = new UnitJoinRequest();
        request.setId(34L);
        request.setUserId(104L);
        request.setUnitId(2L);
        request.setApplicantName("申请姓名");
        request.setIdCard(ID_CARD);
        request.setPhone("13900000002");
        request.setStatus("pending");

        User applicant = athleteUser(104L, null);
        User reviewer = athleteUser(200L, 2L);
        reviewer.setUserType("unit_admin");
        Athlete existing = new Athlete();
        existing.setId(43L);
        existing.setUnitId(2L);
        existing.setName("不同姓名");
        existing.setIdCard(ID_CARD);
        existing.setIdentityType(IdentityDocumentUtils.MAINLAND_ID_CARD);
        existing.setIssuingCountry("CN");
        UnitJoinAuditRequest audit = new UnitJoinAuditRequest();
        audit.setStatus("approved");
        audit.setIdCard(ID_CARD);

        when(requestMapper.findById(34L)).thenReturn(request);
        when(requestMapper.claimPendingForApproval(34L, 200L)).thenReturn(1);
        when(userMapper.findById(104L)).thenReturn(applicant);
        when(athleteMapper.findByUnitIdAndIdCardForUpdate(2L, ID_CARD)).thenReturn(existing);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.audit(34L, audit, reviewer));

        assertEquals("单位已有同证件号档案，但姓名不一致，请先人工核验后再审核", error.getMessage());
        verify(bindingMapper, never()).insert(any(UserUnitBinding.class));
    }

    private User athleteUser(Long id, Long unitId) {
        User user = new User();
        user.setId(id);
        user.setRole("user");
        user.setUserType("athlete");
        user.setUnitId(unitId);
        user.setEnabled(1);
        user.setIdCard(ID_CARD);
        user.setIdentityType(IdentityDocumentUtils.MAINLAND_ID_CARD);
        user.setIssuingCountry("CN");
        return user;
    }
}
