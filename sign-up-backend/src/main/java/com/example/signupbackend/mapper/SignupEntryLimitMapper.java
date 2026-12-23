package com.example.signupbackend.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SignupEntryLimitMapper {
    record Violation(String groupName, String itemName, String gender, Integer maximum) {
    }

    String PROJECT_ENTRIES = """
            FROM signup s
            JOIN signup_detail sd ON sd.signup_id = s.id
            JOIN contest_group cg ON cg.id = sd.contest_group_id
            JOIN contest c ON c.id = cg.contest_id AND c.event_id = s.event_id
            """;
    String EFFECTIVE = """
            WHERE s.event_id = #{eventId} AND (#{unitId} IS NULL OR s.unit_id = #{unitId})
              AND s.status IN ('pending', 'approved')
            """;

    @Select("""
            SELECT c.name AS group_name, NULL AS item_name, NULL AS gender, c.max_athletes_per_unit AS maximum
            """ + PROJECT_ENTRIES + """
            LEFT JOIN signup_participant_member m ON m.participant_id = sd.participant_id AND sd.athlete_id IS NULL
            """ + EFFECTIVE + """
              AND c.max_athletes_per_unit IS NOT NULL
            GROUP BY c.id, c.name, c.max_athletes_per_unit, s.unit_id
            HAVING COUNT(DISTINCT COALESCE(sd.athlete_id, m.athlete_id)) > c.max_athletes_per_unit
            LIMIT 1
            """)
    Violation findProjectViolation(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    // Each effective entry belongs to a participant (old individual rows default to delegation 1).
    // Count members, not combinations or the number of actions selected.
    @Select("""
            SELECT c.name AS group_name, NULL AS item_name, NULL AS gender, c.max_athletes_per_delegation AS maximum
            """ + PROJECT_ENTRIES + """
            LEFT JOIN signup_participant p ON p.id = sd.participant_id
            LEFT JOIN signup_participant_member m ON m.participant_id = p.id AND sd.athlete_id IS NULL
            """ + EFFECTIVE + """
              AND c.max_athletes_per_delegation IS NOT NULL
            GROUP BY c.id, c.name, c.max_athletes_per_delegation, s.unit_id, COALESCE(p.delegation_no, 1)
            HAVING COUNT(DISTINCT COALESCE(sd.athlete_id, m.athlete_id)) > c.max_athletes_per_delegation
            LIMIT 1
            """)
    Violation findDelegationViolation(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Select("""
            SELECT GROUP_CONCAT(DISTINCT c.name ORDER BY c.name SEPARATOR '、')
            """ + PROJECT_ENTRIES + """
            LEFT JOIN signup_participant_member m ON m.participant_id = sd.participant_id AND sd.athlete_id IS NULL
            """ + EFFECTIVE + """
              AND c.exclusive_group IS NOT NULL AND COALESCE(sd.athlete_id, m.athlete_id) IS NOT NULL
            GROUP BY s.unit_id, CAST(c.exclusive_group AS BINARY), COALESCE(sd.athlete_id, m.athlete_id)
            HAVING COUNT(DISTINCT c.id) > 1
            LIMIT 1
            """)
    String findExclusiveViolation(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Select("SELECT c.name " + PROJECT_ENTRIES + """
            LEFT JOIN signup_participant p ON p.id = sd.participant_id
            LEFT JOIN signup_participant_member member_entry ON c.deduplicate_by_member = 1
                AND sd.athlete_id IS NULL AND member_entry.participant_id = p.id
            """ + EFFECTIVE + """
              AND (sd.athlete_id IS NOT NULL OR p.roster_hash IS NOT NULL OR member_entry.athlete_id IS NOT NULL)
            GROUP BY c.id, c.name, s.unit_id, sd.signup_type, sd.athlete_id,
                     member_entry.athlete_id,
                     CASE WHEN sd.athlete_id IS NULL AND member_entry.athlete_id IS NULL THEN p.roster_hash END,
                     CASE WHEN c.allow_multiple_items THEN CAST(TRIM(sd.item) AS BINARY) END
            HAVING COUNT(*) > 1 LIMIT 1
            """)
    String findDuplicateProject(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    String INDIVIDUAL_USAGE = """
            FROM signup s
            JOIN signup_detail sd ON sd.signup_id = s.id AND sd.signup_type = 'individual'
            JOIN athlete a ON a.id = sd.athlete_id
            JOIN contest_group cg ON cg.id = sd.contest_group_id AND cg.event_id = s.event_id
            JOIN contest_group_item cgi ON cgi.contest_group_id = cg.id
                AND cgi.signup_type = 'individual' AND cgi.max_athletes_per_unit IS NOT NULL
                AND CAST(cgi.item_name AS BINARY) = CAST(TRIM(sd.item) AS BINARY)
                AND (cgi.gender_scope = 'all'
                    OR (cgi.gender_scope = 'male' AND a.gender = '男')
                    OR (cgi.gender_scope = 'female' AND a.gender = '女'))
            WHERE s.event_id = #{eventId} AND s.unit_id = #{unitId}
                AND s.status IN ('pending', 'approved')
            """;

    String TEAM_USAGE = """
            WITH teams AS (
                SELECT cg.id AS group_id, cg.name AS group_name, sd.participant_id,
                       CASE
                           WHEN MIN(a.gender) = '男' AND MAX(a.gender) = '男'
                               AND COUNT(a.gender) = COUNT(*) THEN '男子'
                           WHEN MIN(a.gender) = '女' AND MAX(a.gender) = '女'
                               AND COUNT(a.gender) = COUNT(*) THEN '女子'
                       END AS gender,
                       cg.max_male_teams_per_unit, cg.max_female_teams_per_unit
                FROM signup s
                JOIN signup_detail sd ON sd.signup_id = s.id AND sd.signup_type = 'team'
                JOIN contest_group cg ON cg.id = sd.contest_group_id AND cg.event_id = s.event_id
                JOIN signup_participant_member spm ON spm.participant_id = sd.participant_id
                JOIN athlete a ON a.id = spm.athlete_id
                WHERE s.event_id = #{eventId} AND s.unit_id = #{unitId}
                    AND s.status IN ('pending', 'approved')
                    AND (cg.max_male_teams_per_unit IS NOT NULL OR cg.max_female_teams_per_unit IS NOT NULL)
                GROUP BY cg.id, cg.name, sd.participant_id,
                         cg.max_male_teams_per_unit, cg.max_female_teams_per_unit
            )
            """;

    @Select("""
            SELECT cg.name AS group_name, cgi.item_name,
                   CASE cgi.gender_scope WHEN 'male' THEN '男子' WHEN 'female' THEN '女子' ELSE '' END AS gender,
                   cgi.max_athletes_per_unit AS maximum
            """ + INDIVIDUAL_USAGE + """
            GROUP BY cgi.id, cg.name, cgi.item_name, cgi.gender_scope, cgi.max_athletes_per_unit
            HAVING COUNT(DISTINCT sd.athlete_id) > cgi.max_athletes_per_unit
            ORDER BY cgi.id
            LIMIT 1
            """)
    Violation findIndividualViolation(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Select("SELECT COUNT(DISTINCT sd.athlete_id) " + INDIVIDUAL_USAGE + " AND cgi.id = #{itemId}")
    int countIndividualUsed(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                            @Param("itemId") Long itemId);

    @Select(TEAM_USAGE + """
            SELECT group_name, NULL AS item_name, gender,
                   CASE gender WHEN '男子' THEN max_male_teams_per_unit
                               WHEN '女子' THEN max_female_teams_per_unit END AS maximum
            FROM teams
            WHERE gender IS NOT NULL
            GROUP BY group_id, group_name, gender, max_male_teams_per_unit, max_female_teams_per_unit
            HAVING COUNT(*) > maximum
            ORDER BY group_id, gender
            LIMIT 1
            """)
    Violation findTeamViolation(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Select(TEAM_USAGE + "SELECT COUNT(*) FROM teams WHERE group_id = #{groupId} AND gender = #{gender}")
    int countTeamUsed(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                      @Param("groupId") Long groupId, @Param("gender") String gender);
}
