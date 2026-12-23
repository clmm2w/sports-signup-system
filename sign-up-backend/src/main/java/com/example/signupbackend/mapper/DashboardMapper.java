package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.DashboardOverviewVO.Activity;
import com.example.signupbackend.entity.DashboardOverviewVO.EventCard;
import com.example.signupbackend.entity.DashboardOverviewVO.Stats;
import com.example.signupbackend.entity.DashboardOverviewVO.TrendPoint;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DashboardMapper {
    @Select("""
        SELECT
          (SELECT COUNT(*) FROM event) AS totalEvents,
          (SELECT COUNT(*) FROM user) AS totalUsers,
          (SELECT COUNT(*) FROM unit) AS totalUnits,
          ((SELECT COUNT(*) FROM signup) + (SELECT COUNT(*) FROM sports_meet_submission WHERE submitted_at IS NOT NULL)) AS totalSignups,
          (SELECT COUNT(*) FROM event WHERE audit_status = 'approved') AS approvedEvents,
          (SELECT COUNT(*) FROM event WHERE audit_status = 'pending') AS pendingEvents,
          (SELECT COUNT(*) FROM event WHERE audit_status = 'rejected') AS rejectedEvents,
          ((SELECT COUNT(*) FROM signup WHERE status = 'pending') + (SELECT COUNT(*) FROM sports_meet_submission WHERE status='pending')) AS pendingSignups,
          ((SELECT COUNT(*) FROM signup WHERE YEARWEEK(created_at, 1) = YEARWEEK(CURDATE(), 1)) + (SELECT COUNT(*) FROM sports_meet_unit WHERE athlete_count>0 AND YEARWEEK(first_registered_at,1)=YEARWEEK(CURDATE(),1))) AS signupsThisWeek,
          (SELECT COUNT(*) FROM event WHERE audit_status = 'approved' AND NOW() BETWEEN signup_start AND signup_end) AS registrationOpenEvents,
          (SELECT COUNT(*) FROM event WHERE audit_status = 'approved' AND signup_end < NOW() AND game_start > NOW()) AS upcomingEvents,
          (SELECT COUNT(*) FROM event WHERE audit_status = 'approved' AND signup_end < NOW() AND NOW() BETWEEN game_start AND game_end) AS runningEvents,
          (SELECT COUNT(*) FROM event WHERE audit_status = 'approved' AND signup_end < NOW() AND game_end < NOW()) AS endedEvents,
          (SELECT COUNT(*) FROM event WHERE audit_status = 'approved' AND signup_end BETWEEN NOW() AND DATE_ADD(NOW(), INTERVAL 7 DAY)) AS closingSoonEvents
        """)
    Stats findAdminStats();

    @Select("""
        SELECT
          (SELECT COUNT(*) FROM event e WHERE e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId})) AS totalEvents,
          0 AS totalUsers,
          (SELECT COUNT(DISTINCT s.unit_id) FROM (SELECT event_id,unit_id FROM signup UNION SELECT event_id,unit_id FROM sports_meet_unit WHERE athlete_count>0) s INNER JOIN event e ON e.id=s.event_id WHERE e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId})) AS totalUnits,
          ((SELECT COUNT(*) FROM signup s INNER JOIN event e ON e.id = s.event_id WHERE e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId})) + (SELECT COUNT(*) FROM sports_meet_submission sm INNER JOIN event e ON e.id=sm.event_id WHERE sm.submitted_at IS NOT NULL AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId})))) AS totalSignups,
          (SELECT COUNT(*) FROM event e WHERE e.audit_status = 'approved' AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) AS approvedEvents,
          (SELECT COUNT(*) FROM event e WHERE e.audit_status = 'pending' AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) AS pendingEvents,
          (SELECT COUNT(*) FROM event e WHERE e.audit_status = 'rejected' AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) AS rejectedEvents,
          ((SELECT COUNT(*) FROM signup s INNER JOIN event e ON e.id = s.event_id WHERE s.status = 'pending' AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) + (SELECT COUNT(*) FROM sports_meet_submission s INNER JOIN event e ON e.id=s.event_id WHERE s.status='pending' AND (e.organizer_id=#{organizerId} OR (e.organizer_id IS NULL AND e.creator_id=#{organizerId})))) AS pendingSignups,
          (SELECT COUNT(*) FROM (SELECT event_id,created_at FROM signup UNION ALL SELECT event_id,first_registered_at AS created_at FROM sports_meet_unit WHERE athlete_count>0) s INNER JOIN event e ON e.id = s.event_id WHERE YEARWEEK(s.created_at, 1) = YEARWEEK(CURDATE(), 1) AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) AS signupsThisWeek,
          (SELECT COUNT(*) FROM event e WHERE e.audit_status = 'approved' AND NOW() BETWEEN e.signup_start AND e.signup_end AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) AS registrationOpenEvents,
          (SELECT COUNT(*) FROM event e WHERE e.audit_status = 'approved' AND e.signup_end < NOW() AND e.game_start > NOW() AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) AS upcomingEvents,
          (SELECT COUNT(*) FROM event e WHERE e.audit_status = 'approved' AND e.signup_end < NOW() AND NOW() BETWEEN e.game_start AND e.game_end AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) AS runningEvents,
          (SELECT COUNT(*) FROM event e WHERE e.audit_status = 'approved' AND e.signup_end < NOW() AND e.game_end < NOW() AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) AS endedEvents,
          (SELECT COUNT(*) FROM event e WHERE e.audit_status = 'approved' AND e.signup_end BETWEEN NOW() AND DATE_ADD(NOW(), INTERVAL 7 DAY) AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))) AS closingSoonEvents
        """)
    Stats findOrganizerStats(@Param("organizerId") Long organizerId);

    @Select("""
        <script>
        SELECT e.id,
               e.name,
               e.location,
               e.status,
               e.audit_status AS auditStatus,
               e.signup_start AS signupStart,
               e.signup_end AS signupEnd,
               e.game_start AS gameStart,
               e.game_end AS gameEnd,
               CASE WHEN e.registration_mode='SPORTS_MEET' THEN (SELECT COUNT(*) FROM sports_meet_submission ms WHERE ms.event_id=e.id AND ms.submitted_at IS NOT NULL) ELSE COALESCE(ss.totalSignups,0) END AS totalSignups,
               CASE WHEN e.registration_mode='SPORTS_MEET' THEN (SELECT COUNT(*) FROM sports_meet_submission ms WHERE ms.event_id=e.id AND ms.status='pending') ELSE COALESCE(ss.pendingSignups,0) END AS pendingSignups,
               CASE WHEN e.registration_mode='SPORTS_MEET' THEN COALESCE(sm.unit_count,0) ELSE COALESCE(ss.unitCount,0) END AS unitCount
        FROM event e
        LEFT JOIN (
          SELECT event_id,
                 COUNT(*) AS totalSignups,
                 SUM(CASE WHEN status = 'pending' THEN 1 ELSE 0 END) AS pendingSignups,
                 COUNT(DISTINCT unit_id) AS unitCount
          FROM signup
          GROUP BY event_id
        ) ss ON ss.event_id = e.id
        LEFT JOIN sports_meet sm ON sm.event_id=e.id
        WHERE e.audit_status = 'approved'
          AND e.game_end &gt;= NOW()
          <if test='organizerId != null'>
            AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))
          </if>
        ORDER BY
          CASE
            WHEN NOW() BETWEEN e.signup_start AND e.signup_end THEN 0
            WHEN e.signup_end &lt; NOW() AND e.game_start &gt; NOW() THEN 1
            WHEN NOW() BETWEEN e.game_start AND e.game_end THEN 2
            ELSE 3
          END,
          e.game_start ASC
        LIMIT 6
        </script>
        """)
    List<EventCard> findFocusEvents(@Param("organizerId") Long organizerId);

    @Select("""
        <script>
        SELECT DATE(s.created_at) AS day, COUNT(*) AS total
        FROM (SELECT event_id,created_at FROM signup UNION ALL SELECT event_id,first_registered_at AS created_at FROM sports_meet_unit WHERE athlete_count>0) s
        <if test='organizerId != null'>
          INNER JOIN event e ON e.id = s.event_id
        </if>
        WHERE s.created_at &gt;= DATE_SUB(CURDATE(), INTERVAL 6 DAY)
        <if test='organizerId != null'>
          AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))
        </if>
        GROUP BY DATE(s.created_at)
        ORDER BY day ASC
        </script>
        """)
    List<TrendPoint> findSignupTrend(@Param("organizerId") Long organizerId);

    @Select("""
        <script>
        SELECT s.id,
               e.name AS eventName,
               COALESCE(u.name, '未关联单位') AS unitName,
               s.status,
               s.created_at AS createdAt
        FROM signup s
        INNER JOIN event e ON e.id = s.event_id
        LEFT JOIN unit u ON u.id = s.unit_id
        WHERE 1 = 1
        <if test='organizerId != null'>
          AND (e.organizer_id = #{organizerId} OR (e.organizer_id IS NULL AND e.creator_id = #{organizerId}))
        </if>
        ORDER BY s.created_at DESC
        LIMIT 6
        </script>
        """)
    List<Activity> findRecentActivities(@Param("organizerId") Long organizerId);
}
