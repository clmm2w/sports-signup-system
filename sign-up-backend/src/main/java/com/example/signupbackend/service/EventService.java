package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventBriefInfoVO;

import java.util.List;
import java.util.Map;

public interface EventService {
    List<Event> findAll();
    Event findById(Long id);
    List<Event> findApproved();
    List<Event> findByConditions(String status, String keyword);
    List<Event> findByCreatorId(Long creatorId);
    List<Event> findByOrganizerId(Long organizerId);
    List<EventBriefInfoVO> findActiveApprovedByOrganizerAccount(String account);
    Map<String, Object> findByConditionsWithPage(String status, String auditStatus, String keyword, int page, int size);
    void createEvent(Event event);
    void updateEvent(Event event);
    void updateStatus(Long id, String status);
    void updateAuditStatus(Long id, String auditStatus);
    void updateOrderBookPath(Long id, String orderBookPath);
    void deleteEvent(Long id);
    void deleteBatch(List<Long> ids);
}
