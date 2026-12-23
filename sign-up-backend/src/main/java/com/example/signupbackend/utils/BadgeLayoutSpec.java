package com.example.signupbackend.utils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class BadgeLayoutSpec {
    public static final int WIDTH = 1063;
    public static final int HEIGHT = 1535;
    public static final int SAFE_MARGIN = 35;

    public static final int INFO_X = 46;
    public static final int INFO_Y = 490;
    public static final int INFO_WIDTH = 970;
    public static final int INFO_HEIGHT = 610;

    public static final int PHOTO_X = 86;
    public static final int PHOTO_Y = 575;
    public static final int PHOTO_WIDTH = 315;
    public static final int PHOTO_HEIGHT = 410;

    public static final int ROLE_X = 430;
    public static final int ROLE_BASELINE_Y = 1090;
    public static final int ROLE_WIDTH = 370;

    public static final int QR_PANEL_X = 830;
    public static final int QR_PANEL_Y = 912;
    public static final int QR_PANEL_SIZE = 160;
    public static final int QR_X = 838;
    public static final int QR_Y = 920;
    public static final int QR_SIZE = 144;

    public static final double TARGET_RATIO = 90.0 / 130.0;
    public static final double RATIO_TOLERANCE = 0.01;

    public static final String EVENT_STAFF = "event_staff";
    public static final List<String> SIGNUP_ROLES = List.of("athlete", "coach", "leader", "staff");
    public static final List<String> ROLE_ORDER = List.of("athlete", "coach", "leader", "staff", EVENT_STAFF);
    public static final Set<String> ROLE_SET = Set.copyOf(ROLE_ORDER);
    public static final Map<String, String> ROLE_LABELS;

    static {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("athlete", "运动员");
        labels.put("coach", "教练员");
        labels.put("leader", "领队");
        labels.put("staff", "工作人员");
        labels.put(EVENT_STAFF, "主办方人员");
        ROLE_LABELS = Map.copyOf(labels);
    }

    private BadgeLayoutSpec() {
    }

    public static String roleLabel(String role) {
        return ROLE_LABELS.getOrDefault(role, role == null ? "" : role);
    }

    public static String requireRole(String role) {
        String normalized = role == null ? "" : role.trim().toLowerCase(Locale.ROOT);
        if (!ROLE_SET.contains(normalized)) {
            throw new IllegalArgumentException("不支持的名牌角色：" + role);
        }
        return normalized;
    }

    public static boolean supportsEventStaff(String registrationMode) {
        return !"SPORTS_MEET".equals(registrationMode);
    }

    public static void requireRoleAvailable(String role, String registrationMode) {
        if (EVENT_STAFF.equals(role) && !supportsEventStaff(registrationMode)) {
            throw new IllegalArgumentException("该赛事类型暂不支持主办方人员名牌");
        }
    }
}
