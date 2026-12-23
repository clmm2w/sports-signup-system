package com.example.signupbackend.service;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Component
public class MiniappAiConversationStore {
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(30);
    private static final int DEFAULT_MAX_ENTRIES = 4096;

    private final Clock clock;
    private final Duration ttl;
    private final int maxEntries;
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public MiniappAiConversationStore() {
        this(Clock.systemUTC(), DEFAULT_TTL, DEFAULT_MAX_ENTRIES);
    }

    MiniappAiConversationStore(Clock clock, Duration ttl, int maxEntries) {
        this.clock = Objects.requireNonNull(clock);
        this.ttl = Objects.requireNonNull(ttl);
        if (ttl.isNegative() || ttl.isZero() || maxEntries < 1) {
            throw new IllegalArgumentException("Conversation lifetime and capacity must be positive");
        }
        this.maxEntries = maxEntries;
    }

    public Turn begin(User user, String conversationId, Long selectedEventId) {
        return begin(user, conversationId, selectedEventId, null);
    }

    public synchronized Turn begin(User user, String conversationId, Long selectedEventId, Long selectedSignupId) {
        if (!ResourceAccessPolicy.isEnabled(user) || user.getId() == null || user.getId() < 1) {
            throw new SecurityException("请先登录");
        }
        Owner owner = new Owner(user.getId(), user.getUnitId(), user.getRole(), user.getUserType());
        Instant now = clock.instant();
        removeExpired(now);
        Entry previous = conversationId == null ? null : entries.get(conversationId);
        boolean reuse = previous != null && owner.equals(previous.owner) && now.isBefore(previous.expiresAt);
        boolean contextExpired = conversationId != null && !reuse;
        if (previous != null && previous.owner.userId.equals(owner.userId)) {
            // A different account scope for the same user retires its old conversation ID. Other users cannot retire it.
            entries.remove(conversationId);
        }
        if (!reuse) {
            conversationId = UUID.randomUUID().toString();
        }
        State saved = reuse ? previous.state : null;
        if (saved != null && (!inScope(saved, selectedEventId, selectedSignupId)
                || previous.selectedSignupId != null && selectedSignupId == null)) {
            saved = null;
        }
        long sequence = reuse ? previous.sequence + 1 : 1;
        entries.put(conversationId, new Entry(owner, sequence, saved, now.plus(ttl), selectedSignupId));
        if (entries.size() > maxEntries) {
            Iterator<String> oldest = entries.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
        return new Turn(conversationId, saved, owner, sequence, selectedEventId, selectedSignupId, contextExpired);
    }

    /** Complete only the most recently opened turn. Null clears contextual data. */
    public synchronized boolean commit(Turn turn, State state) {
        Objects.requireNonNull(turn);
        Entry current = entries.get(turn.conversationId);
        if (current == null || !turn.owner.equals(current.owner) || turn.sequence != current.sequence
                || !clock.instant().isBefore(current.expiresAt)
                || (state != null && !inScope(state, turn.selectedEventId, turn.selectedSignupId))) {
            return false;
        }
        entries.put(turn.conversationId, new Entry(current.owner, current.sequence, state, current.expiresAt,
                current.selectedSignupId));
        return true;
    }

    private boolean inScope(State state, Long selectedEventId, Long selectedSignupId) {
        return (selectedEventId == null || selectedEventId.equals(state.eventId))
                && (selectedSignupId == null || selectedSignupId.equals(state.signupId));
    }

    private void removeExpired(Instant now) {
        Iterator<Entry> oldest = entries.values().iterator();
        while (oldest.hasNext()) {
            if (now.isBefore(oldest.next().expiresAt)) return;
            oldest.remove();
        }
    }

    public enum Intent {
        ROSTER, STATUS, ELIGIBILITY, WINDOW, REGULATION, PROJECTS, SCHEDULE, RESULTS, STANDINGS
    }

    /** Filter values come from the authorized query's confirmed configuration. */
    public record State(Long eventId, Long signupId, Intent intent, MiniappAiRosterService.Filter filter,
                        MiniappAiEligibilityService.Pending eligibilityPending) {
        public State(Long eventId, Long signupId, Intent intent, MiniappAiRosterService.Filter filter) {
            this(eventId, signupId, intent, filter, null);
        }

        public State {
            Objects.requireNonNull(intent, "intent");
            if (eventId == null || eventId < 1 || (signupId != null && signupId < 1)) {
                throw new IllegalArgumentException("Conversation context needs a valid event and record");
            }
        }
    }

    public static final class Turn {
        private final String conversationId;
        private final State state;
        private final Owner owner;
        private final long sequence;
        private final Long selectedEventId;
        private final Long selectedSignupId;
        private final boolean contextExpired;

        private Turn(String conversationId, State state, Owner owner, long sequence,
                     Long selectedEventId, Long selectedSignupId, boolean contextExpired) {
            this.conversationId = conversationId;
            this.state = state;
            this.owner = owner;
            this.sequence = sequence;
            this.selectedEventId = selectedEventId;
            this.selectedSignupId = selectedSignupId;
            this.contextExpired = contextExpired;
        }

        public String conversationId() {
            return conversationId;
        }

        public State state() {
            return state;
        }

        public boolean contextExpired() {
            return contextExpired;
        }
    }

    private record Owner(Long userId, Long unitId, String role, String userType) {
    }

    private record Entry(Owner owner, long sequence, State state, Instant expiresAt, Long selectedSignupId) {
    }
}
