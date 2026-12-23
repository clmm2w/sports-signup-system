package com.example.signupbackend.entity;

import java.util.List;

/** Fields that the mini program can display to an authorized unit administrator. */
public record MiniappAiRoster(String status, int count, List<Entry> entries, boolean truncated) {
    public record Entry(String name, List<String> projects) {
    }
}
