package com.example.signupbackend.controller;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.mapper.*;
import com.example.signupbackend.utils.AuthUserResolver;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ContestGroupItemAuthorizationTest {
    private final ContestGroupItemController controller = new ContestGroupItemController();
    private final ContestGroupMapper groups = mock(ContestGroupMapper.class);
    private final ContestMapper contests = mock(ContestMapper.class);
    private final EventMapper events = mock(EventMapper.class);
    private final SignupDetailMapper details = mock(SignupDetailMapper.class);
    private final ContestGroupItemMapper items = mock(ContestGroupItemMapper.class);
    private final AuthUserResolver auth = mock(AuthUserResolver.class);

    @Test void mixedGroupBatchDoesNotDeleteAnythingBeforeCompleteAuthorization() {
        setup("organizer");
        when(groups.findById(1L)).thenReturn(group(1L, 10L, 100L));
        when(groups.findById(2L)).thenReturn(group(2L, 11L, 101L));
        when(contests.findById(10L)).thenReturn(contest(10L, 100L));
        when(contests.findById(11L)).thenReturn(contest(11L, 101L));
        when(events.findById(100L)).thenReturn(event(7L));
        when(events.findById(101L)).thenReturn(event(8L));
        assertThrows(SecurityException.class, () -> controller.createBatch("Bearer test", List.of(item(1L), item(2L))));
        verify(items, never()).deleteByContestGroupId(any());
        verify(items, never()).insert(any());
    }

    @Test void inconsistentStoredGroupCannotAuthorizeThroughForgedEvent() {
        setup("admin");
        when(groups.findById(1L)).thenReturn(group(1L, 10L, 100L));
        when(contests.findById(10L)).thenReturn(contest(10L, 101L));
        assertThrows(IllegalArgumentException.class, () -> controller.replace("Bearer test", 1L, List.of()));
        verifyNoInteractions(items);
    }

    private void setup(String role) {
        ReflectionTestUtils.setField(controller, "contestGroupMapper", groups);
        ReflectionTestUtils.setField(controller, "contestMapper", contests);
        ReflectionTestUtils.setField(controller, "eventMapper", events);
        ReflectionTestUtils.setField(controller, "signupDetailMapper", details);
        ReflectionTestUtils.setField(controller, "contestGroupItemMapper", items);
        ReflectionTestUtils.setField(controller, "authUserResolver", auth);
        User user = new User(); user.setId(7L); user.setRole(role); user.setEnabled(1);
        when(auth.resolve("Bearer test")).thenReturn(user);
    }
    private ContestGroup group(Long id, Long contest, Long event) {
        ContestGroup group = new ContestGroup(); group.setId(id); group.setContestId(contest); group.setEventId(event); return group;
    }
    private Contest contest(Long id, Long event) {
        Contest contest = new Contest(); contest.setId(id); contest.setEventId(event); return contest;
    }
    private Event event(Long organizer) { Event event = new Event(); event.setOrganizerId(organizer); return event; }
    private ContestGroupItem item(Long group) { ContestGroupItem item = new ContestGroupItem(); item.setContestGroupId(group); return item; }
}
