package com.example.signupbackend.controller;

import com.example.signupbackend.entity.*;
import com.example.signupbackend.service.*;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.ResourceAccessPolicy;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResourceAuthorizationTest {
    private final AuthUserResolver auth = mock(AuthUserResolver.class);
    private final EventService events = mock(EventService.class);
    private final SignupService signups = mock(SignupService.class);
    private final SignupDetailService details = mock(SignupDetailService.class);
    private final SignupCoachService signupCoaches = mock(SignupCoachService.class);
    private final ContestService contests = mock(ContestService.class);
    private final ContestGroupService groups = mock(ContestGroupService.class);
    private final CoachService coaches = mock(CoachService.class);
    private static final String TOKEN = "Bearer test";

    @Test void policyProtectsRoleAndOwnershipBoundaries() {
        Signup signup = signup(1L, 10L, 20L);
        Event event = event(10L, 7L);
        assertTrue(ResourceAccessPolicy.canReadSignup(user("admin", 1L, null, null), signup, id -> event));
        assertTrue(ResourceAccessPolicy.canReadSignup(user("organizer", 7L, null, null), signup, id -> event));
        assertFalse(ResourceAccessPolicy.canReadSignup(user("organizer", 8L, null, null), signup, id -> event));
        assertTrue(ResourceAccessPolicy.canReadSignup(user("user", 2L, 20L, "unit_admin"), signup, id -> event));
        assertFalse(ResourceAccessPolicy.canReadSignup(user("user", 3L, 21L, "unit_admin"), signup, id -> event));
        assertFalse(ResourceAccessPolicy.canReadSignup(user("user", 4L, 20L, "athlete"), signup, id -> event));
        User disabled = user("admin", 1L, null, null); disabled.setEnabled(0);
        assertFalse(ResourceAccessPolicy.canReadSignup(disabled, signup, id -> event));
        assertFalse(ResourceAccessPolicy.canReadSignup(null, signup, id -> event));
    }

    @Test void ordinaryUserCannotCreateProjectOrGroup() {
        login(user("user", 2L, 20L, "unit_admin"));
        assertThrows(SecurityException.class, () -> contestController().createContest(TOKEN, contest(1L, 10L)));
        assertThrows(SecurityException.class, () -> groupController().createContestGroup(TOKEN, group(2L, 1L, 10L)));
        verifyNoInteractions(contests, groups, events);
    }

    @Test void projectUpdateAuthorizesStoredEventRatherThanForgedBody() {
        login(user("organizer", 7L, null, null));
        when(contests.findById(1L)).thenReturn(contest(1L, 11L));
        when(events.findById(11L)).thenReturn(event(11L, 8L));
        assertThrows(SecurityException.class, () -> contestController().updateContest(TOKEN, contest(1L, 10L)));
        verify(contests, never()).updateContest(any());
    }

    @Test void projectCannotBeMovedBetweenEventsEvenByOwner() {
        login(user("organizer", 7L, null, null));
        when(contests.findById(1L)).thenReturn(contest(1L, 10L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        assertThrows(IllegalArgumentException.class, () -> contestController().updateContest(TOKEN, contest(1L, 11L)));
        verify(contests, never()).updateContest(any());
    }

    @Test void mixedProjectBatchIsRejectedBeforeAnyWrite() {
        login(user("organizer", 7L, null, null));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        when(events.findById(11L)).thenReturn(event(11L, 8L));
        List<Contest> batch = List.of(contest(1L, 10L), contest(2L, 11L));
        assertThrows(SecurityException.class, () -> contestController().createBatchContests(TOKEN, batch));
        verify(contests, never()).createBatch(any());
    }

    @Test void mixedProjectDeleteBatchIsRejectedBeforeAnyWrite() {
        login(user("organizer", 7L, null, null));
        when(contests.findById(1L)).thenReturn(contest(1L, 10L));
        when(contests.findById(2L)).thenReturn(contest(2L, 11L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        when(events.findById(11L)).thenReturn(event(11L, 8L));
        assertThrows(SecurityException.class, () -> contestController().deleteBatch(TOKEN, List.of(1L, 2L)));
        verify(contests, never()).deleteBatch(any());
    }

    @Test void ownedProjectUpdatePreservesParentWhenOmitted() {
        login(user("organizer", 7L, null, null));
        when(contests.findById(1L)).thenReturn(contest(1L, 10L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        Contest request = contest(1L, null);
        assertEquals(200, contestController().updateContest(TOKEN, request).getCode());
        assertEquals(10L, request.getEventId());
        verify(contests).updateContest(request);
    }

    @Test void groupCannotClaimDifferentEventFromItsParentProject() {
        login(user("organizer", 7L, null, null));
        when(contests.findById(1L)).thenReturn(contest(1L, 11L));
        assertThrows(IllegalArgumentException.class,
                () -> groupController().createContestGroup(TOKEN, group(2L, 1L, 10L)));
        verify(groups, never()).createContestGroup(any());
    }

    @Test void groupUpdateAuthorizesStoredResourceAndRejectsParentChange() {
        login(user("organizer", 7L, null, null));
        when(groups.findById(2L)).thenReturn(group(2L, 1L, 10L));
        when(contests.findById(1L)).thenReturn(contest(1L, 10L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        assertThrows(IllegalArgumentException.class,
                () -> groupController().updateContestGroup(TOKEN, group(2L, 3L, 10L)));
        verify(groups, never()).updateContestGroup(any());
    }

    @Test void mixedGroupBatchIsRejectedBeforeAnyWrite() {
        login(user("organizer", 7L, null, null));
        when(contests.findById(1L)).thenReturn(contest(1L, 10L));
        when(contests.findById(3L)).thenReturn(contest(3L, 11L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        when(events.findById(11L)).thenReturn(event(11L, 8L));
        assertThrows(SecurityException.class, () -> groupController().createBatchContestGroups(TOKEN,
                List.of(group(2L, 1L, 10L), group(4L, 3L, 11L))));
        verify(groups, never()).createBatch(any());
    }

    @Test void ownedGroupCreateInfersEventFromItsParentProject() {
        login(user("organizer", 7L, null, null));
        when(contests.findById(1L)).thenReturn(contest(1L, 10L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        ContestGroup request = group(2L, 1L, null);
        assertEquals(200, groupController().createContestGroup(TOKEN, request).getCode());
        assertEquals(10L, request.getEventId());
        verify(groups).createContestGroup(request);
    }

    @Test void organizerCannotMutateAnotherEventsSignupThroughLegacyActions() {
        login(user("organizer", 7L, null, null));
        when(signups.getSignupById(1L)).thenReturn(signup(1L, 11L, 20L));
        when(events.findById(11L)).thenReturn(event(11L, 8L));
        SignupController controller = signupController();
        assertEquals(403, controller.updateStatus(TOKEN, 1L, Map.of("status", "approved")).getCode());
        assertEquals(403, controller.deleteSignup(TOKEN, 1L).getCode());
        assertEquals(403, controller.withdrawSignup(TOKEN, 1L).getCode());
        verify(signups, never()).updateStatus(any(), any());
        verify(signups, never()).deleteSignup(any());
        verify(signups, never()).withdrawSignup(any());
    }

    @Test void mixedSignupDeleteBatchDoesNotDeleteAuthorizedSubset() {
        login(user("organizer", 7L, null, null));
        when(signups.getSignupById(1L)).thenReturn(signup(1L, 10L, 20L));
        when(signups.getSignupById(2L)).thenReturn(signup(2L, 11L, 20L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        when(events.findById(11L)).thenReturn(event(11L, 8L));
        assertEquals(403, signupController().deleteBatch(TOKEN, List.of(1L, 2L)).getCode());
        verify(signups, never()).deleteBatch(any());
    }

    @Test void unitAdminKeepsOwnWithdrawPermissionButCannotDeleteSignup() {
        login(user("user", 2L, 20L, "unit_admin"));
        when(signups.getSignupById(1L)).thenReturn(signup(1L, 10L, 20L));
        SignupController controller = signupController();
        assertEquals(200, controller.withdrawSignup(TOKEN, 1L).getCode());
        assertEquals(403, controller.deleteSignup(TOKEN, 1L).getCode());
        verify(signups).withdrawSignup(1L);
        verify(signups, never()).deleteSignup(any());
    }

    @Test void ownedOrganizerCanUpdateAndDeleteSignup() {
        login(user("organizer", 7L, null, null));
        when(signups.getSignupById(1L)).thenReturn(signup(1L, 10L, 20L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        SignupController controller = signupController();
        assertEquals(200, controller.updateStatus(TOKEN, 1L, Map.of("status", "pending")).getCode());
        assertEquals(200, controller.deleteSignup(TOKEN, 1L).getCode());
        verify(signups).updateStatus(1L, "pending");
        verify(signups).deleteSignup(1L);
    }

    @Test void eventSignupListIsFilteredOnServerForUnitAdmin() {
        login(user("user", 2L, 20L, "unit_admin"));
        Signup own = signup(1L, 10L, 20L);
        when(signups.getSignupsByEventId(10L)).thenReturn(List.of(own, signup(2L, 10L, 21L)));
        assertEquals(List.of(own), signupController().getSignupsByEventId(TOKEN, 10L).getData());
        verifyNoInteractions(events);
    }

    @Test void eventSignupListIsFilteredForOrganizer() {
        login(user("organizer", 7L, null, null));
        when(signups.getSignupsByEventId(11L)).thenReturn(List.of(signup(2L, 11L, 20L)));
        when(events.findById(11L)).thenReturn(event(11L, 8L));
        assertTrue(signupController().getSignupsByEventId(TOKEN, 11L).getData().isEmpty());
    }

    @Test void globalSignupListQueriesOnlyVisibleScope() {
        login(user("user", 2L, 20L, "unit_admin"));
        Signup own = signup(1L, 10L, 20L);
        when(signups.getSignupsByUnitId(20L)).thenReturn(List.of(own));
        assertEquals(List.of(own), signupController().getSignupList(TOKEN).getData());
        verify(signups, never()).findAll();
        login(user("organizer", 7L, null, null));
        when(signups.findByEventOrganizerId(7L)).thenReturn(List.of(own));
        assertEquals(List.of(own), signupController().getSignupList(TOKEN).getData());
    }

    @Test void athleteCannotReadWholeSignupEvenInOwnUnit() {
        login(user("user", 3L, 20L, "athlete"));
        assertThrows(SecurityException.class, () -> signupController().getSignupList(TOKEN));
        assertThrows(SecurityException.class, () -> detailController().getSignupDetailList(TOKEN, 1L));
        assertThrows(SecurityException.class, () -> signupCoachController().getSignupCoachList(TOKEN, 1L));
        verifyNoInteractions(signups, details, signupCoaches);
    }

    @Test void paginationScopesBothRowsAndTotalBeforeReturning() {
        login(user("organizer", 7L, null, null));
        Map<String, Object> scoped = Map.of("list", List.of(), "total", 0, "page", 1, "size", 10, "pages", 0);
        when(signups.findScopedPage(null, null, null, 1, 10, 7L)).thenReturn(scoped);
        assertSame(scoped, signupController().getSignupListWithPage(TOKEN, null, null, null, 1, 10).getData());
        login(user("user", 2L, 20L, "unit_admin"));
        when(signups.findScopedPage(null, 20L, null, 1, 10, null)).thenReturn(scoped);
        assertSame(scoped, signupController().getSignupListWithPage(TOKEN, null, null, null, 1, 10).getData());
        assertEquals(403, signupController().getSignupListWithPage(TOKEN, null, 21L, null, 1, 10).getCode());
    }

    @Test void ownUnitCanReadSignupDetailsAndCoachSelectionsForEditing() {
        login(user("user", 2L, 20L, "unit_admin"));
        when(signups.getSignupById(1L)).thenReturn(signup(1L, 10L, 20L));
        SignupDetail detail = detail(3L, 1L);
        SignupCoach coach = new SignupCoach(); coach.setSignupId(1L);
        when(details.findBySignupId(1L)).thenReturn(List.of(detail));
        when(signupCoaches.findBySignupId(1L)).thenReturn(List.of(coach));
        assertEquals(List.of(detail), detailController().getSignupDetailList(TOKEN, 1L).getData());
        assertEquals(List.of(coach), signupCoachController().getSignupCoachList(TOKEN, 1L).getData());
    }

    @Test void crossUnitDetailsAndCoachSelectionsAreDeniedBeforeSensitiveQuery() {
        login(user("user", 2L, 20L, "unit_admin"));
        when(signups.getSignupById(1L)).thenReturn(signup(1L, 10L, 21L));
        assertThrows(SecurityException.class, () -> detailController().getSignupDetailList(TOKEN, 1L));
        assertThrows(SecurityException.class, () -> signupCoachController().getSignupCoachList(TOKEN, 1L));
        verifyNoInteractions(details, signupCoaches);
    }

    @Test void unscopedSensitiveListsAreAdminOnlyWithoutReadingRows() {
        for (User user : List.of(user("user", 2L, 20L, "unit_admin"), user("organizer", 7L, null, null))) {
            login(user);
            assertThrows(SecurityException.class, () -> detailController().getSignupDetailList(TOKEN, null));
            assertThrows(SecurityException.class, () -> detailController().getSignupDetailFullList(TOKEN));
            assertThrows(SecurityException.class, () -> signupCoachController().getSignupCoachList(TOKEN, null));
        }
        verifyNoInteractions(details, signupCoaches, signups);
    }

    @Test void detailCannotMoveToAnotherSignupThroughForgedBody() {
        login(user("organizer", 7L, null, null));
        when(details.findById(3L)).thenReturn(detail(3L, 1L));
        when(signups.getSignupById(1L)).thenReturn(signup(1L, 10L, 20L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        assertThrows(IllegalArgumentException.class, () -> detailController().updateSignupDetail(TOKEN, detail(3L, 2L)));
        verify(details, never()).updateSignupDetail(any());
    }

    @Test void mixedDetailDeleteBatchDoesNotDeleteAuthorizedSubset() {
        login(user("organizer", 7L, null, null));
        when(details.findById(3L)).thenReturn(detail(3L, 1L));
        when(details.findById(4L)).thenReturn(detail(4L, 2L));
        when(signups.getSignupById(1L)).thenReturn(signup(1L, 10L, 20L));
        when(signups.getSignupById(2L)).thenReturn(signup(2L, 11L, 21L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        when(events.findById(11L)).thenReturn(event(11L, 8L));
        assertThrows(SecurityException.class, () -> detailController().deleteBatch(TOKEN, List.of(3L, 4L)));
        verify(details, never()).deleteBatch(any());
    }

    @Test void ownedOrganizerKeepsIndividualDetailUpdate() {
        login(user("organizer", 7L, null, null));
        when(details.findById(3L)).thenReturn(detail(3L, 1L));
        when(signups.getSignupById(1L)).thenReturn(signup(1L, 10L, 20L));
        when(events.findById(10L)).thenReturn(event(10L, 7L));
        SignupDetail request = detail(3L, 1L);
        assertEquals(200, detailController().updateSignupDetail(TOKEN, request).getCode());
        verify(details).updateSignupDetail(request);
    }

    @Test void coachUpdateAuthorizesStoredUnitRatherThanForgedBody() {
        login(user("user", 2L, 20L, "unit_admin"));
        when(coaches.findById(3L)).thenReturn(coach(3L, 21L));
        assertThrows(SecurityException.class, () -> coachController().updateCoach(TOKEN, coach(3L, 20L)));
        verify(coaches, never()).updateCoach(any());
    }

    @Test void coachCannotChangeUnitEvenWhenAdmin() {
        login(user("admin", 1L, null, null));
        when(coaches.findById(3L)).thenReturn(coach(3L, 21L));
        assertThrows(IllegalArgumentException.class, () -> coachController().updateCoach(TOKEN, coach(3L, 20L)));
        verify(coaches, never()).updateCoach(any());
    }

    @Test void ownUnitCoachEditStillSucceeds() {
        login(user("user", 2L, 20L, "unit_admin"));
        when(coaches.findById(3L)).thenReturn(coach(3L, 20L));
        Coach request = coach(3L, 20L);
        assertEquals(200, coachController().updateCoach(TOKEN, request).getCode());
        verify(coaches).updateCoach(request);
    }

    @Test void stoppedLegacyWritesRemainStopped() {
        assertEquals(410, signupController().createSignup().getCode());
        assertEquals(410, signupController().updateSignup().getCode());
        assertEquals(410, detailController().createSignupDetail().getCode());
        assertEquals(410, signupCoachController().createSignupCoach().getCode());
        assertEquals(410, signupCoachController().deleteSignupCoach(1L).getCode());
    }

    private void login(User user) { when(auth.resolve(TOKEN)).thenReturn(user); }
    private <T> T wire(T controller) {
        ReflectionTestUtils.setField(controller, "authUserResolver", auth);
        return controller;
    }
    private SignupController signupController() {
        SignupController c = wire(new SignupController());
        ReflectionTestUtils.setField(c, "signupService", signups);
        ReflectionTestUtils.setField(c, "eventService", events); return c;
    }
    private SignupDetailController detailController() {
        SignupDetailController c = wire(new SignupDetailController());
        ReflectionTestUtils.setField(c, "signupService", signups);
        ReflectionTestUtils.setField(c, "eventService", events);
        ReflectionTestUtils.setField(c, "signupDetailService", details); return c;
    }
    private SignupCoachController signupCoachController() {
        SignupCoachController c = wire(new SignupCoachController());
        ReflectionTestUtils.setField(c, "signupService", signups);
        ReflectionTestUtils.setField(c, "eventService", events);
        ReflectionTestUtils.setField(c, "signupCoachService", signupCoaches); return c;
    }
    private ContestController contestController() {
        ContestController c = wire(new ContestController());
        ReflectionTestUtils.setField(c, "contestService", contests);
        ReflectionTestUtils.setField(c, "eventService", events); return c;
    }
    private ContestGroupController groupController() {
        ContestGroupController c = wire(new ContestGroupController());
        ReflectionTestUtils.setField(c, "contestGroupService", groups);
        ReflectionTestUtils.setField(c, "contestService", contests);
        ReflectionTestUtils.setField(c, "eventService", events); return c;
    }
    private CoachController coachController() {
        CoachController c = wire(new CoachController());
        ReflectionTestUtils.setField(c, "coachService", coaches); return c;
    }
    private static User user(String role, Long id, Long unitId, String type) {
        User u = new User(); u.setRole(role); u.setId(id); u.setUnitId(unitId); u.setUserType(type); u.setEnabled(1); return u;
    }
    private static Event event(Long id, Long organizer) {
        Event e = new Event(); e.setId(id); e.setOrganizerId(organizer); return e;
    }
    private static Signup signup(Long id, Long event, Long unit) {
        Signup s = new Signup(); s.setId(id); s.setEventId(event); s.setUnitId(unit); return s;
    }
    private static Contest contest(Long id, Long event) {
        Contest c = new Contest(); c.setId(id); c.setEventId(event); return c;
    }
    private static ContestGroup group(Long id, Long contest, Long event) {
        ContestGroup g = new ContestGroup(); g.setId(id); g.setContestId(contest); g.setEventId(event); return g;
    }
    private static SignupDetail detail(Long id, Long signup) {
        SignupDetail d = new SignupDetail(); d.setId(id); d.setSignupId(signup); return d;
    }
    private static Coach coach(Long id, Long unit) {
        Coach c = new Coach(); c.setId(id); c.setUnitId(unit); return c;
    }
}
