package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SignupIntention;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface SignupIntentionMapper {
    String SELECT_WITH_JOIN = "SELECT si.*, u.name AS unit_name, a.name AS athlete_name, a.gender AS athlete_gender, a.id_card AS athlete_id_card, a.phone AS athlete_phone, " +
            "e.name AS event_name, c.name AS contest_name, c.project_code, cg.name AS group_name, reviewer.nickname AS reviewer_name " +
            "FROM signup_intention si " +
            "LEFT JOIN unit u ON u.id = si.unit_id " +
            "LEFT JOIN athlete a ON a.id = si.athlete_id " +
            "LEFT JOIN event e ON e.id = si.event_id " +
            "LEFT JOIN contest_group cg ON cg.id = si.contest_group_id " +
            "LEFT JOIN contest c ON c.id = cg.contest_id " +
            "LEFT JOIN user reviewer ON reviewer.id = si.reviewer_id ";

    @Insert("INSERT INTO signup_intention (user_id, unit_id, athlete_id, event_id, contest_group_id, item, signup_type, participant_name, status, created_at, updated_at) " +
            "VALUES (#{userId}, #{unitId}, #{athleteId}, #{eventId}, #{contestGroupId}, #{item}, #{signupType}, #{participantName}, #{status}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(SignupIntention intention);

    @Select(SELECT_WITH_JOIN + "WHERE si.id = #{id}")
    SignupIntention findById(Long id);

    @Select("SELECT * FROM signup_intention WHERE id = #{id} FOR UPDATE")
    SignupIntention findByIdForUpdate(Long id);

    @Select("<script>" + SELECT_WITH_JOIN +
            "WHERE si.id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "ORDER BY si.created_at DESC, si.id DESC</script>")
    List<SignupIntention> findByIds(@Param("ids") List<Long> ids);

    @Select(SELECT_WITH_JOIN + "WHERE si.user_id = #{userId} ORDER BY si.created_at DESC, si.id DESC")
    List<SignupIntention> findByUserId(Long userId);

    @Select("<script>" + SELECT_WITH_JOIN +
            "WHERE si.unit_id = #{unitId} " +
            "<if test='eventId != null'>AND si.event_id = #{eventId} </if>" +
            "<if test='status != null and status != \"\"'>AND si.status = #{status} </if>" +
            "ORDER BY si.created_at DESC, si.id DESC</script>")
    List<SignupIntention> findByUnitId(@Param("unitId") Long unitId, @Param("eventId") Long eventId, @Param("status") String status);

    @Select("SELECT COUNT(*) FROM signup_intention si " +
            "WHERE si.athlete_id = #{athleteId} AND si.event_id = #{eventId} AND si.unit_id = #{unitId} " +
            "AND si.status IN ('pending', 'approved')")
    int countEffectiveByAthleteEventUnit(@Param("athleteId") Long athleteId,
                                         @Param("eventId") Long eventId,
                                         @Param("unitId") Long unitId);

    @Select("SELECT COUNT(*) FROM signup_intention " +
            "WHERE event_id = #{eventId} AND unit_id = #{unitId} AND status IN ('pending', 'approved')")
    int countEffectiveByEventAndUnit(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Select(SELECT_WITH_JOIN +
            "WHERE si.event_id = #{eventId} AND si.unit_id = #{unitId} AND si.status = 'approved' " +
            "ORDER BY a.name ASC, si.reviewed_at DESC, si.id DESC")
    List<SignupIntention> findApprovedByEventAndUnit(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Select("<script>SELECT COUNT(DISTINCT si.athlete_id) FROM signup_intention si " +
            "WHERE si.event_id = #{eventId} AND si.unit_id = #{unitId} AND si.status = 'approved' " +
            "AND si.athlete_id IN <foreach collection='athleteIds' item='athleteId' open='(' separator=',' close=')'>#{athleteId}</foreach>" +
            "</script>")
    int countApprovedByEventUnitAthletes(@Param("eventId") Long eventId,
                                         @Param("unitId") Long unitId,
                                         @Param("athleteIds") List<Long> athleteIds);

    @Update("UPDATE signup_intention SET status = #{status}, reject_reason = #{rejectReason}, reviewer_id = #{reviewerId}, " +
            "reviewed_at = NOW(), updated_at = NOW() WHERE id = #{id}")
    void updateAudit(SignupIntention intention);

    @Update("UPDATE signup_intention SET status = 'converted', converted_signup_id = #{convertedSignupId}, converted_at = NOW(), updated_at = NOW() WHERE id = #{id}")
    void updateConverted(@Param("id") Long id, @Param("convertedSignupId") Long convertedSignupId);
}
