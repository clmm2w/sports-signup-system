package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.DelegationAthleteCount;
import com.example.signupbackend.entity.DelegationAthleteAssignment;
import com.example.signupbackend.entity.EventDelegationRule;
import com.example.signupbackend.entity.EventEntryPolicy;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface EventDelegationRuleMapper {
    @Select("SELECT * FROM event_delegation_rule WHERE event_id = #{eventId} ORDER BY delegation_no")
    List<EventDelegationRule> findByEventId(Long eventId);

    @Insert("INSERT INTO event_delegation_rule " +
            "(event_id, delegation_no, max_athletes, created_at, updated_at) " +
            "VALUES (#{eventId}, #{delegationNo}, #{maxAthletes}, NOW(), NOW())")
    void insert(EventDelegationRule rule);

    @Delete("DELETE FROM event_delegation_rule WHERE event_id = #{eventId}")
    void deleteByEventId(Long eventId);

    @Select("""
            SELECT counted.signup_id, counted.delegation_no,
                   COUNT(DISTINCT counted.athlete_id) AS athlete_count
            FROM (
                SELECT s.id AS signup_id, COALESCE(sp.delegation_no, 1) AS delegation_no,
                       sd.athlete_id AS athlete_id
                FROM signup s
                INNER JOIN signup_detail sd ON sd.signup_id = s.id
                LEFT JOIN signup_participant sp ON sp.id = sd.participant_id
                WHERE s.event_id = #{eventId}
                  AND s.status IN ('pending', 'approved')
                  AND sd.athlete_id IS NOT NULL
                UNION ALL
                SELECT s.id AS signup_id, COALESCE(sp.delegation_no, 1) AS delegation_no,
                       spm.athlete_id AS athlete_id
                FROM signup s
                INNER JOIN signup_detail sd ON sd.signup_id = s.id
                INNER JOIN signup_participant sp ON sp.id = sd.participant_id
                INNER JOIN signup_participant_member spm ON spm.participant_id = sp.id
                WHERE s.event_id = #{eventId}
                  AND s.status IN ('pending', 'approved')
            ) counted
            GROUP BY counted.signup_id, counted.delegation_no
            ORDER BY counted.signup_id, counted.delegation_no
            """)
    List<DelegationAthleteCount> findEffectiveAthleteCounts(Long eventId);

    @Select("""
            SELECT DISTINCT s.id AS signup_id, spm.athlete_id,
                   COALESCE(sp.delegation_no, 1) AS delegation_no
            FROM signup s
            INNER JOIN signup_detail sd ON sd.signup_id = s.id
            INNER JOIN signup_participant sp ON sp.id = sd.participant_id
            INNER JOIN signup_participant_member spm ON spm.participant_id = sp.id
            WHERE s.event_id = #{eventId}
              AND s.status IN ('pending', 'approved')
            ORDER BY s.id, spm.athlete_id, delegation_no
            """)
    List<DelegationAthleteAssignment> findEffectiveAthleteAssignments(Long eventId);

    @Update("""
            UPDATE event SET max_athletes_per_unit = #{policy.maxAthletesPerUnit},
                max_delegations = #{policy.maxDelegations}, require_previous_full = #{policy.requirePreviousFull}
            WHERE id = #{eventId}
            """)
    void savePolicy(@Param("eventId") Long eventId, @Param("policy") EventEntryPolicy policy);
}
