package com.example.signupbackend.service;

import com.example.signupbackend.entity.DelegationAthleteCount;
import com.example.signupbackend.entity.DelegationAthleteAssignment;
import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.EventDelegationRule;
import com.example.signupbackend.mapper.EventDelegationRuleMapper;
import com.example.signupbackend.mapper.EventMapper;
import com.example.signupbackend.service.impl.EventDelegationRuleServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventDelegationRuleServiceImplTest {
    private EventDelegationRuleMapper ruleMapper;
    private EventMapper eventMapper;
    private EventDelegationRuleServiceImpl service;

    @BeforeEach
    void setUp() {
        ruleMapper = mock(EventDelegationRuleMapper.class);
        eventMapper = mock(EventMapper.class);
        service = new EventDelegationRuleServiceImpl(ruleMapper, eventMapper);
    }

    @Test
    void legacyEventOnlyAllowsImplicitUnlimitedFirstDelegation() {
        assertTrue(service.isDelegationAllowed(List.of(), 1));
        assertFalse(service.isDelegationAllowed(List.of(), 2));
        assertNull(service.resolveMaxAthletes(List.of(), 1));
        assertThrows(IllegalArgumentException.class, () -> service.resolveMaxAthletes(List.of(), 2));
    }

    @Test
    void laterDelegationsInheritLastConfiguredLimit() {
        EventDelegationRule first = rule(1, 8);
        EventDelegationRule second = rule(2, null);

        assertEquals(8, service.resolveMaxAthletes(List.of(first, second), 1));
        assertNull(service.resolveMaxAthletes(List.of(first, second), 2));
        assertNull(service.resolveMaxAthletes(List.of(first, second), 6));
    }

    @Test
    void rejectsNonContinuousRuleConfigurationBeforeWriting() {
        Event event = new Event();
        event.setId(11L);
        when(eventMapper.findByIdForUpdate(11L)).thenReturn(event);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.replaceRules(11L, List.of(rule(1, 8), rule(3, 8))));

        assertTrue(error.getMessage().contains("连续"));
        verify(ruleMapper, never()).deleteByEventId(11L);
    }

    @Test
    void blocksLimitReductionThatWouldInvalidatePendingSignup() {
        Event event = new Event();
        event.setId(11L);
        when(eventMapper.findByIdForUpdate(11L)).thenReturn(event);

        DelegationAthleteCount count = new DelegationAthleteCount();
        count.setSignupId(21L);
        count.setDelegationNo(1);
        count.setAthleteCount(9);
        when(ruleMapper.findEffectiveAthleteCounts(11L)).thenReturn(List.of(count));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.replaceRules(11L, List.of(rule(1, 8))));

        assertTrue(error.getMessage().contains("不能将上限调整为8人"));
        verify(ruleMapper, never()).deleteByEventId(11L);
    }

    @Test
    void rejectsAnAthleteAssignedToTwoDelegationsInOneSignup() {
        when(ruleMapper.findByEventId(11L)).thenReturn(List.of(rule(1, 8)));
        when(ruleMapper.findEffectiveAthleteAssignments(11L)).thenReturn(List.of(
                assignment(21L, 31L, 1),
                assignment(21L, 31L, 2)
        ));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.validateEffectiveSignups(11L));

        assertTrue(error.getMessage().contains("多个队伍"));
    }

    private EventDelegationRule rule(int delegationNo, Integer maxAthletes) {
        EventDelegationRule rule = new EventDelegationRule();
        rule.setDelegationNo(delegationNo);
        rule.setMaxAthletes(maxAthletes);
        return rule;
    }

    private DelegationAthleteAssignment assignment(long signupId, long athleteId, int delegationNo) {
        DelegationAthleteAssignment assignment = new DelegationAthleteAssignment();
        assignment.setSignupId(signupId);
        assignment.setAthleteId(athleteId);
        assignment.setDelegationNo(delegationNo);
        return assignment;
    }
}
