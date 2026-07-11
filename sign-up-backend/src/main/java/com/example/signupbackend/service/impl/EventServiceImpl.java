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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.time.LocalDateTime;
import java.util.stream.Collectors;

@Service
public class EventServiceImpl implements EventService {
    @Autowired
    private EventMapper eventMapper;
    
    @Autowired
    private UserService userService;

    @Autowired
    private EventRegulationStorageService eventRegulationStorageService;

    @Override
    public List<Event> findAll() {
        List<Event> events = eventMapper.findAll();
        for (Event event : events) {
            calculateSignupStatus(event);
            fillCreatorName(event);
            fillOrganizerNickname(event);
        }
        return events;
    }

    @Override
    public Event findById(Long id) {
        Event event = eventMapper.findById(id);
        if (event != null) {
            calculateSignupStatus(event);
            fillCreatorName(event);
            fillOrganizerNickname(event);
        }
        return event;
    }

    @Override
    public List<Event> findApproved() {
        List<Event> events = eventMapper.findApproved();
        for (Event event : events) {
            calculateSignupStatus(event);
            fillCreatorName(event);
            fillOrganizerNickname(event);
        }
        return events;
    }

    @Override
    public List<Event> findByConditions(String status, String keyword) {
        List<Event> events = eventMapper.findByConditions(status, keyword);
        for (Event event : events) {
            calculateSignupStatus(event);
            fillCreatorName(event);
            fillOrganizerNickname(event);
        }
        return events;
    }

    @Override
    public List<Event> findByCreatorId(Long creatorId) {
        List<Event> events = eventMapper.findByCreatorId(creatorId);
        for (Event event : events) {
            calculateSignupStatus(event);
            fillCreatorName(event);
            fillOrganizerNickname(event);
        }
        return events;
    }

    @Override
    public List<Event> findByOrganizerId(Long organizerId) {
        List<Event> events = eventMapper.findByOrganizerId(organizerId);
        for (Event event : events) {
            calculateSignupStatus(event);
            fillCreatorName(event);
            fillOrganizerNickname(event);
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
        int offset = (page - 1) * size;
        List<Event> events = eventMapper.findByConditionsWithPage(status, auditStatus, keyword, offset, size);
        int total = eventMapper.countByConditions(status, auditStatus, keyword);

        for (Event event : events) {
            calculateSignupStatus(event);
            fillCreatorName(event);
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
        eventMapper.insert(event);
        return event.getId();
    }

    @Override
    public void updateEvent(Event event) {
        eventMapper.update(event);
    }

    @Override
    public void updateStatus(Long id, String status) {
        eventMapper.updateStatus(id, status);
    }

    @Override
    public void updateAuditStatus(Long id, String auditStatus) {
        eventMapper.updateAuditStatus(id, auditStatus);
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
        objectKeys.forEach(eventRegulationStorageService::deleteQuietly);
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

    private void fillCreatorName(Event event) {
        if (event.getCreatorId() != null) {
            User user = userService.findById(event.getCreatorId());
            if (user != null) {
                String name = user.getNickname() != null ? user.getNickname() : user.getUsername();
                event.setCreatorName(name);
            }
        }
    }

    private void fillOrganizerNickname(Event event) {
        if (event.getOrganizerId() != null) {
            User user = userService.findById(event.getOrganizerId());
            if (user != null) {
                event.setOrganizerNickname(user.getNickname() != null ? user.getNickname() : user.getUsername());
            }
        }
    }
}
