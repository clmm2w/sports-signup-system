package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.SignupDetail;
import com.example.signupbackend.entity.SignupSubmissionRequest;
import com.example.signupbackend.entity.Unit;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.SignupCoachMapper;
import com.example.signupbackend.mapper.SignupDetailMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.service.impl.SignupServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
    private UnitMapper unitMapper;
    @Mock
    private EventMapper eventMapper;
    @InjectMocks
    private SignupServiceImpl signupService;

    @Test
    void existingDetailsCannotBeReplacedBeforeClientConfirmsTheyWereLoaded() {
        SignupSubmissionRequest request = requestWithExistingItem();
        Signup existingSignup = rejectedSignup();
        SignupDetail existingDetail = new SignupDetail();
        existingDetail.setId(100L);
        existingDetail.setSignupId(existingSignup.getId());

        stubExistingSignup(request, existingSignup, existingDetail);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> signupService.saveDraftSignup(request, adminUser()));

        assertEquals("原报名项目尚未完整加载，为避免覆盖原数据，本次保存已取消，请刷新后重试", error.getMessage());
        verify(signupCoachMapper, never()).deleteBySignupId(existingSignup.getId());
        verify(signupDetailMapper, never()).deleteBySignupId(existingSignup.getId());
    }

    @Test
    void existingDetailsCannotBeReplacedByAnEmptyLoadedDraft() {
        SignupSubmissionRequest request = baseRequest();
        request.setExistingDetailsLoaded(true);
        request.setItems(List.of());
        Signup existingSignup = rejectedSignup();
        SignupDetail existingDetail = new SignupDetail();
        existingDetail.setId(100L);
        existingDetail.setSignupId(existingSignup.getId());

        stubExistingSignup(request, existingSignup, existingDetail);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> signupService.saveDraftSignup(request, adminUser()));

        assertEquals("原报名包含项目，不能用空草稿覆盖，请刷新后重试", error.getMessage());
        verify(signupCoachMapper, never()).deleteBySignupId(existingSignup.getId());
        verify(signupDetailMapper, never()).deleteBySignupId(existingSignup.getId());
    }

    private void stubExistingSignup(SignupSubmissionRequest request, Signup existingSignup, SignupDetail existingDetail) {
        Event event = new Event();
        event.setId(request.getEventId());
        Unit unit = new Unit();
        unit.setId(request.getUnitId());

        when(eventMapper.findById(request.getEventId())).thenReturn(event);
        when(unitMapper.findById(request.getUnitId())).thenReturn(unit);
        when(signupMapper.findByEventIdAndUnitId(request.getEventId(), request.getUnitId())).thenReturn(existingSignup);
        when(signupDetailMapper.findBySignupId(existingSignup.getId())).thenReturn(List.of(existingDetail));
    }

    private SignupSubmissionRequest requestWithExistingItem() {
        SignupSubmissionRequest request = baseRequest();
        SignupSubmissionRequest.Item item = new SignupSubmissionRequest.Item();
        item.setSignupType("individual");
        item.setAthleteIds(List.of(830L));
        item.setContestGroupId(1L);
        item.setItem("37kg");
        request.setItems(List.of(item));
        return request;
    }

    private SignupSubmissionRequest baseRequest() {
        SignupSubmissionRequest request = new SignupSubmissionRequest();
        request.setEventId(11L);
        request.setUnitId(75L);
        request.setCoachIds(List.of());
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
}
