package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventUnitParticipation;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.EventUnitParticipationMapper;
import com.example.signupbackend.mapper.SignupIntentionMapper;
import com.example.signupbackend.mapper.SignupMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.mapper.UserUnitBindingMapper;
import com.example.signupbackend.service.EventUnitParticipationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
public class EventUnitParticipationServiceImpl implements EventUnitParticipationService {
    @Autowired
    private EventUnitParticipationMapper participationMapper;

    @Autowired
    private EventMapper eventMapper;

    @Autowired
    private UnitMapper unitMapper;

    @Autowired
    private SignupIntentionMapper intentionMapper;

    @Autowired
    private SignupMapper signupMapper;

    @Autowired
    private UserUnitBindingMapper bindingMapper;

    @Value("${app.signup.intention-enabled:false}")
    private boolean signupIntentionEnabled;

    @Override
    @Transactional
    public EventUnitParticipation confirm(Long eventId, Long unitId, User currentUser) {
        requireLogin(currentUser);
        if (eventId == null || unitId == null) {
            throw new IllegalArgumentException("请选择赛事和单位");
        }
        requireCanManageUnit(currentUser, unitId);
        Event event = eventMapper.findById(eventId);
        com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(event);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        if (!"approved".equals(event.getAuditStatus())) {
            throw new IllegalArgumentException("赛事尚未审核通过，不能确认参加");
        }
        if (event.getSignupEnd() != null && LocalDateTime.now().isAfter(event.getSignupEnd())) {
            throw new IllegalArgumentException("报名已结束，不能确认参加");
        }
        if (unitMapper.findById(unitId) == null) {
            throw new IllegalArgumentException("单位不存在");
        }

        EventUnitParticipation existing = participationMapper.findByEventAndUnit(eventId, unitId);
        if (existing != null && "confirmed".equals(existing.getStatus())) {
            return existing;
        }

        EventUnitParticipation participation = existing == null ? new EventUnitParticipation() : existing;
        participation.setEventId(eventId);
        participation.setUnitId(unitId);
        participation.setStatus("confirmed");
        participation.setConfirmedBy(currentUser.getId());
        participation.setConfirmedAt(LocalDateTime.now());

        if (existing == null) {
            participationMapper.insert(participation);
        } else {
            participationMapper.updateConfirmed(participation);
        }
        return participationMapper.findByEventAndUnit(eventId, unitId);
    }

    @Override
    @Transactional
    public EventUnitParticipation cancel(Long id, String reason, User currentUser) {
        requireLogin(currentUser);
        EventUnitParticipation participation = participationMapper.findById(id);
        if (participation == null) {
            throw new IllegalArgumentException("参赛确认记录不存在");
        }
        if (!"confirmed".equals(participation.getStatus())) {
            throw new IllegalArgumentException("只有已确认参赛的记录可以取消");
        }
        Event event = eventMapper.findById(participation.getEventId());
        com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(event);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        boolean unitOperator = isUnitAdmin(currentUser)
                && Objects.equals(currentUser.getUnitId(), participation.getUnitId());
        boolean backofficeOperator = canManageEvent(currentUser, event);
        if (!unitOperator && !backofficeOperator) {
            throw new IllegalArgumentException("无权取消该单位参赛");
        }
        if (unitOperator && event.getSignupEnd() != null && LocalDateTime.now().isAfter(event.getSignupEnd())) {
            throw new IllegalArgumentException("报名已结束，单位不能再取消参赛，请联系赛事管理方");
        }
        String normalizedReason = normalizeReason(reason);
        if (backofficeOperator && !unitOperator && normalizedReason == null) {
            throw new IllegalArgumentException("后台取消参赛必须填写原因");
        }
        if (signupIntentionEnabled && intentionMapper.countEffectiveByEventAndUnit(participation.getEventId(), participation.getUnitId()) > 0) {
            throw new IllegalArgumentException("该赛事已有待处理或已通过的报名意向，不能取消参赛");
        }
        Signup signup = signupMapper.findByEventIdAndUnitId(participation.getEventId(), participation.getUnitId());
        if (signup != null && ("pending".equals(signup.getStatus()) || "approved".equals(signup.getStatus()))) {
            throw new IllegalArgumentException("该赛事存在待审核或已通过的正式报名，请先处理报名后再取消参赛");
        }

        participation.setStatus("cancelled");
        participation.setCancelledBy(currentUser.getId());
        participation.setCancelledAt(LocalDateTime.now());
        participation.setCancelReason(normalizedReason == null ? "单位主动取消参赛" : normalizedReason);
        participationMapper.updateCancelled(participation);
        return participationMapper.findById(id);
    }

    @Override
    public List<EventUnitParticipation> findMyUnitParticipations(User currentUser) {
        requireLogin(currentUser);
        if (!isUnitAdmin(currentUser)) {
            throw new IllegalArgumentException("只有单位管理员可以查看本单位参赛确认");
        }
        return participationMapper.findByUnitId(currentUser.getUnitId());
    }

    @Override
    public List<EventUnitParticipation> findByEvent(Long eventId, User currentUser) {
        requireLogin(currentUser);
        if (eventId == null) {
            throw new IllegalArgumentException("请选择赛事");
        }
        Event event = eventMapper.findById(eventId);
        com.example.signupbackend.sportsmeet.MeetService.rejectLegacy(event);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        if ("admin".equals(currentUser.getRole())) {
            return participationMapper.findByEventId(eventId);
        }
        if ("organizer".equals(currentUser.getRole())
                && (Objects.equals(event.getOrganizerId(), currentUser.getId()) || Objects.equals(event.getCreatorId(), currentUser.getId()))) {
            return participationMapper.findByEventId(eventId);
        }
        if (isUnitAdmin(currentUser)) {
            return participationMapper.findByEventAndUnits(eventId, List.of(currentUser.getUnitId()));
        }
        if ("user".equals(currentUser.getRole()) && "athlete".equals(currentUser.getUserType())) {
            List<Long> unitIds = bindingMapper.findByUserId(currentUser.getId()).stream()
                    .filter(binding -> "active".equals(binding.getStatus()))
                    .map(EventUnitParticipationServiceImpl::bindingUnitId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (unitIds.isEmpty()) {
                return List.of();
            }
            return participationMapper.findByEventAndUnits(eventId, unitIds);
        }
        throw new IllegalArgumentException("无权查看该赛事参赛单位");
    }

    private static Long bindingUnitId(com.example.signupbackend.entity.UserUnitBinding binding) {
        return binding == null ? null : binding.getUnitId();
    }

    private void requireCanManageUnit(User user, Long unitId) {
        requireLogin(user);
        if (isUnitAdmin(user) && Objects.equals(user.getUnitId(), unitId)) {
            return;
        }
        throw new IllegalArgumentException("无权处理该单位参赛确认");
    }

    private boolean canManageEvent(User user, Event event) {
        if ("admin".equals(user.getRole())) {
            return true;
        }
        return "organizer".equals(user.getRole())
                && (Objects.equals(event.getOrganizerId(), user.getId())
                || Objects.equals(event.getCreatorId(), user.getId()));
    }

    private String normalizeReason(String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            return null;
        }
        return reason.trim();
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
}
