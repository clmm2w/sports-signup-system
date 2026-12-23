package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventBriefInfoVO;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.EventDelegationRuleService;
import com.example.signupbackend.service.UserService;
import com.example.signupbackend.service.EventRegulationStorageService;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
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
    private EventDelegationRuleService delegationRules;
    
    @Autowired
    private UserService userService;

    @Autowired
    private com.example.signupbackend.sportsmeet.MeetStore meetStore;

    @Autowired
    private EventRegulationStorageService eventRegulationStorageService;

    @Autowired
    private com.example.signupbackend.sportsmeet.MeetIntegrationStore meetIntegrationStore;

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

        return findActiveApprovedByOrganizerId(organizer.getId());
    }

    @Override
    public List<EventBriefInfoVO> findActiveApprovedByOrganizerId(Long id) {
        return findByOrganizerId(id).stream()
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
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Long createEvent(Event event) {
        validateRegistrationMode(event);
        validateTimeline(event);
        eventMapper.insert(event);
        saveEntryRules(event);
        invalidateApprovedCache();
        return event.getId();
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateEvent(Event event) {
        validateRegistrationMode(event);
        validateTimeline(event);
        eventMapper.update(event);
        saveEntryRules(event);
        invalidateApprovedCache();
    }

    private void saveEntryRules(Event event) {
        var settings = event.getEntryRules();
        if (settings == null) return;
        if ("SPORTS_MEET".equals(event.getRegistrationMode()) || settings.getRules() == null)
            throw new IllegalArgumentException("请核对赛事类型和代表队配置");
        delegationRules.replaceRules(event.getId(), settings.getRules(), settings.getPolicy());
    }

    private void validateRegistrationMode(Event event) {
        String mode=event.getRegistrationMode();
        if(mode==null)return; // Legacy callers retain the stored mode.
        if(!java.util.Set.of("STANDARD","SPORTS_MEET").contains(mode)) throw new IllegalArgumentException("赛事类型错误");
        if(event.getId()!=null){
            Event previous=eventMapper.findByIdForUpdate(event.getId());
            if(previous!=null && !mode.equals(previous.getRegistrationMode()==null?"STANDARD":previous.getRegistrationMode())) {
                if(meetStore.find(event.getId())!=null || meetStore.legacySignups(event.getId())>0 || meetStore.legacyProjects(event.getId())>0)
                    throw new IllegalArgumentException("已有项目配置或名单的赛事不能切换报名类型，请新建赛事");
            }
        }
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
            validateRegistrationMode(event);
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
    @org.springframework.transaction.annotation.Transactional
    public void deleteEvent(Long id) {
        Event event = eventMapper.findByIdForUpdate(id);
        requireNotLinked(id);
        eventMapper.delete(id);
        invalidateApprovedCache();
        if (event != null) cleanupRegulationsAfterCommit(List.of(java.util.Objects.toString(event.getRegulationObjectKey(), "")));
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void deleteBatch(List<Long> ids) {
        List<String> objectKeys = new java.util.ArrayList<>();
        if (ids != null) {
            for (Long id : ids.stream().filter(java.util.Objects::nonNull).distinct().sorted().toList()) {
                Event event = eventMapper.findByIdForUpdate(id);
                requireNotLinked(id);
                if (event != null && event.getRegulationObjectKey() != null && !event.getRegulationObjectKey().isBlank()) objectKeys.add(event.getRegulationObjectKey());
            }
        }
        eventMapper.deleteBatch(ids);
        invalidateApprovedCache();
        cleanupRegulationsAfterCommit(objectKeys);
    }

    private void requireNotLinked(Long id) {
        if (meetIntegrationStore.link(id) != null) throw new IllegalArgumentException("赛事已关联田径编排系统，暂不能删除");
    }

    private void cleanupRegulationsAfterCommit(List<String> keys) {
        Runnable cleanup = () -> keys.stream().filter(key -> key != null && !key.isBlank()).forEach(eventRegulationStorageService::deleteQuietly);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
                @Override public void afterCommit() { cleanup.run(); }
            });
        } else cleanup.run();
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
