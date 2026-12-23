package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventStaffMember;
import com.example.signupbackend.entity.EventStaffRole;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.EventStaffMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

@Service
public class EventStaffService {
    public static final String PHOTO_SCOPE = "event-staff";
    private static final Pattern PHOTO_KEY = Pattern.compile("\\d{4}/\\d{2}/\\d+-[0-9a-f-]{36}\\.(jpg|png|webp)");

    private final EventMapper eventMapper;
    private final EventStaffMapper staffMapper;
    private final String publicBaseUrl;

    public EventStaffService(EventMapper eventMapper, EventStaffMapper staffMapper,
                             @Value("${aliyun.oss.public-base-url:}") String publicBaseUrl) {
        this.eventMapper = eventMapper;
        this.staffMapper = staffMapper;
        this.publicBaseUrl = publicBaseUrl.endsWith("/")
                ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
    }

    @Transactional(readOnly = true)
    public Roster getRoster(Long eventId, User user) {
        requireManageableEvent(eventId, user);
        return new Roster(staffMapper.findRoles(eventId), staffMapper.findMembers(eventId, null));
    }

    @Transactional
    public EventStaffRole saveRole(Long eventId, Long roleId, String name, User user) {
        requireManageableEvent(eventId, user, true);
        EventStaffRole role = roleId == null ? new EventStaffRole() : requireRole(eventId, roleId);
        role.setName(requireName(name, "岗位名称", 20));
        try {
            if (roleId == null) {
                staffMapper.insertRole(eventId, role);
            } else {
                staffMapper.updateRole(eventId, role);
            }
        } catch (DuplicateKeyException e) {
            throw new ConflictException("本赛事已存在同名岗位");
        }
        return role;
    }

    @Transactional
    public void deleteRole(Long eventId, Long roleId, User user) {
        requireManageableEvent(eventId, user, true);
        requireRole(eventId, roleId);
        if (staffMapper.hasMembers(eventId, roleId)) {
            throw new ConflictException("该岗位仍有人员，请先调整人员岗位");
        }
        staffMapper.deleteRole(eventId, roleId);
    }

    @Transactional
    public EventStaffMember saveMember(Long eventId, Long memberId, MemberInput input, User user) {
        requireManageableEvent(eventId, user, true);
        if (input == null) {
            throw new IllegalArgumentException("请填写人员信息");
        }
        EventStaffMember member = memberId == null ? new EventStaffMember() : staffMapper.findMember(eventId, memberId);
        if (member == null) {
            throw new IllegalArgumentException("该人员不属于当前赛事或已删除");
        }
        EventStaffRole role = requireRole(eventId, input.roleId());
        member.setName(requireName(input.name(), "姓名", 50));
        member.setRoleId(role.getId());
        member.setRoleName(role.getName());
        member.setPhotoUrl(normalizePhotoUrl(eventId, input.photoUrl()));
        if (memberId == null) {
            staffMapper.insertMember(eventId, member);
        } else {
            staffMapper.updateMember(eventId, member);
        }
        return member;
    }

    @Transactional
    public void deleteMember(Long eventId, Long memberId, User user) {
        requireManageableEvent(eventId, user, true);
        if (staffMapper.deleteMember(eventId, memberId) == 0) {
            throw new IllegalArgumentException("该人员不属于当前赛事或已删除");
        }
    }

    public void requireManageableEvent(Long eventId, User user) {
        requireManageableEvent(eventId, user, false);
    }

    private void requireManageableEvent(Long eventId, User user, boolean lockForWrite) {
        if (user == null || user.getId() == null || !Integer.valueOf(1).equals(user.getEnabled())) {
            throw new SecurityException("请先登录");
        }
        boolean admin = "admin".equals(user.getRole());
        if (!admin && !"organizer".equals(user.getRole())) {
            throw new SecurityException("无权管理该赛事主办方人员");
        }
        if (eventId == null || eventId <= 0) {
            throw new IllegalArgumentException("请选择赛事");
        }
        // Roster writes take the same event lock as event deletion and serialize role deletion with assignments.
        Event event = lockForWrite ? eventMapper.findByIdForUpdate(eventId) : eventMapper.findById(eventId);
        if (event == null) {
            throw new IllegalArgumentException("赛事不存在");
        }
        if (!admin && !Objects.equals(user.getId(), event.getOrganizerId())
                && !Objects.equals(user.getId(), event.getCreatorId())) {
            throw new SecurityException("无权管理该赛事主办方人员");
        }
        if ("SPORTS_MEET".equals(event.getRegistrationMode())) {
            throw new IllegalArgumentException("当前赛事类型不支持主办方人员名牌");
        }
    }

    private EventStaffRole requireRole(Long eventId, Long roleId) {
        if (roleId == null || roleId <= 0) {
            throw new IllegalArgumentException("请选择岗位");
        }
        EventStaffRole role = staffMapper.findRole(eventId, roleId);
        if (role == null) {
            throw new IllegalArgumentException("该岗位不属于当前赛事或已删除");
        }
        return role;
    }

    private String requireName(String value, String label, int maxLength) {
        String name = value == null ? "" : value.strip();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("请填写" + label);
        }
        if (name.codePointCount(0, name.length()) > maxLength || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(label + "最多可填写" + maxLength + "个字符，且不能包含换行等控制字符");
        }
        return name;
    }

    private String normalizePhotoUrl(Long eventId, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String url = value.strip();
        String prefix = publicBaseUrl + "/" + PHOTO_SCOPE + "/" + eventId + "/";
        if (publicBaseUrl.isBlank() || url.length() > 500 || !url.startsWith(prefix)
                || !PHOTO_KEY.matcher(url.substring(prefix.length())).matches()) {
            throw new IllegalArgumentException("请上传当前赛事的人员照片");
        }
        return url;
    }

    public record Roster(List<EventStaffRole> roles, List<EventStaffMember> members) {
    }

    public record MemberInput(String name, Long roleId, String photoUrl) {
    }

    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }
}
