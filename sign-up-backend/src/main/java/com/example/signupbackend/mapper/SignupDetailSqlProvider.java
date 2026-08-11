package com.example.signupbackend.mapper;

import java.util.Map;
import java.util.List;
import java.util.stream.Collectors;

public class SignupDetailSqlProvider {
    private static final String BASE_FROM = " FROM signup_detail sd "
            + "INNER JOIN signup s ON s.id = sd.signup_id "
            + "INNER JOIN event e ON e.id = s.event_id "
            + "INNER JOIN unit u ON u.id = s.unit_id "
            + "LEFT JOIN athlete a ON a.id = sd.athlete_id "
            + "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id "
            + "INNER JOIN contest_group cg ON cg.id = sd.contest_group_id "
            + "INNER JOIN contest c ON c.id = cg.contest_id ";

    private static final String PAGE_COLUMNS = "SELECT sd.id, sd.signup_id, s.event_id, e.name AS event_name, "
            + "s.unit_id, u.name AS unit_name, sd.athlete_id, a.name AS athlete_name, "
            + "a.gender AS athlete_gender, a.photo_url, sd.participant_id, "
            + "COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type, "
            + "COALESCE(sp.delegation_no, 1) AS delegation_no, "
            + "EXISTS(SELECT 1 FROM event_delegation_rule edr WHERE edr.event_id = s.event_id) AS delegation_enabled, "
            + "sp.name AS participant_name, sp.participant_number, cg.id AS contest_group_id, "
            + "cg.name AS contest_group_name, cg.name AS level_name, c.id AS contest_id, "
            + "c.name AS match_type_name, sd.item, cg.male_items, cg.female_items, "
            + "s.status, sp.participant_number AS athlete_number, sd.created_at, sd.updated_at";

    private static final String GROUPED_ORDER = " ORDER BY c.project_code IS NULL, c.project_code, c.name, cg.name, "
            + "COALESCE(NULLIF(sd.item, ''), cg.name), u.name, COALESCE(sp.delegation_no, 1), "
            + "sp.participant_number, sd.id";

    public String selectPage(Map<String, Object> params) {
        return PAGE_COLUMNS + BASE_FROM + filters(params)
                + GROUPED_ORDER + " "
                + "LIMIT #{size} OFFSET #{offset}";
    }

    public String selectGroupedList(Map<String, Object> params) {
        return PAGE_COLUMNS + BASE_FROM + filters(params) + contestPageFilter(params) + GROUPED_ORDER;
    }

    public String selectGroupedContestIds(Map<String, Object> params) {
        return "SELECT c.id" + BASE_FROM + filters(params)
                + " GROUP BY c.id, c.project_code, c.name"
                + " ORDER BY c.project_code IS NULL, c.project_code, c.name"
                + " LIMIT #{size} OFFSET #{offset}";
    }

    public String countGroupedContests(Map<String, Object> params) {
        return "SELECT COUNT(DISTINCT c.id)" + BASE_FROM + filters(params);
    }

    public String countPage(Map<String, Object> params) {
        return "SELECT COUNT(*)" + BASE_FROM + filters(params);
    }

    public String selectStats(Map<String, Object> params) {
        return "SELECT COUNT(DISTINCT s.unit_id) AS unit_count, "
                + "COALESCE(SUM(CASE WHEN COALESCE(sd.signup_type, sp.participant_type, 'individual') = 'individual' THEN 1 ELSE 0 END), 0) AS individual_count, "
                + "COALESCE(SUM(CASE WHEN COALESCE(sd.signup_type, sp.participant_type, 'individual') IN ('team', 'mixed') THEN 1 ELSE 0 END), 0) AS team_mixed_count"
                + BASE_FROM + filters(params);
    }

    public String countDistinctAthletes(Map<String, Object> params) {
        String directAthletes = "SELECT sd.athlete_id AS athlete_id" + BASE_FROM + filters(params)
                + " AND sd.athlete_id IS NOT NULL";
        String memberAthletes = "SELECT spm.athlete_id AS athlete_id" + BASE_FROM
                + "INNER JOIN signup_participant_member spm ON spm.participant_id = sd.participant_id "
                + filters(params);
        return "SELECT COUNT(DISTINCT filtered_athletes.athlete_id) FROM ("
                + directAthletes + " UNION ALL " + memberAthletes + ") filtered_athletes";
    }

    private String filters(Map<String, Object> params) {
        StringBuilder sql = new StringBuilder(" WHERE s.status = 'approved' AND s.event_id = #{eventId}");
        if (hasText(params.get("unitName"))) {
            sql.append(" AND u.name LIKE CONCAT('%', #{unitName}, '%')");
        }
        if (params.get("contestId") != null) {
            sql.append(" AND c.id = #{contestId}");
        }
        if (hasText(params.get("gender"))) {
            sql.append(" AND a.gender = #{gender}");
        }
        if (params.get("organizerId") != null) {
            sql.append(" AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))");
        }
        return sql.toString();
    }

    private String contestPageFilter(Map<String, Object> params) {
        Object value = params.get("contestIds");
        if (!(value instanceof List<?> ids) || ids.isEmpty()) {
            return " AND 1 = 0";
        }
        String joinedIds = ids.stream()
                .filter(Number.class::isInstance)
                .map(Number.class::cast)
                .map(number -> Long.toString(number.longValue()))
                .collect(Collectors.joining(","));
        return joinedIds.isEmpty() ? " AND 1 = 0" : " AND c.id IN (" + joinedIds + ")";
    }

    private boolean hasText(Object value) {
        return value instanceof String text && !text.isBlank();
    }
}
