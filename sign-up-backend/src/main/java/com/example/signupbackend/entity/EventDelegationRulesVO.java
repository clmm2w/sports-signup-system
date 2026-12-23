package com.example.signupbackend.entity;

import lombok.Data;

import java.util.List;

@Data
public class EventDelegationRulesVO {
    private boolean enabled;
    private String fallbackPolicy = "inherit_last";
    private List<EventDelegationRule> rules;
    private EventEntryPolicy policy;
}
