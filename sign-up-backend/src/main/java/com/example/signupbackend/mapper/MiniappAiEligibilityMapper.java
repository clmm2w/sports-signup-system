package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.Athlete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** Narrow reads for local eligibility checks. Direct document identifiers stay inside the server. */
@Mapper
public interface MiniappAiEligibilityMapper {
    String ATHLETE_COLUMNS = "a.id, a.unit_id, a.name, a.birthdate, a.gender, a.id_card, a.status";
    String TYPE = "CASE WHEN sd.signup_type IN ('team', 'mixed') THEN sd.signup_type ELSE 'individual' END";
    String EFFECTIVE_DETAILS = """
            FROM signup s
            JOIN signup_detail sd ON sd.signup_id = s.id
            JOIN contest_group cg ON cg.id = sd.contest_group_id AND cg.event_id = s.event_id
            JOIN contest c ON c.id = cg.contest_id AND c.event_id = s.event_id
            """;
    String EFFECTIVE_SCOPE = """
            WHERE s.event_id = #{eventId} AND s.unit_id = #{unitId} AND s.status IN ('pending', 'approved')
            """;
    String ATHLETE_IDS = "<foreach collection='athleteIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>";

    @Select("<script>SELECT " + ATHLETE_COLUMNS + """
             FROM athlete a
            WHERE a.unit_id = #{unitId} AND a.status = 'active'
            <if test='athleteId != null'>AND a.id = #{athleteId}</if>
            <if test='name != null'>AND CAST(a.name AS BINARY) = CAST(#{name} AS BINARY)</if>
            ORDER BY a.id
            LIMIT 2</script>
            """)
    List<Athlete> findUnitAthletes(@Param("unitId") Long unitId, @Param("athleteId") Long athleteId,
                                   @Param("name") String name);

    @Select("<script>SELECT DISTINCT " + ATHLETE_COLUMNS + """
             FROM user_unit_binding b
            JOIN athlete a ON a.id = b.athlete_id AND a.unit_id = b.unit_id AND a.status = 'active'
            JOIN user u ON u.id = b.user_id AND u.enabled = 1 AND u.role = 'user' AND u.user_type = 'athlete'
                AND NULLIF(TRIM(u.id_card), '') IS NOT NULL
                AND CAST(TRIM(a.id_card) AS BINARY) = CAST(TRIM(u.id_card) AS BINARY)
            WHERE b.user_id = #{userId} AND b.status = 'active'
            <if test='unitId != null'>AND b.unit_id = #{unitId}</if>
            ORDER BY a.id
            LIMIT 2</script>
            """)
    List<Athlete> findOwnBoundAthletes(@Param("userId") Long userId, @Param("unitId") Long unitId);

    @Select("<script>SELECT DISTINCT a.id AS athlete_id, c.name AS project_name, cg.name AS group_name, "
            + "sd.item AS item_name, " + TYPE + " AS signup_type, s.status " + EFFECTIVE_DETAILS
            + "JOIN athlete a ON a.unit_id = s.unit_id AND a.id IN " + ATHLETE_IDS + EFFECTIVE_SCOPE
            + "AND ((" + TYPE + " = 'individual' AND sd.athlete_id = a.id) OR ((" + TYPE
            + " != 'individual' OR sd.athlete_id IS NULL) AND EXISTS (SELECT 1 FROM signup_participant_member sm "
            + "WHERE sm.participant_id = sd.participant_id AND sm.athlete_id = a.id))) "
            + "ORDER BY athlete_id, project_name, group_name, item_name, signup_type, status LIMIT 101</script>")
    List<PersonEntry> findEffectiveEntries(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                                            @Param("athleteIds") List<Long> athleteIds);

