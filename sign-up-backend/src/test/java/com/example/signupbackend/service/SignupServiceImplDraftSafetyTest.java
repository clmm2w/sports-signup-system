package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupDraft;
import com.example.signupbackend.entity.SignupDraftSnapshot;
import com.example.signupbackend.entity.SignupSubmissionRequest;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.SignupCoachMapper;
import com.example.signupbackend.mapper.SignupConcurrencyMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupDraftMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.service.impl.SignupServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupServiceImplDraftSafetyTest {
    @Mock
    private SignupMapper signupMapper;
    @Mock
    private SignupCoachMapper signupCoachMapper;
    @Mock
    private SignupDetailMapper signupDetailMapper;
    @Mock
    private SignupDraftMapper signupDraftMapper;
    @Mock
    private SignupConcurrencyMapper signupConcurrencyMapper;
    @Mock
    private UnitMapper unitMapper;
    @Mock
    private EventMapper eventMapper;
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    @InjectMocks
    private SignupServiceImpl signupService;

    @BeforeEach
    void configureDraftLimit() {
        ReflectionTestUtils.setField(signupService, "draftMaxBytes", 1024 * 1024);
    }

    @Test
    void autosavePersistsSnapshotWithoutRewritingNormalizedSignupTables() throws Exception {
        SignupSubmissionRequest request = requestWithExistingItem();
        Signup existingSignup = rejectedSignup();
        stubScope(request, existingSignup);

        SignupDraft stored = new SignupDraft();
        stored.setEventId(request.getEventId());
        stored.setUnitId(request.getUnitId());
        stored.setUserId(1L);
        stored.setPayloadJson(objectMapper.writeValueAsString(request));
        stored.setUpdatedAt(LocalDateTime.of(2026, 7, 23, 21, 0));
        when(signupDraftMapper.upsert(any(SignupDraft.class))).thenReturn(1);
        when(signupDraftMapper.findByEventIdAndUnitId(11L, 75L)).thenReturn(stored);

        SignupDraftSnapshot snapshot = signupService.saveDraftSignup(request, adminUser());

        assertTrue(snapshot.isChanged());
        assertEquals(11L, snapshot.getPayload().getEventId());
        assertEquals(5, snapshot.getPayload().getDraftState().get("currentStep"));
        verify(signupCoachMapper, never()).deleteBySignupId(any());
        verify(signupDetailMapper, never()).deleteBySignupId(any());
        verify(signupMapper, never()).insert(any());

        ArgumentCaptor<SignupDraft> draftCaptor = ArgumentCaptor.forClass(SignupDraft.class);
        verify(signupDraftMapper).upsert(draftCaptor.capture());
        assertEquals(64, draftCaptor.getValue().getContentHash().length());
    }

    @Test
    void unchangedSnapshotIsReportedWithoutNormalizedWrites() throws Exception {
        SignupSubmissionRequest request = requestWithExistingItem();
        stubScope(request, null);
        SignupDraft stored = new SignupDraft();
        stored.setPayloadJson(objectMapper.writeValueAsString(request));
        stored.setUpdatedAt(LocalDateTime.of(2026, 7, 23, 21, 0));
        when(signupDraftMapper.upsert(any(SignupDraft.class))).thenReturn(0);
        when(signupDraftMapper.findByEventIdAndUnitId(11L, 75L)).thenReturn(stored);

        SignupDraftSnapshot snapshot = signupService.saveDraftSignup(request, adminUser());

        assertFalse(snapshot.isChanged());
        verify(signupDetailMapper, never()).deleteBySignupId(any());
    }

    @Test
    void approvedSignupCannotBeAutosaved() {
        SignupSubmissionRequest request = requestWithExistingItem();
        Signup approved = rejectedSignup();
        approved.setStatus("approved");
        stubScope(request, approved);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> signupService.saveDraftSignup(request, adminUser())
        );

        assertEquals("该单位报名已通过审核，不能修改草稿", error.getMessage());
        verify(signupDraftMapper, never()).upsert(any());
    }

    @Test
    void switchingUnitsBlocksStaleDraftAndSubmissionBeforeAnyWrite() {
        SignupSubmissionRequest request = requestWithExistingItem();
        request.setExpectedDraftHash("");
        Event event = new Event();
        event.setAuditStatus("approved");
        when(eventMapper.findByIdForShare(request.getEventId())).thenReturn(event);
        User unitAdmin = unitAdmin(76L);

        assertThrows(SecurityException.class, () -> signupService.saveDraftSignup(request, unitAdmin));
        assertThrows(SecurityException.class, () -> signupService.saveFullSignup(request, unitAdmin));
        assertEquals(75L, request.getUnitId());
        verifyNoInteractions(signupDraftMapper, signupMapper, signupConcurrencyMapper);
    }

    @Test
    void omittedUnitIdStillUsesSignedInUnitForDrafts() {
        SignupSubmissionRequest request = requestWithExistingItem();
        request.setUnitId(null);
        Event event = new Event();
        event.setAuditStatus("approved");
        when(eventMapper.findByIdForShare(request.getEventId())).thenReturn(event);
        when(unitMapper.findById(75L)).thenReturn(new Unit());

        signupService.saveDraftSignup(request, unitAdmin(75L));

        ArgumentCaptor<SignupDraft> saved = ArgumentCaptor.forClass(SignupDraft.class);
        verify(signupDraftMapper).upsert(saved.capture());
        assertEquals(75L, saved.getValue().getUnitId());
    }

    private void stubScope(SignupSubmissionRequest request, Signup existingSignup) {
        Event event = new Event();
        event.setId(request.getEventId());
        Unit unit = new Unit();
        unit.setId(request.getUnitId());
        when(eventMapper.findByIdForShare(request.getEventId())).thenReturn(event);
        when(unitMapper.findById(request.getUnitId())).thenReturn(unit);
        when(signupMapper.findByEventIdAndUnitId(request.getEventId(), request.getUnitId()))
                .thenReturn(existingSignup);
    }

    private SignupSubmissionRequest requestWithExistingItem() {
        SignupSubmissionRequest request = new SignupSubmissionRequest();
        request.setEventId(11L);
        request.setUnitId(75L);
        request.setCoachIds(List.of(8L));
        request.setExistingDetailsLoaded(true);
        request.setDraftState(Map.of("currentStep", 5));
        SignupSubmissionRequest.Item item = new SignupSubmissionRequest.Item();
        item.setSignupType("individual");
        item.setAthleteIds(List.of(830L));
        item.setContestGroupId(1L);
        item.setItem("37kg");
        request.setItems(List.of(item));
        return request;
    }

    private Signup rejectedSignup() {
        Signup signup = new Signup();
        signup.setId(64L);
        signup.setEventId(11L);
        signup.setUnitId(75L);
        signup.setUserId(679L);
        signup.setStatus("rejected");
        return signup;
    }

    private User adminUser() {
        User user = new User();
        user.setId(1L);
        user.setRole("admin");
        return user;
    }

    private User unitAdmin(Long unitId) {
        User user = new User();
        user.setId(1L);
        user.setRole("user");
        user.setUnitId(unitId);
        return user;
    }
}
