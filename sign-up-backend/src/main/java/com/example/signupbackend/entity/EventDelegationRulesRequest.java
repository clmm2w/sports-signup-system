package com.example.signupbackend.entity;

import lombok.Data;

import java.util.List;

@Data
public class EventDelegationRulesRequest {
    private List<EventDelegationRule> rules;
    private EventEntryPolicy policy;
}
