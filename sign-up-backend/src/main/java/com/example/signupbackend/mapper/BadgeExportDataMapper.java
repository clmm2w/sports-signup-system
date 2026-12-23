package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.BadgeAthleteRow;
import com.example.signupbackend.entity.BadgeCoachRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface BadgeExportDataMapper {
    @Select("<script>" +
            "SELECT badge_rows.* FROM (" +
            " SELECT s.id AS signup_id, s.unit_id, u.name AS unit_name, a.id AS person_id," +
            " a.name, a.photo_url, sd.item, cg.name AS group_name," +
            " a.gender AS group_gender, sd.signup_type, c.name AS contest_name, c.project_code," +
            " COALESCE(sp.delegation_no, 1) AS delegation_no," +
            " EXISTS(SELECT 1 FROM event_delegation_rule edr WHERE edr.event_id = s.event_id) AS delegation_enabled" +
            " FROM signup s" +
            " INNER JOIN unit u ON u.id = s.unit_id" +
            " INNER JOIN signup_detail sd ON sd.signup_id = s.id" +
            " INNER JOIN athlete a ON a.id = sd.athlete_id" +
            " LEFT JOIN signup_participant sp ON sp.id = sd.participant_id" +
            " LEFT JOIN contest_group cg ON cg.id = sd.contest_group_id" +
            " LEFT JOIN contest c ON c.id = cg.contest_id" +
            " WHERE s.event_id = #{eventId} AND s.status = 'approved'" +
            " AND (a.status IS NULL OR a.status = 'active')" +
            " <if test='unitId != null'> AND s.unit_id = #{unitId}</if>" +
            " <if test='signupIds != null and signupIds.size() > 0'> AND s.id IN" +
            " <foreach collection='signupIds' item='signupId' open='(' separator=',' close=')'>#{signupId}</foreach></if>" +
            " UNION ALL" +
            " SELECT s.id AS signup_id, s.unit_id, u.name AS unit_name, a.id AS person_id," +
            " a.name, a.photo_url, sd.item, cg.name AS group_name," +
            " CASE WHEN sd.signup_type = 'team' AND EXISTS (" +
            "   SELECT 1 FROM signup_participant_member teammate" +
            "   JOIN athlete teammate_athlete ON teammate_athlete.id = teammate.athlete_id" +
            "   WHERE teammate.participant_id = sp.id AND teammate_athlete.gender != a.gender" +
            " ) THEN '混合' ELSE a.gender END AS group_gender," +
            " sd.signup_type, c.name AS contest_name, c.project_code," +
            " COALESCE(sp.delegation_no, 1) AS delegation_no," +
            " EXISTS(SELECT 1 FROM event_delegation_rule edr WHERE edr.event_id = s.event_id) AS delegation_enabled" +
            " FROM signup s" +
            " INNER JOIN unit u ON u.id = s.unit_id" +
            " INNER JOIN signup_detail sd ON sd.signup_id = s.id" +
            " INNER JOIN signup_participant sp ON sp.id = sd.participant_id" +
            " INNER JOIN signup_participant_member spm ON spm.participant_id = sd.participant_id" +
            " INNER JOIN athlete a ON a.id = spm.athlete_id" +
            " LEFT JOIN contest_group cg ON cg.id = sd.contest_group_id" +
            " LEFT JOIN contest c ON c.id = cg.contest_id" +
            " WHERE s.event_id = #{eventId} AND s.status = 'approved' AND sd.athlete_id IS NULL" +
            " AND (a.status IS NULL OR a.status = 'active')" +
            " <if test='unitId != null'> AND s.unit_id = #{unitId}</if>" +
            " <if test='signupIds != null and signupIds.size() > 0'> AND s.id IN" +
            " <foreach collection='signupIds' item='signupId' open='(' separator=',' close=')'>#{signupId}</foreach></if>" +
            ") badge_rows ORDER BY badge_rows.unit_name, badge_rows.name, badge_rows.person_id, badge_rows.signup_id" +
            "</script>")
    List<BadgeAthleteRow> findAthletes(@Param("eventId") Long eventId,
                                       @Param("unitId") Long unitId,
                                       @Param("signupIds") List<Long> signupIds);

    @Select("<script>" +
            "SELECT s.id AS signup_id, s.unit_id, u.name AS unit_name, c.id AS person_id," +
            " c.name, c.photo_url, c.role AS coach_role" +
            " FROM signup s" +
            " INNER JOIN unit u ON u.id = s.unit_id" +
            " INNER JOIN signup_coach sc ON sc.signup_id = s.id" +
            " INNER JOIN coach c ON c.id = sc.coach_id" +
            " WHERE s.event_id = #{eventId} AND s.status = 'approved'" +
            " <if test='unitId != null'> AND s.unit_id = #{unitId}</if>" +
            " <if test='signupIds != null and signupIds.size() > 0'> AND s.id IN" +
            " <foreach collection='signupIds' item='signupId' open='(' separator=',' close=')'>#{signupId}</foreach></if>" +
            " ORDER BY u.name, c.name, c.id, s.id" +
            "</script>")
    List<BadgeCoachRow> findCoaches(@Param("eventId") Long eventId,
                                    @Param("unitId") Long unitId,
                                    @Param("signupIds") List<Long> signupIds);
}
