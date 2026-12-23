package com.example.signupbackend.entity;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
public class BadgeExportSnapshot {
    private Event event;
    private List<BadgePerson> people;
    private Map<String, BadgeTemplateRef> templates;
    private Map<Long, Long> signupRevisions = Map.of();
    private Long eventStaffRoleId;
    private String eventStaffRosterHash;
    private String exportRoleLabel;
    private String contentHash;

    public BadgeExportSnapshot(Event event, List<BadgePerson> people, String contentHash) {
        this(event, people, Map.of(), contentHash);
    }

    public BadgeExportSnapshot(Event event,
                               List<BadgePerson> people,
                               Map<String, BadgeTemplateRef> templates,
                               String contentHash) {
        this.event = event;
        this.people = people;
        this.templates = templates;
        this.contentHash = contentHash;
    }
}
