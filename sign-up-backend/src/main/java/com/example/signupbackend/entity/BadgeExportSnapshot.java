package com.example.signupbackend.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BadgeExportSnapshot {
    private Event event;
    private List<BadgePerson> people;
    private String contentHash;
}
