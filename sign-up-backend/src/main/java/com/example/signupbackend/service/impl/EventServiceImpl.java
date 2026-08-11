package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventBriefInfoVO;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.service.EventRegulationStorageService;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
public class EventServiceImpl implements EventService {
    @Autowired
    private EventMapper eventMapper;
    
    @Autowired
    private UserService userService;

    @Autowired
    private EventRegulationStorageService eventRegulationStorageService;

    private final Object approvedCacheLock = new Object();
    private volatile List<Event> approvedCache;
    private volatile long approvedCacheExpiresAt;

    @Value("${app.event.public-cache-seconds:15}")
    private long approvedCacheSeconds;

    @Override
    public List<Event> findAll() {
        List<Event> events = eventMapper.findAll();
        for (Event event : events) {
            calculateSignupStatus(event);
        }
        return events;
    }

    @Override
    public Event findById(Long id) {
        Event event = eventMapper.findById(id);
        if (event != null) {
            calculateSignupStatus(event);
        }
        return event;
    }

    @Override
    public List<Event> findApproved() {
        long now = System.nanoTime();
        List<Event> cached = approvedCache;
        if (cached != null && now < approvedCacheExpiresAt) {
            return cached;
        }
        synchronized (approvedCacheLock) {
            now = System.nanoTime();
            cached = approvedCache;
            if (cached != null && now < approvedCacheExpiresAt) {
                return cached;
            }
            List<Event> events = eventMapper.findApproved();
            for (Event event : events) {
                calculateSignupStatus(event);
            }
            approvedCache = List.copyOf(events);
            approvedCacheExpiresAt = now + TimeUnit.SECONDS.toNanos(Math.max(1, approvedCacheSeconds));
            return approvedCache;
        }
    }

    @Override
    public List<Event> findByConditions(String status, String keyword) {
        List<Event> events = eventMapper.findByConditions(status, keyword);
        for (Event event : events) {
            calculateSignupStatus(event);
        }
        return events;
    }

    @Override
    public List<Event> findByCreatorId(Long creatorId) {
        List<Event> events = eventMapper.findByCreatorId(creatorId);
        for (Event event : events) {
            calculateSignupStatus(event);
        }
        return events;
    }

    @Override
    public List<Event> findByOrganizerId(Long organizerId) {
        List<Event> events = eventMapper.findByOrganizerId(organizerId);
        for (Event event : events) {
            calculateSignupStatus(event);
        }
        return events;
    }

    @Override
    public List<EventBriefInfoVO> findActiveApprovedByOrganizerAccount(String account) {
        if (account == null || account.trim().isEmpty()) {
            return List.of();
        }

        User organizer = userService.findByUsernameOrPhone(account.trim());
        if (organizer == null
                || organizer.getEnabled() == null
                || organizer.getEnabled() != 1
                || !"organizer".equals(organizer.getRole())) {
            return List.of();
        }

        return findByOrganizerId(organizer.getId()).stream()
                .filter(event -> "approved".equals(event.getAuditStatus()))
                .filter(this::isNotFinished)
                .map(this::toBriefInfo)
                .collect(Collectors.toList());
    }