    @Select("<script>SELECT EXISTS (SELECT 1 " + EFFECTIVE_DETAILS + EFFECTIVE_SCOPE
            + "AND (c.allow_multiple_items = 0 OR CAST(TRIM(sd.item) AS BINARY) = CAST(#{itemName} AS BINARY)) "
            + "AND c.id = #{projectId} AND " + TYPE + " = #{signupType} AND ("
            + "(#{signupType} = 'individual' AND sd.athlete_id IN " + ATHLETE_IDS + ") OR "
            + "(c.deduplicate_by_member = 1 AND sd.athlete_id IS NULL AND EXISTS ("
            + "SELECT 1 FROM signup_participant_member sm WHERE sm.participant_id = sd.participant_id "
            + "AND sm.athlete_id IN " + ATHLETE_IDS + ")) OR "
            + "((#{signupType} != 'individual' OR sd.athlete_id IS NULL) AND "
            + "(SELECT COUNT(DISTINCT sm.athlete_id) FROM signup_participant_member sm "
            + "WHERE sm.participant_id = sd.participant_id) = #{size} AND "
            + "(SELECT COUNT(DISTINCT sm.athlete_id) FROM signup_participant_member sm "
            + "WHERE sm.participant_id = sd.participant_id AND sm.athlete_id IN " + ATHLETE_IDS + ") = #{size})))</script>")
    boolean alreadyRegistered(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                              @Param("projectId") Long projectId, @Param("signupType") String signupType,
                              @Param("athleteIds") List<Long> athleteIds, @Param("size") int size,
                              @Param("itemName") String itemName);

    @Select("SELECT DISTINCT COALESCE(sd.athlete_id, m.athlete_id) " + EFFECTIVE_DETAILS
            + " LEFT JOIN signup_participant_member m ON m.participant_id = sd.participant_id AND sd.athlete_id IS NULL "
            + EFFECTIVE_SCOPE + " AND c.id = #{projectId} AND COALESCE(sd.athlete_id, m.athlete_id) IS NOT NULL")
    List<Long> projectAthleteIds(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                                 @Param("projectId") Long projectId);

    @Select("SELECT DISTINCT COALESCE(sd.athlete_id, m.athlete_id) " + EFFECTIVE_DETAILS
            + " LEFT JOIN signup_participant sp ON sp.id = sd.participant_id "
            + " LEFT JOIN signup_participant_member m ON m.participant_id = sp.id AND sd.athlete_id IS NULL "
            + EFFECTIVE_SCOPE + " AND c.id = #{projectId} AND COALESCE(sp.delegation_no, 1) = #{delegationNo} "
            + "AND COALESCE(sd.athlete_id, m.athlete_id) IS NOT NULL")
    List<Long> delegationProjectAthleteIds(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                                           @Param("projectId") Long projectId, @Param("delegationNo") int delegationNo);

    @Select("<script>SELECT EXISTS (SELECT 1 " + EFFECTIVE_DETAILS
            + " LEFT JOIN signup_participant_member m ON m.participant_id = sd.participant_id AND sd.athlete_id IS NULL "
            + EFFECTIVE_SCOPE + " AND c.id != #{projectId} AND CAST(c.exclusive_group AS BINARY) = CAST(#{exclusiveGroup} AS BINARY) "
            + "AND COALESCE(sd.athlete_id, m.athlete_id) IN " + ATHLETE_IDS + ")</script>")
    boolean hasExclusiveConflict(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                                 @Param("projectId") Long projectId, @Param("exclusiveGroup") String exclusiveGroup,
                                 @Param("athleteIds") List<Long> athleteIds);

    @Select("<script>SELECT active.delegation_no, COUNT(DISTINCT active.athlete_id) AS athlete_count, "
            + "COUNT(DISTINCT CASE WHEN active.athlete_id IN " + ATHLETE_IDS + " THEN active.athlete_id END) AS subject_count "
            + "FROM (SELECT COALESCE(sp.delegation_no, 1) AS delegation_no, sd.athlete_id "
            + "FROM signup s JOIN signup_detail sd ON sd.signup_id = s.id "
            + "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " + EFFECTIVE_SCOPE
            + "AND sd.athlete_id IS NOT NULL UNION ALL "
            + "SELECT COALESCE(sp.delegation_no, 1), sm.athlete_id "
            + "FROM signup s JOIN signup_detail sd ON sd.signup_id = s.id "
            + "JOIN signup_participant sp ON sp.id = sd.participant_id "
            + "JOIN signup_participant_member sm ON sm.participant_id = sp.id " + EFFECTIVE_SCOPE
            + ") active GROUP BY active.delegation_no ORDER BY active.delegation_no</script>")
    List<DelegationUsage> delegationUsage(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                                          @Param("athleteIds") List<Long> athleteIds);

    record PersonEntry(Long athleteId, String projectName, String groupName, String itemName,
                       String signupType, String status) {}

    record DelegationUsage(int delegationNo, int athleteCount, int subjectCount) {}
}
