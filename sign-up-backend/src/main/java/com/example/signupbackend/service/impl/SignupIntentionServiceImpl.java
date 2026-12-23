package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.SignupIntention;
import com.example.signupbackend.entity.SignupIntentionAuditRequest;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.entity.UserUnitBinding;
import com.example.signupbackend.mapper.AthleteMapper;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupIntentionMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.mapper.SignupConcurrencyMapper;
import com.example.signupbackend.service.SignupIntentionService;
import com.example.signupbackend.service.EventAthleteUnitClaimService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
public class SignupIntentionServiceImpl implements SignupIntentionService {
    @Autowired
    private SignupIntentionMapper intentionMapper;

    @Autowired
    private UserUnitBindingMapper bindingMapper;

    @Autowired
    private AthleteMapper athleteMapper;

    @Autowired
    private EventMapper eventMapper;

    @Autowired
    private EventUnitParticipationMapper participationMapper;

    @Autowired
    private EventAthleteUnitClaimService claimService;

    @Autowired
    private SignupConcurrencyMapper signupConcurrencyMapper;

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SignupIntention create(SignupIntention intention, User currentUser) {
        requireLogin(currentUser);
        if (!"user".equals(currentUser.getRole()) || !"athlete".equals(currentUser.getUserType())) {
            throw new IllegalArgumentException("只有运动员账号可以提交报名意向");
        }
        if (intention == null || intention.getEventId() == null || intention.getUnitId() == null) {
            throw new IllegalArgumentException("请选择赛事和代表单位");
        }

        UserUnitBinding binding = bindingMapper.findActiveByUserIdAndUnitId(currentUser.getId(), intention.getUnitId());
        if (binding == null || binding.getAthleteId() == null) {
            throw new IllegalArgumentException("请先完成该单位绑定和运动员档案绑定");
        }
        Athlete athlete = athleteMapper.findById(binding.getAthleteId());
        if (athlete == null || "removed".equals(athlete.getStatus())
                || !Objects.equals(athlete.getUnitId(), binding.getUnitId())) {
            throw new IllegalArgumentException("运动员档案与代表单位不一致");
        }

        Event event = eventMapper.findByIdForShare(intention.getEventId());
        com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(event);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        validateEventOpen(event);
        signupConcurrencyMapper.lockUnit(intention.getEventId(), intention.getUnitId());

        EventUnitParticipation participation = participationMapper.findByEventAndUnit(intention.getEventId(), intention.getUnitId());
        if (participation == null || !"confirmed".equals(participation.getStatus())) {
            throw new IllegalArgumentException("该单位尚未确认参加当前赛事，请联系单位管理员");
        }

        if (intentionMapper.countEffectiveByAthleteEventUnit(athlete.getId(), intention.getEventId(), intention.getUnitId()) > 0) {
            throw new IllegalArgumentException("该运动员已提交过该单位该赛事的有效报名意向");
        }

        intention.setUserId(currentUser.getId());
        intention.setUnitId(binding.getUnitId());
        intention.setAthleteId(athlete.getId());
        intention.setContestGroupId(null);
        intention.setItem(null);
        intention.setSignupType("individual");
        intention.setParticipantName(athlete.getName());
        intention.setStatus("pending");
        claimService.claim(intention.getEventId(), intention.getUnitId(), List.of(athlete));
        intentionMapper.insert(intention);
        return intentionMapper.findById(intention.getId());
    }

    @Override
    public List<SignupIntention> findMyIntentions(User currentUser) {
        requireLogin(currentUser);
        return intentionMapper.findByUserId(currentUser.getId());
    }

    @Override
    public List<SignupIntention> findByUnit(Long unitId, Long eventId, String status, User currentUser) {
        requireCanAuditUnit(currentUser, unitId);
        return intentionMapper.findByUnitId(unitId, eventId, status);
    }

    @Override
    public List<SignupIntention> findEligibleAthletes(Long eventId, Long unitId, User currentUser) {
        requireCanViewEligible(currentUser, eventId, unitId);
        return intentionMapper.findApprovedByEventAndUnit(eventId, unitId);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SignupIntention audit(Long id, SignupIntentionAuditRequest auditRequest, User currentUser) {
        requireLogin(currentUser);
        SignupIntention intention = intentionMapper.findById(id);
        if (intention == null) {
            throw new IllegalArgumentException("报名意向不存在");
        }
        requireCanAuditUnit(currentUser, intention.getUnitId());
        if (eventMapper.findByIdForShare(intention.getEventId()) == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        signupConcurrencyMapper.lockUnit(intention.getEventId(), intention.getUnitId());
        intention = intentionMapper.findByIdForUpdate(id);
        if (intention == null) {
            throw new IllegalArgumentException("报名意向不存在");
        }
        if (!"pending".equals(intention.getStatus())) {
            throw new IllegalArgumentException("该报名意向已处理");
        }
        String status = auditRequest == null ? null : auditRequest.getStatus();
        if (!"approved".equals(status) && !"rejected".equals(status)) {
            throw new IllegalArgumentException("审核状态不正确");
        }
        intention.setStatus(status);
        intention.setReviewerId(currentUser.getId());
        intention.setRejectReason("rejected".equals(status) ? blankToDefault(auditRequest.getRejectReason(), "审核不通过") : null);
        intentionMapper.updateAudit(intention);
        if ("rejected".equals(status)) {
            Athlete athlete = athleteMapper.findById(intention.getAthleteId());
            claimService.releaseIfUnused(intention.getEventId(), intention.getUnitId(),
                    athlete == null ? List.of() : List.of(athlete));
        }
        return intentionMapper.findById(id);
    }

    private void validateEventOpen(Event event) {
        if (!"approved".equals(event.getAuditStatus())) {
            throw new IllegalArgumentException("赛事尚未审核通过，不能报名");
        }
        LocalDateTime now = LocalDateTime.now();
        if (event.getSignupStart() != null && now.isBefore(event.getSignupStart())) {
            throw new IllegalArgumentException("报名尚未开始");
        }
        if (event.getSignupEnd() != null && now.isAfter(event.getSignupEnd())) {
            throw new IllegalArgumentException("报名已结束");
        }
    }

    private void requireCanAuditUnit(User user, Long unitId) {
        requireLogin(user);
        if ("admin".equals(user.getRole())) {
            return;
        }
        if (isUnitAdmin(user) && Objects.equals(user.getUnitId(), unitId)) {
            return;
        }
        throw new IllegalArgumentException("无权处理该单位报名意向");
    }

    private void requireCanViewEligible(User user, Long eventId, Long unitId) {
        requireLogin(user);
        if ("admin".equals(user.getRole())) {
            return;
        }
        if (isUnitAdmin(user) && Objects.equals(user.getUnitId(), unitId)) {
            return;
        }
        Event event = eventMapper.findById(eventId);
        com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(event);
        if ("organizer".equals(user.getRole()) && event != null
                && (Objects.equals(event.getOrganizerId(), user.getId()) || Objects.equals(event.getCreatorId(), user.getId()))) {
            return;
        }
        throw new IllegalArgumentException("无权查看报名候选运动员");
    }

    private boolean isUnitAdmin(User user) {
        return user != null
                && "user".equals(user.getRole())
                && user.getUnitId() != null
                && ("unit_admin".equals(user.getUserType()) || user.getUserType() == null);
    }

    private void requireLogin(User currentUser) {
        if (currentUser == null || currentUser.getId() == null || currentUser.getEnabled() == null || currentUser.getEnabled() != 1) {
            throw new IllegalArgumentException("请先登录");
        }
    }

    private String blankToDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }
}
