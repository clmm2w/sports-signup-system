package com.example.signupbackend.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MiniappAiRosterMapper {
    String ATHLETE_ID = "CASE WHEN spm.id IS NULL THEN sd.athlete_id ELSE spm.athlete_id END";
    String SIGNUP_TYPE = "COALESCE(sd.signup_type, sp.participant_type, 'individual')";
    String FROM = """
            FROM signup_detail sd
            JOIN signup s ON s.id = sd.signup_id
            JOIN event e ON e.id = s.event_id AND e.audit_status = 'approved'
            LEFT JOIN signup_participant sp ON sp.id = sd.participant_id
                AND sp.event_id = s.event_id AND sp.unit_id = s.unit_id
            LEFT JOIN signup_participant_member spm ON spm.participant_id = sp.id
            LEFT JOIN contest_group cg ON cg.id = sd.contest_group_id AND cg.event_id = s.event_id
            LEFT JOIN contest c ON c.id = cg.contest_id AND c.event_id = s.event_id
            """;
    String FILTERS = """
            WHERE s.id = #{signupId} AND s.event_id = #{eventId} AND s.unit_id = #{unitId} AND s.status = #{status}
            """ + " AND " + ATHLETE_ID + " &gt; 0"
            + "<if test='signupType == \"individual\"'> AND " + SIGNUP_TYPE + " NOT IN ('team', 'mixed')</if>"
            + "<if test='signupType != null and signupType != \"individual\"'> AND " + SIGNUP_TYPE + " = #{signupType}</if>"
            + """
            <if test='!contestIds.isEmpty()'>
                AND c.id IN <foreach collection='contestIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </if>
            <if test='!groupIds.isEmpty()'>
                AND cg.id IN <foreach collection='groupIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </if>
            """;

    @Select("<script>SELECT COUNT(DISTINCT " + ATHLETE_ID + ") " + FROM + FILTERS + "</script>")
    int countAthletes(Scope scope);

    @Select("<script>SELECT " + ATHLETE_ID + " AS athlete_id, "
            + "CASE WHEN spm.id IS NULL AND a.id IS NULL THEN sp.name ELSE a.name END AS athlete_name, "
            + "c.name AS project_name " + FROM + " LEFT JOIN athlete a ON a.id = " + ATHLETE_ID
            + " " + FILTERS + " ORDER BY sd.id, spm.member_order, spm.id</script>")
    List<AthleteProject> findAthleteProjects(Scope scope);

    record Scope(Long eventId, Long signupId, Long unitId, String status, String signupType,
                 List<Long> contestIds, List<Long> groupIds) {}

    record AthleteProject(Long athleteId, String athleteName, String projectName) {}
}
