package com.example.signupbackend.mapper;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignupDetailSqlProviderTest {
    private final SignupDetailSqlProvider provider = new SignupDetailSqlProvider();

    @Test
    void selectPageIncludesApprovedEventFiltersOrganizerScopeAndStablePaging() {
        Map<String, Object> params = new HashMap<>();
        params.put("eventId", 11L);
        params.put("unitName", "长青");
        params.put("contestId", 3L);
        params.put("gender", "女");
        params.put("organizerId", 7L);

        String sql = provider.selectPage(params);

        assertTrue(sql.contains("s.status = 'approved'"));
        assertTrue(sql.contains("s.event_id = #{eventId}"));
        assertTrue(sql.contains("u.name LIKE"));
        assertTrue(sql.contains("c.id = #{contestId}"));
        assertTrue(sql.contains("a.gender = #{gender}"));
        assertTrue(sql.contains("e.organizer_id = #{organizerId} OR e.creator_id = #{organizerId}"));
        assertFalse(sql.contains("e.organizer_id IS NULL"));
        assertTrue(sql.contains("ORDER BY c.project_code IS NULL, c.project_code, c.name, cg.name"));
        assertTrue(sql.contains("COALESCE(NULLIF(sd.item, ''), cg.name), u.name, COALESCE(sp.delegation_no, 1), sp.participant_number, sd.id"));
        assertTrue(sql.contains("COALESCE(sp.delegation_no, 1) AS delegation_no"));
        assertTrue(sql.contains("LIMIT #{size} OFFSET #{offset}"));
    }

    @Test
    void adminQueryOmitsOptionalFiltersAndAthleteStatsIncludeParticipantMembers() {
        Map<String, Object> params = new HashMap<>();
        params.put("eventId", 11L);

        String pageSql = provider.selectPage(params);
        String athleteSql = provider.countDistinctAthletes(params);

        assertFalse(pageSql.contains("u.name LIKE"));
        assertFalse(pageSql.contains("organizer_id = #{organizerId}"));
        assertTrue(athleteSql.contains("signup_participant_member"));
        assertTrue(athleteSql.contains("COUNT(DISTINCT filtered_athletes.athlete_id)"));
    }

    @Test
    void groupedListKeepsHierarchyOrderAndLimitsOnlyTheProjectIdQuery() {
        Map<String, Object> params = new HashMap<>();
        params.put("eventId", 11L);
        params.put("contestIds", List.of(3L, 4L));

        String sql = provider.selectGroupedList(params);
        String projectPageSql = provider.selectGroupedContestIds(params);

        assertTrue(sql.contains("c.id IN (3,4)"));
        assertTrue(sql.contains("ORDER BY c.project_code IS NULL, c.project_code, c.name, cg.name"));
        assertFalse(sql.contains("LIMIT #{size}"));
        assertFalse(sql.contains("OFFSET #{offset}"));
        assertTrue(projectPageSql.contains("GROUP BY c.id, c.project_code, c.name"));
        assertTrue(projectPageSql.contains("LIMIT #{size} OFFSET #{offset}"));
    }
}
