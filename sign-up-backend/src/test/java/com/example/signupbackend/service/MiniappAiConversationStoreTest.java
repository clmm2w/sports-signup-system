package com.example.signupbackend.service;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.MiniappAiConversationStore.Intent;
import com.example.signupbackend.service.MiniappAiConversationStore.State;
import com.example.signupbackend.service.MiniappAiRosterService.Filter;
import com.example.signupbackend.service.MiniappAiRosterService.SignupType;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MiniappAiConversationStoreTest {
    private static final Duration TTL = Duration.ofMinutes(30);
    private final MutableClock clock = new MutableClock();
    private final MiniappAiConversationStore store = new MiniappAiConversationStore(clock, TTL, 3);
    private final User owner = user(4L, 9L, "unit_admin");

    @Test
    void issuesOpaqueIdsAndRestoresOnlyTheOwnersCommittedMetadata() {
        String unrecognizedId = UUID.randomUUID().toString();
        var first = store.begin(owner, unrecognizedId, 7L, 21L);
        assertNotEquals(unrecognizedId, first.conversationId());
        assertEquals(first.conversationId(), UUID.fromString(first.conversationId()).toString());
        assertNull(first.state());
        assertTrue(first.contextExpired());

        State saved = new State(7L, 21L, Intent.ROSTER, new Filter(SignupType.INDIVIDUAL, "少年组", "品势"));
        assertTrue(store.commit(first, saved));

        User differentOwner = user(5L, 9L, "unit_admin");
        var other = store.begin(differentOwner, first.conversationId(), 7L, 21L);
        assertNull(other.state());
        assertNotEquals(first.conversationId(), other.conversationId());

        var followup = store.begin(owner, first.conversationId(), 7L, 21L);
        assertEquals(first.conversationId(), followup.conversationId());
        assertEquals(saved, followup.state());
        assertFalse(followup.contextExpired());
    }

    @Test
    void changingUnitOrRoleInvalidatesAttemptsToReuseThePreviousContext() {
        var first = store.begin(owner, null, 7L);
        assertTrue(store.commit(first, state(7L, null, Intent.ROSTER)));

        User switched = user(owner.getId(), 12L, "unit_admin");
        var second = store.begin(switched, first.conversationId(), 7L);
        assertNull(second.state());
        assertNotEquals(first.conversationId(), second.conversationId());
        assertNull(store.begin(owner, first.conversationId(), 7L).state());

        assertTrue(store.commit(second, state(7L, null, Intent.STATUS)));
        User athlete = user(owner.getId(), switched.getUnitId(), "athlete");
        assertNull(store.begin(athlete, second.conversationId(), null).state());
        assertFalse(store.commit(second, state(7L, null, Intent.STATUS)));

        assertThrows(SecurityException.class, () -> store.begin(null, null, 7L));
    }

    @Test
    void selectingADifferentEventOrRecordClearsTheOldFilterScope() {
        var first = store.begin(owner, null, 7L, 21L);
        assertTrue(store.commit(first, state(7L, 21L, Intent.ROSTER)));

        var differentRecord = store.begin(owner, first.conversationId(), 7L, 22L);
        assertNull(differentRecord.state());
        assertFalse(store.commit(differentRecord, state(7L, 21L, Intent.ROSTER)));
        assertTrue(store.commit(differentRecord, state(7L, 22L, Intent.STATUS)));

        var differentEvent = store.begin(owner, first.conversationId(), 11L);
        assertNull(differentEvent.state());
        assertFalse(store.commit(differentEvent, state(7L, 22L, Intent.ROSTER)));
        assertTrue(store.commit(differentEvent, state(11L, null, Intent.PROJECTS)));
        assertEquals(11L, store.begin(owner, first.conversationId(), null).state().eventId());
    }

    @Test
    void olderInFlightResponsesCannotOverwriteANewerTurn() {
        var first = store.begin(owner, null, 7L);
        assertTrue(store.commit(first, state(7L, null, Intent.ROSTER)));
        var slow = store.begin(owner, first.conversationId(), 7L);
        var newer = store.begin(owner, first.conversationId(), 7L);

        assertEquals(Intent.ROSTER, newer.state().intent());
        assertTrue(store.commit(newer, state(7L, null, Intent.STATUS)));
        assertFalse(store.commit(slow, state(7L, null, Intent.WINDOW)));
        var after = store.begin(owner, first.conversationId(), 7L);
        assertEquals(Intent.STATUS, after.state().intent());
        assertTrue(store.commit(after, null));
        assertNull(store.begin(owner, first.conversationId(), 7L).state());
    }

    @Test
    void preservesEventToMatchingRecordButClearsFiltersAfterLeavingAnExplicitRecord() {
        var first = store.begin(owner, null, 7L);
        State saved = state(7L, 21L, Intent.ROSTER);
        assertTrue(store.commit(first, saved));
        var record = store.begin(owner, first.conversationId(), 7L, 21L);
        assertEquals(saved, record.state());
        assertTrue(store.commit(record, saved));

        var event = store.begin(owner, record.conversationId(), 7L);
        assertNull(event.state());
        assertFalse(event.contextExpired());
    }

    @Test
    void expiresIdleThreadsAndRejectsLateWrites() {
        var first = store.begin(owner, null, 7L);
        assertTrue(store.commit(first, state(7L, null, Intent.ROSTER)));
        clock.advance(TTL.minusMinutes(1));
        var kept = store.begin(owner, first.conversationId(), 7L);
        assertEquals(first.conversationId(), kept.conversationId());
        clock.advance(TTL);

        assertFalse(store.commit(kept, state(7L, null, Intent.STATUS)));
        var expired = store.begin(owner, first.conversationId(), 7L);
        assertNull(expired.state());
        assertTrue(expired.contextExpired());
        assertNotEquals(first.conversationId(), expired.conversationId());
    }

    @Test
    void capacityEvictsTheLeastRecentlyOpenedThread() {
        var original = store.begin(owner, null, 7L);
        var oldest = store.begin(owner, null, 11L);
        store.begin(owner, null, 13L);
        store.begin(owner, original.conversationId(), 7L);
        store.begin(owner, null, 17L);

        assertFalse(store.commit(oldest, state(11L, null, Intent.ROSTER)));
        assertEquals(original.conversationId(), store.begin(owner, original.conversationId(), 7L).conversationId());
    }

    private static State state(Long eventId, Long signupId, Intent intent) {
        return new State(eventId, signupId, intent, null);
    }

    private static User user(Long id, Long unitId, String userType) {
        User user = new User();
        user.setId(id);
        user.setUnitId(unitId);
        user.setRole("user");
        user.setUserType(userType);
        user.setEnabled(1);
        return user;
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-07T00:00:00Z");

        void advance(Duration elapsed) {
            now = now.plus(elapsed);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
