package com.example.signupbackend.service;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.mapper.UnitMapper;
import com.example.signupbackend.sportsmeet.MeetRoster;
import com.example.signupbackend.sportsmeet.MeetService;
import com.example.signupbackend.sportsmeet.MeetStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.signupbackend.service.MiniappAiEligibilityBusinessService.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MiniappAiMeetEligibilityTest {
    private final MeetService meets = mock(MeetService.class);
    private final MiniappAiMeetEligibility eligibility = new MiniappAiMeetEligibility(meets);
    private final User user = MiniappAiEligibilityBusinessServiceTest.user("unit_admin", 8L);
    private final Event event = MiniappAiEligibilityBusinessServiceTest.event();

    @Test
    void disambiguatesProjectByLiveGenderAndNeverFindsAthleteBirthdaysInTheMeetRoster() {
        when(meets.readUnitEligibility(1L, user)).thenReturn(new MeetService.EligibilitySnapshot(roster(2), "draft"));
        var ambiguous = eligibility.assess(event, user, request("100米", null));
        assertEquals(Status.NEEDS_INPUT, ambiguous.status());
        assertTrue(ambiguous.reason().contains("同名"));
        var otherProject = eligibility.assess(event, user, request("4×100米", "male"));
        assertEquals(Status.NEEDS_INPUT, otherProject.status());
        var selected = eligibility.assess(event, user, request("男子100米", null));
        assertEquals(Status.VERIFIED, selected.status());
        assertNull(selected.profiles().get(0).birthdate());
        assertEquals("stu-2", selected.profiles().get(0).subjectKey());
        assertEquals(1, selected.quotas().get(1).remaining());
    }

    @Test
    void checksTheNextSubmissionAgainstRetainedDraftEntriesAndLabelsThem() {
        when(meets.readUnitEligibility(1L, user)).thenReturn(new MeetService.EligibilitySnapshot(roster(1), "withdrawn"));
        // The existing student is in a different row of the same academy roster.
        var full = eligibility.assess(event, user, request("M-100", null));
        assertEquals(Status.INELIGIBLE, full.status());
        assertEquals(0, full.quotas().get(1).remaining());
        assertTrue(full.quotas().get(1).label().contains("留存名单"));
        var retained = eligibility.assess(event, user, new Request(List.of(new Subject(null, "甲同学", false)),
                null, null, null, "individual", null, "M-100"));
        assertEquals(Status.VERIFIED, retained.status());
        assertEquals("withdrawn", retained.entries().get(0).status());
        assertTrue(retained.reason().contains("仍需提交审核"));
    }

    @Test
    void readsOnlySubmittedPendingOrApprovedAsEffectiveAndPromptsForRelayMembers() {
        when(meets.readUnitEligibility(1L, user)).thenReturn(new MeetService.EligibilitySnapshot(roster(3), "approved"));
        var locked = eligibility.assess(event, user, request("M-100", null));
        assertEquals(Status.INELIGIBLE, locked.status());
        assertTrue(locked.reason().contains("撤回"));
        assertEquals(2, locked.quotas().get(1).remaining());
        var relay = eligibility.assess(event, user, request("M-relay", null));
        assertEquals(Status.NEEDS_INPUT, relay.status());
        assertEquals(NextInput.MEMBERS, relay.nextInput());
    }

    @Test
    void unitSnapshotNeverInitializesOrReadsAnotherCollegesRoster() throws Exception {
        EventMapper events = mock(EventMapper.class);
        MeetStore store = mock(MeetStore.class);
        MeetService actual = new MeetService(events, mock(UnitMapper.class), store);
        event.setRegistrationMode(MeetService.MODE);
        when(events.findById(1L)).thenReturn(event);
        when(store.find(1L)).thenReturn(null);
        assertThrows(IllegalStateException.class, () -> actual.readUnitEligibility(1L, user));
        verify(store, never()).create(anyLong(), anyString(), anyString());
        verify(store, never()).submission(anyLong(), anyLong());

        var stored = new MeetStore.Snapshot();
        var roster = roster(2);
        ObjectMapper json = new ObjectMapper();
        stored.setRosterJson(json.writeValueAsString(new MeetRoster(roster.config(), List.of(8L, 9L), roster.projects(),
                List.of(), List.of(), List.of())));
        when(store.find(1L)).thenReturn(stored);
        User outsider = MiniappAiEligibilityBusinessServiceTest.user("unit_admin", 10L);
        assertThrows(SecurityException.class, () -> actual.readUnitEligibility(1L, outsider));
        verify(store, never()).submission(1L, 10L);
        assertEquals("draft", actual.readUnitEligibility(1L, user).status());
        verify(store).submission(1L, 8L);
        verify(store, never()).submissions(anyLong());
        verify(store, never()).createSubmission(anyLong(), anyLong(), anyString());
    }

    private static Request request(String label, String gender) {
        return new Request(List.of(new Subject(null, "乙同学", false)), null, null, null, null, gender, label);
    }

    private static MeetRoster roster(int maxPerProject) {
        return new MeetRoster(new MeetRoster.Config(30, 2, maxPerProject, 1), List.of(8L), List.of(
                new MeetRoster.Project("M-100", "100M", "100米", "男", "individual"),
                new MeetRoster.Project("F-100", "100M", "100米", "女", "individual"),
                new MeetRoster.Project("M-relay", "4X100", "4×100米接力", "男", "relay")), List.of(
                new MeetRoster.Student("stu-1", "甲同学", "男", "test-no-1", 8L),
                new MeetRoster.Student("stu-2", "乙同学", "男", "test-no-2", 8L)),
                List.of(new MeetRoster.Entry("stu-1", "M-100")), List.of());
    }
}
