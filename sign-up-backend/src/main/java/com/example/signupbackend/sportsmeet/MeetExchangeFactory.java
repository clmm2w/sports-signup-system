package com.example.signupbackend.sportsmeet;

import org.boyue.exchange.MeetExchange;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Builds the same versioned payload for file export and future server-to-server exchange. */
final class MeetExchangeFactory {
    private MeetExchangeFactory() {}

    static MeetExchange fromApprovedView(MeetService.View view) {
        var roster = view.roster();
        roster.validate();
        Map<Long, String> names = new HashMap<>();
        view.units().forEach(unit -> names.put(unit.getId(), unit.getName()));
        Set<String> active = roster.activeStudents();
        Map<Long, Integer> unitOrder = new HashMap<>();
        for (int i = 0; i < roster.unitIds().size(); i++) unitOrder.put(roster.unitIds().get(i), i);
        return new MeetExchange(view.sourceId(), view.revision(), view.event().getName(),
                OffsetDateTime.now(MeetService.ZONE).toString(),
                roster.projects().stream().map(p -> new MeetExchange.Project(p.id(), p.code(), p.name(), p.gender(), p.kind(), "UNIVERSITY")).toList(),
                roster.students().stream().filter(s -> active.contains(s.id()))
                        .sorted(Comparator.comparingInt((MeetRoster.Student s) -> unitOrder.get(s.unitId())).thenComparing(MeetRoster.Student::studentNo))
                        .map(s -> new MeetExchange.Student(s.id(), s.name(), s.gender(), s.studentNo(), s.unitId().toString(), names.get(s.unitId()))).toList(),
                roster.entries().stream().map(e -> new MeetExchange.Entry(e.studentId(), e.projectId())).toList(),
                roster.relays().stream().sorted(Comparator.comparingInt(t -> unitOrder.get(t.unitId())))
                        .map(t -> new MeetExchange.Relay(t.id(), t.unitId().toString(), t.projectId(), t.members())).toList());
    }
}
