package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.EventUnitParticipation;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface EventUnitParticipationMapper {
    String SELECT_WITH_JOIN = "SELECT eup.*, e.name AS event_name, u.name AS unit_name, u.area AS unit_area, u.type AS unit_type, " +
            "confirmed_user.nickname AS confirmed_by_name, cancelled_user.nickname AS cancelled_by_name " +
            "FROM event_unit_participation eup " +
            "LEFT JOIN event e ON e.id = eup.event_id " +
            "LEFT JOIN unit u ON u.id = eup.unit_id " +
            "LEFT JOIN user confirmed_user ON confirmed_user.id = eup.confirmed_by " +
            "LEFT JOIN user cancelled_user ON cancelled_user.id = eup.cancelled_by ";

    @Insert("INSERT INTO event_unit_participation (event_id, unit_id, status, confirmed_by, confirmed_at, created_at, updated_at) " +
            "VALUES (#{eventId}, #{unitId}, #{status}, #{confirmedBy}, #{confirmedAt}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(EventUnitParticipation participation);

    @Select(SELECT_WITH_JOIN + "WHERE eup.id = #{id}")
    EventUnitParticipation findById(Long id);

    @Select(SELECT_WITH_JOIN + "WHERE eup.event_id = #{eventId} AND eup.unit_id = #{unitId} LIMIT 1")
    EventUnitParticipation findByEventAndUnit(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Select(SELECT_WITH_JOIN + "WHERE eup.event_id = #{eventId} ORDER BY eup.confirmed_at DESC, eup.id DESC")
    List<EventUnitParticipation> findByEventId(Long eventId);

    @Select(SELECT_WITH_JOIN + "WHERE eup.unit_id = #{unitId} ORDER BY eup.updated_at DESC, eup.id DESC")
    List<EventUnitParticipation> findByUnitId(Long unitId);

    @Select("<script>" + SELECT_WITH_JOIN +
            "WHERE eup.event_id = #{eventId} AND eup.unit_id IN " +
            "<foreach collection='unitIds' item='unitId' open='(' separator=',' close=')'>#{unitId}</foreach> " +
            "ORDER BY eup.updated_at DESC, eup.id DESC</script>")
    List<EventUnitParticipation> findByEventAndUnits(@Param("eventId") Long eventId, @Param("unitIds") List<Long> unitIds);

    @Update("UPDATE event_unit_participation SET status = 'confirmed', confirmed_by = #{confirmedBy}, confirmed_at = #{confirmedAt}, " +
            "cancelled_by = NULL, cancelled_at = NULL, cancel_reason = NULL, updated_at = NOW() WHERE id = #{id}")
    void updateConfirmed(EventUnitParticipation participation);

    @Update("UPDATE event_unit_participation SET status = 'cancelled', cancelled_by = #{cancelledBy}, " +
            "cancelled_at = #{cancelledAt}, cancel_reason = #{cancelReason}, updated_at = NOW() WHERE id = #{id}")
    void updateCancelled(EventUnitParticipation participation);
}