    @Override
    public Map<String, Object> findByConditionsWithPage(String status, String auditStatus, String keyword, int page, int size) {
        page = Math.max(1, page);
        size = Math.max(1, Math.min(size, 100));
        int offset = (page - 1) * size;
        List<Event> events = eventMapper.findByConditionsWithPage(status, auditStatus, keyword, offset, size);
        int total = eventMapper.countByConditions(status, auditStatus, keyword);

        for (Event event : events) {
            calculateSignupStatus(event);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("list", events);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("pages", (total + size - 1) / size);

        return result;
    }

    @Override
    public Long createEvent(Event event) {
        validateTimeline(event);
        eventMapper.insert(event);
        invalidateApprovedCache();
        return event.getId();
    }

    @Override
    public void updateEvent(Event event) {
        validateTimeline(event);
        eventMapper.update(event);
        invalidateApprovedCache();
    }

    @Override
    public void updateStatus(Long id, String status) {
        eventMapper.updateStatus(id, status);
        invalidateApprovedCache();
    }

    @Override
    public void updateAuditStatus(Long id, String auditStatus, String rejectReason, Long auditedBy) {
        if (!"approved".equals(auditStatus) && !"rejected".equals(auditStatus)) {
            throw new IllegalArgumentException("审核状态不正确");
        }
        if ("approved".equals(auditStatus)) {
            Event event = eventMapper.findById(id);
            if (event == null) {
                throw new IllegalArgumentException("赛事不存在");
            }
            validateTimeline(event);
        }
        eventMapper.updateAuditStatus(id, auditStatus, normalizeReason(rejectReason), auditedBy);
        invalidateApprovedCache();
    }

    @Override
    public void updateOrderBookPath(Long id, String orderBookPath) {
        eventMapper.updateOrderBookPath(id, orderBookPath);
    }

    @Override
    public void updateRegulation(Long id, String objectKey, String fileName, Long fileSize) {
        eventMapper.updateRegulation(id, objectKey, fileName, fileSize);
    }

    @Override
    public void clearRegulation(Long id) {
        eventMapper.clearRegulation(id);
    }

    @Override
    public void deleteEvent(Long id) {
        Event event = eventMapper.findById(id);
        eventMapper.delete(id);
        invalidateApprovedCache();
        if (event != null) {
            eventRegulationStorageService.deleteQuietly(event.getRegulationObjectKey());
        }
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        List<String> objectKeys = ids == null ? List.of() : ids.stream()
                .map(eventMapper::findById)
                .filter(java.util.Objects::nonNull)
                .map(Event::getRegulationObjectKey)
                .filter(key -> key != null && !key.isBlank())
                .toList();
        eventMapper.deleteBatch(ids);
        invalidateApprovedCache();
        objectKeys.forEach(eventRegulationStorageService::deleteQuietly);
    }

    private void invalidateApprovedCache() {
        approvedCache = null;
        approvedCacheExpiresAt = 0;
    }

    private String normalizeReason(String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            return null;
        }
        return reason.trim();
    }

    private void validateTimeline(Event event) {
        if (event == null) {
            throw new IllegalArgumentException("赛事信息不能为空");
        }
        LocalDateTime signupStart = event.getSignupStart();
        LocalDateTime signupEnd = event.getSignupEnd();
        LocalDateTime gameStart = event.getGameStart();
        LocalDateTime gameEnd = event.getGameEnd();
        if (signupStart == null || signupEnd == null || gameStart == null || gameEnd == null) {
            throw new IllegalArgumentException("报名和比赛起止时间必须完整填写");
        }
        if (!signupStart.isBefore(signupEnd)) {
            throw new IllegalArgumentException("报名开始时间必须早于报名结束时间");
        }
        if (!signupEnd.isBefore(gameStart)) {
            throw new IllegalArgumentException("报名结束时间必须早于比赛开始时间");
        }
        if (!gameStart.isBefore(gameEnd)) {
            throw new IllegalArgumentException("比赛开始时间必须早于比赛结束时间");
        }
        event.setDate(gameStart.toLocalDate());
    }

    private void calculateSignupStatus(Event event) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime signupStart = event.getSignupStart();
        LocalDateTime signupEnd = event.getSignupEnd();

        if (signupStart != null && now.isBefore(signupStart)) {
            event.setStatus("upcoming");
        } else if (signupEnd != null && now.isAfter(signupEnd)) {
            event.setStatus("ended");
        } else {
            event.setStatus("open");
        }
    }

    private boolean isNotFinished(Event event) {
        LocalDateTime now = LocalDateTime.now();
        if (event.getGameEnd() != null) {
            return !event.getGameEnd().isBefore(now);
        }
        if (event.getDate() != null) {
            return !event.getDate().isBefore(LocalDate.now());
        }
        return true;
    }

    private EventBriefInfoVO toBriefInfo(Event event) {
        EventBriefInfoVO vo = new EventBriefInfoVO();
        vo.setId(event.getId());
        vo.setName(event.getName());
        vo.setGameStart(event.getGameStart());
        vo.setGameEnd(event.getGameEnd());
        return vo;
    }

}
