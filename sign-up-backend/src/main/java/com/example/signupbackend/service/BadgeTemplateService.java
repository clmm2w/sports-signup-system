package com.example.signupbackend.service;

import com.example.signupbackend.entity.BadgeTemplateRef;
import com.example.signupbackend.entity.BadgeTemplateVersion;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.BadgeExportTaskTemplateMapper;
import com.example.signupbackend.mapper.BadgeTemplateMapper;
import com.example.signupbackend.utils.BadgeLayoutSpec;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.dao.DataAccessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class BadgeTemplateService {
    private static final Logger log = LoggerFactory.getLogger(BadgeTemplateService.class);
    private final BadgeTemplateMapper templateMapper;
    private final BadgeExportTaskTemplateMapper taskTemplateMapper;
    private final BadgeTemplateStorageService storageService;
    private final EventService eventService;

    public BadgeTemplateService(BadgeTemplateMapper templateMapper,
                                BadgeExportTaskTemplateMapper taskTemplateMapper,
                                BadgeTemplateStorageService storageService,
                                EventService eventService) {
        this.templateMapper = templateMapper;
        this.taskTemplateMapper = taskTemplateMapper;
        this.storageService = storageService;
        this.eventService = eventService;
    }

    public Event requireManageableEvent(Long eventId, User currentUser) {
        if (eventId == null) {
            throw new IllegalArgumentException("赛事ID不能为空");
        }
        requireEnabledUser(currentUser);
        Event event = eventService.findById(eventId);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        if ("admin".equals(currentUser.getRole())) {
            return event;
        }
        if ("organizer".equals(currentUser.getRole())
                && (Objects.equals(event.getOrganizerId(), currentUser.getId())
                || Objects.equals(event.getCreatorId(), currentUser.getId()))) {
            return event;
        }
        throw new SecurityException("无权管理该赛事名牌模板");
    }

    public List<BadgeTemplateVersion> findCurrent(Long eventId, User currentUser) {
        requireManageableEvent(eventId, currentUser);
        return templateMapper.findCurrentByEvent(eventId);
    }

    public Map<String, BadgeTemplateVersion> findCurrentMap(Long eventId) {
        Map<String, BadgeTemplateVersion> result = new LinkedHashMap<>();
        for (BadgeTemplateVersion version : templateMapper.findCurrentByEvent(eventId)) {
            result.put(version.getRole(), version);
        }
        return result;
    }

    public BadgeTemplateVersion requireCurrent(Long eventId, String role) {
        String normalizedRole = BadgeLayoutSpec.requireRole(role);
        BadgeTemplateVersion version = templateMapper.findCurrent(eventId, normalizedRole);
        if (version == null) {
            throw new IllegalArgumentException("请先配置" + BadgeLayoutSpec.roleLabel(normalizedRole) + "名牌模板");
        }
        return version;
    }

    @Transactional
    public void applyDefaults(Long eventId, User currentUser) {
        Event event = requireManageableEvent(eventId, currentUser);
        Map<String, BadgeTemplateVersion> current = findCurrentMap(eventId);
        List<String> roles = BadgeLayoutSpec.supportsEventStaff(event.getRegistrationMode())
                ? BadgeLayoutSpec.ROLE_ORDER : BadgeLayoutSpec.SIGNUP_ROLES;
        for (String role : roles) {
            if (current.containsKey(role)) continue;
            saveVersion(eventId, role, BadgeTemplateStorageService.defaultTemplate(role), currentUser.getId());
        }
    }

    public BufferedImage read(BadgeTemplateRef ref) {
        if (ref == null || ref.objectKey() == null || ref.objectKey().isBlank()) {
            throw new IllegalArgumentException("名牌模板引用无效");
        }
        return storageService.readImage(ref.objectKey());
    }

    @Transactional
    public BadgeTemplateVersion upload(Long eventId, String role, MultipartFile file, User currentUser) {
        Event event = requireManageableEvent(eventId, currentUser);
        String normalizedRole = BadgeLayoutSpec.requireRole(role);
        BadgeLayoutSpec.requireRoleAvailable(normalizedRole, event.getRegistrationMode());
        BadgeTemplateStorageService.StoredTemplate stored = storageService.upload(event.getId(), normalizedRole, file);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        storageService.deleteQuietly(stored.objectKey());
                    }
                }
            });
        }
        try {
            return saveVersion(event.getId(), normalizedRole, stored, currentUser.getId());
        } catch (RuntimeException e) {
            storageService.deleteQuietly(stored.objectKey());
            throw e;
        }
    }

    protected BadgeTemplateVersion saveVersion(Long eventId,
                                               String role,
                                               BadgeTemplateStorageService.StoredTemplate stored,
                                               Long uploaderId) {
        BadgeTemplateVersion version = new BadgeTemplateVersion();
        version.setEventId(eventId);
        version.setRole(role);
        version.setVersion(templateMapper.findMaxVersion(eventId, role) + 1);
        version.setObjectKey(stored.objectKey());
        version.setOriginalFileName(stored.fileName());
        version.setFileSize(stored.fileSize());
        version.setSourceWidth(stored.sourceWidth());
        version.setSourceHeight(stored.sourceHeight());
        version.setContentSha256(stored.sha256());
        version.setUploadedBy(uploaderId);
        templateMapper.insertVersion(version);
        templateMapper.switchCurrent(eventId, role, version.getId());
        return templateMapper.findCurrent(eventId, role);
    }

    @Transactional
    public void retireEvent(Long eventId) {
        if (eventId != null) {
            templateMapper.retireEvent(eventId);
        }
    }

    @Scheduled(fixedDelay = 3600000)
    public void cleanUnusedVersions() {
        try {
            taskTemplateMapper.deleteOldReferences();
            for (BadgeTemplateVersion version : templateMapper.findUnusedVersions(100)) {
                if (!BadgeTemplateStorageService.isDefault(version.getObjectKey())) {
                    storageService.deleteQuietly(version.getObjectKey());
                }
                templateMapper.deleteTaskReferences(version.getId());
                templateMapper.deleteVersion(version.getId());
            }
        } catch (DataAccessException e) {
            log.debug("Badge template cleanup skipped before its database migration is available");
        }
    }

    private void requireEnabledUser(User user) {
        if (user == null || user.getId() == null || user.getEnabled() == null || user.getEnabled() != 1) {
            throw new SecurityException("请先登录");
        }
    }
}
