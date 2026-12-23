package com.example.signupbackend.controller;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.SignupDetailPageResult;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.service.AthleteService;
import com.example.signupbackend.service.ContestGroupService;
import com.example.signupbackend.service.ContestService;
import com.example.signupbackend.service.EventService;
import com.example.signupbackend.service.SignupDetailService;
import com.example.signupbackend.service.SignupService;
import com.example.signupbackend.service.UnitService;
import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupDetailControllerPageTest {
    @Mock
    private SignupDetailService signupDetailService;
    @Mock
    private SignupService signupService;
    @Mock
    private EventService eventService;
    @Mock
    private UnitService unitService;
    @Mock
    private AthleteService athleteService;
    @Mock
    private ContestGroupService contestGroupService;
    @Mock
    private ContestService contestService;
    @Mock
    private AuthUserResolver authUserResolver;
    @InjectMocks
    private SignupDetailController controller;

    @Test
    void adminCanQueryAnyEventWithoutOrganizerSqlScope() {
        User admin = authenticatedUser(1L, "admin");
        Event event = event(11L, 7L, 8L);
        SignupDetailPageResult pageResult = new SignupDetailPageResult();
        when(eventService.findById(11L)).thenReturn(event);
        when(signupDetailService.findPage(11L, null, null, null, 1, 20, null)).thenReturn(pageResult);

        Response<?> response = controller.getSignupDetailPage(
                "Bearer token", 11L, null, null, null, 1, 20);

        assertEquals(200, response.getCode());
        assertSame(pageResult, response.getData());
    }

    @Test
    void organizerCanQueryOwnedEventAndSqlReceivesOrganizerScope() {
        User organizer = authenticatedUser(7L, "organizer");
        Event event = event(11L, 7L, 8L);
        SignupDetailPageResult pageResult = new SignupDetailPageResult();
        when(eventService.findById(11L)).thenReturn(event);
        when(signupDetailService.findPage(11L, "长青", 3L, "女", 2, 50, 7L)).thenReturn(pageResult);

        Response<?> response = controller.getSignupDetailPage(
                "Bearer token", 11L, "长青", 3L, "女", 2, 50);

        assertEquals(200, response.getCode());
        assertSame(pageResult, response.getData());
    }

    @Test
    void adminCanLoadCompleteProjectPageWithoutSplittingItsRows() {
        authenticatedUser(1L, "admin");
        Event event = event(11L, 7L, 8L);
        SignupDetailPageResult groupedResult = new SignupDetailPageResult();
        when(eventService.findById(11L)).thenReturn(event);
        when(signupDetailService.findGroupedList(11L, "长青", null, null, 2, 5, false, null))
                .thenReturn(groupedResult);

        Response<?> response = controller.getSignupDetailGroupedList(
                "Bearer token", 11L, "长青", null, null, 2, 5, false);

        assertEquals(200, response.getCode());
        assertSame(groupedResult, response.getData());
    }

    @Test
    void organizerCannotQueryAnotherOrganizersEvent() {
        authenticatedUser(7L, "organizer");
        when(eventService.findById(11L)).thenReturn(event(11L, 9L, 8L));

        Response<?> response = controller.getSignupDetailPage(
                "Bearer token", 11L, null, null, null, 1, 20);

        assertEquals(403, response.getCode());
        verify(signupDetailService, never()).findPage(11L, null, null, null, 1, 20, 7L);
    }

    @Test
    void ordinaryUserCannotAccessPageEndpoint() {
        authenticatedUser(3L, "user");

        Response<?> response = controller.getSignupDetailPage(
                "Bearer token", 11L, null, null, null, 1, 20);

        assertEquals(403, response.getCode());
        verify(eventService, never()).findById(11L);
    }

    @Test
    void rejectsInvalidGenderAndOversizedPageBeforeQueryingEvent() {
        authenticatedUser(1L, "admin");

        Response<?> genderResponse = controller.getSignupDetailPage(
                "Bearer token", 11L, null, null, "未知", 1, 20);
        Response<?> sizeResponse = controller.getSignupDetailPage(
                "Bearer token", 11L, null, null, null, 1, 101);

        assertEquals(400, genderResponse.getCode());
        assertEquals(400, sizeResponse.getCode());
        verify(eventService, never()).findById(11L);
    }

    @Test
    void creatorRetainsPageAndGroupedAccessWhenAnotherOrganizerIsAssigned() {
        authenticatedUser(7L, "organizer");
        when(eventService.findById(11L)).thenReturn(event(11L, 9L, 7L));
        SignupDetailPageResult page = new SignupDetailPageResult();
        when(signupDetailService.findPage(11L, null, null, null, 1, 20, 7L)).thenReturn(page);
        when(signupDetailService.findGroupedList(11L, null, null, null, 1, 5, true, 7L)).thenReturn(page);
        assertSame(page, controller.getSignupDetailPage("Bearer token", 11L, null, null, null, 1, 20).getData());
        assertSame(page, controller.getSignupDetailGroupedList("Bearer token", 11L, null, null, null, 1, 5, true).getData());
    }

    private User authenticatedUser(Long id, String role) {
        User user = new User();
        user.setId(id);
        user.setUsername("tester");
        user.setRole(role);
        user.setEnabled(1);
        when(authUserResolver.resolve("Bearer token")).thenReturn(user);
        return user;
    }

    private Event event(Long id, Long organizerId, Long creatorId) {
        Event event = new Event();
        event.setId(id);
        event.setOrganizerId(organizerId);
        event.setCreatorId(creatorId);
        return event;
    }
}
