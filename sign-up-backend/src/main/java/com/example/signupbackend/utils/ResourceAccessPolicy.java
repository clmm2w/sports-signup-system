package com.example.signupbackend.utils;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.Signup;
import com.example.signupbackend.entity.User;
import java.util.Objects;
import java.util.function.Function;

/** Shared resource ownership rules. Callers must load stored resources before authorizing mutations. */
public final class ResourceAccessPolicy {
    private ResourceAccessPolicy() {}

    public static boolean isEnabled(User user) {
        return user != null && Integer.valueOf(1).equals(user.getEnabled());
    }

    public static boolean isAdmin(User user) {
        return isEnabled(user) && "admin".equals(user.getRole());
    }

    public static boolean isBackoffice(User user) {
        return isEnabled(user) && ("admin".equals(user.getRole()) || "organizer".equals(user.getRole()));
    }

    public static boolean isUnitAdmin(User user) {
        return isEnabled(user) && "user".equals(user.getRole()) && user.getUnitId() != null
                && (user.getUserType() == null || "unit_admin".equals(user.getUserType()));
    }

    public static boolean canManageEvent(User user, Event event) {
        return event != null && (isAdmin(user) || (isBackoffice(user) && user.getId() != null
                && (Objects.equals(event.getOrganizerId(), user.getId())
                || Objects.equals(event.getCreatorId(), user.getId()))));
    }

    public static boolean canManageSignup(User user, Signup signup, Function<Long, Event> events) {
        if (signup == null || !isBackoffice(user)) return false;
        return isAdmin(user) || (signup.getEventId() != null && canManageEvent(user, events.apply(signup.getEventId())));
    }

    public static boolean canReadSignup(User user, Signup signup, Function<Long, Event> events) {
        return signup != null && ((isUnitAdmin(user) && Objects.equals(user.getUnitId(), signup.getUnitId()))
                || canManageSignup(user, signup, events));
    }

    public static void requireSignupReader(User user) {
        if (!isBackoffice(user) && !isUnitAdmin(user)) throw new SecurityException("无权查看报名信息");
    }
}
