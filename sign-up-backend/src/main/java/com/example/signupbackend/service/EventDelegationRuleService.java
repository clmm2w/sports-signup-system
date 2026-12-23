package com.example.signupbackend.service;

import com.example.signupbackend.entity.EventEntryPolicy;
import com.example.signupbackend.entity.EventDelegationRule;
import com.example.signupbackend.entity.EventDelegationRulesVO;

import java.util.List;

public interface EventDelegationRuleService {
    EventDelegationRulesVO findByEventId(Long eventId);

    EventDelegationRulesVO replaceRules(Long eventId, List<EventDelegationRule> rules);

    void validateEffectiveSignups(Long eventId);

    boolean isDelegationAllowed(List<EventDelegationRule> rules, int delegationNo);

    Integer resolveMaxAthletes(List<EventDelegationRule> rules, int delegationNo);

    EventDelegationRulesVO replaceRules(Long eventId, List<EventDelegationRule> rules, EventEntryPolicy policy);
}
