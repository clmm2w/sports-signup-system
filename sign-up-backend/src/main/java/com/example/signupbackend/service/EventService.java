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
    List<EventBriefInfoVO> findActiveApprovedByOrganizerId(Long id);
    List<EventBriefInfoVO> findActiveApprovedByOrganizerAccount(String account);
    Map<String, Object> findByConditionsWithPage(String status, String auditStatus, String keyword, int page, int size);
    Long createEvent(Event event);
    void updateEvent(Event event);
    void updateStatus(Long id, String status);
    void updateAuditStatus(Long id, String auditStatus, String rejectReason, Long auditedBy);
    void updateOrderBookPath(Long id, String orderBookPath);
    void updateRegulation(Long id, String objectKey, String fileName, Long fileSize);
    void clearRegulation(Long id);
    void deleteEvent(Long id);
    void deleteBatch(List<Long> ids);
}
