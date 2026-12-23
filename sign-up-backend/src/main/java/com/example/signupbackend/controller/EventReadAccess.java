package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.function.Function;

/** The publication boundary applies to the saved event and all its registration metadata. */
@Component
@RequiredArgsConstructor
class EventReadAccess {
    private final AuthUserResolver auth;
    private final EventMapper events;

    void require(String token, Long eventId) {
        if (eventId == null) throw denied();
        require(token,events.findById(eventId));
    }

    void require(String token, Event stored) {
        if (stored == null || !("approved".equals(stored.getAuditStatus())
                || ResourceAccessPolicy.canManageEvent(auth.resolve(token),stored))) throw denied();
    }

    void requirePage(String token, Long eventId) {
        if (eventId != null) require(token,eventId);
        else if (!ResourceAccessPolicy.isAdmin(auth.resolve(token))) throw denied();
    }

    // Some back-office pages request all groups at once. Avoid a database lookup per group.
    <T> List<T> visible(String token, List<T> rows, Function<T,Long> eventId) {
        if (rows.isEmpty()) return rows;
        var user = auth.resolve(token);
        if (ResourceAccessPolicy.isAdmin(user)) return rows;
        Long manager = ResourceAccessPolicy.isBackoffice(user) ? user.getId() : null;
        var allowed = new HashSet<>(events.findPublishedOrManagedIds(manager));
        return rows.stream().filter(item -> allowed.contains(eventId.apply(item))).toList();
    }

    private SecurityException denied() {
        return new SecurityException("赛事尚未公开或无权查看");
    }
}
