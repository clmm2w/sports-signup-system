package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.UnitJoinRequest;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface UnitJoinRequestMapper {
    String SELECT_WITH_JOIN = "SELECT r.*, u.name AS unit_name, usr.username, usr.nickname, " +
            "reviewer.nickname AS reviewer_name, a.name AS athlete_name FROM unit_join_request r " +
            "LEFT JOIN unit u ON u.id = r.unit_id " +
            "LEFT JOIN user usr ON usr.id = r.user_id " +
            "LEFT JOIN user reviewer ON reviewer.id = r.reviewer_id " +
            "LEFT JOIN athlete a ON a.id = COALESCE(r.athlete_id, r.created_athlete_id) ";

    String SELECT_WITH_AUDIT_MATCH = "SELECT r.*, matched.id AS matched_athlete_id, matched.name AS matched_athlete_name, " +
            "matched.identity_type AS matched_athlete_identity_type, matched.issuing_country AS matched_athlete_issuing_country, " +
            "u.name AS unit_name, usr.username, usr.nickname, reviewer.nickname AS reviewer_name, a.name AS athlete_name FROM unit_join_request r " +
            "LEFT JOIN unit u ON u.id = r.unit_id " +
            "LEFT JOIN user usr ON usr.id = r.user_id " +
            "LEFT JOIN user reviewer ON reviewer.id = r.reviewer_id " +
            "LEFT JOIN athlete a ON a.id = COALESCE(r.athlete_id, r.created_athlete_id) " +
            "LEFT JOIN athlete matched ON matched.unit_id = r.unit_id " +
            "AND matched.id_card = r.id_card " +
            "AND matched.identity_type = usr.identity_type " +
            "AND matched.issuing_country = usr.issuing_country ";

    @Insert("INSERT INTO unit_join_request (user_id, unit_id, applicant_name, id_card, phone, gender, birthdate, status, created_at, updated_at) " +
            "VALUES (#{userId}, #{unitId}, #{applicantName}, #{idCard}, #{phone}, #{gender}, #{birthdate}, #{status}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(UnitJoinRequest request);

    @Select(SELECT_WITH_JOIN + "WHERE r.id = #{id}")
    UnitJoinRequest findById(Long id);

    @Select(SELECT_WITH_JOIN + "WHERE r.user_id = #{userId} ORDER BY r.created_at DESC, r.id DESC")
    List<UnitJoinRequest> findByUserId(Long userId);

    @Select("SELECT COUNT(*) FROM unit_join_request WHERE unit_id = #{unitId}")
    int countByUnitId(Long unitId);

    @Select("<script>" + SELECT_WITH_AUDIT_MATCH +
            "WHERE r.unit_id = #{unitId} " +
            "<if test='status != null and status != \"\"'>AND r.status = #{status} </if>" +
            "ORDER BY r.created_at DESC, r.id DESC</script>")
    List<UnitJoinRequest> findByUnitId(@Param("unitId") Long unitId, @Param("status") String status);

    @Select("SELECT COUNT(*) FROM unit_join_request WHERE user_id = #{userId} AND unit_id = #{unitId} AND status = 'pending'")
    int countPendingByUserAndUnit(@Param("userId") Long userId, @Param("unitId") Long unitId);

    @Select("SELECT id FROM unit_join_request WHERE user_id = #{userId} AND unit_id = #{unitId} AND status = 'pending' ORDER BY id DESC LIMIT 1 FOR UPDATE")
    Long findPendingIdByUserAndUnitForUpdate(@Param("userId") Long userId, @Param("unitId") Long unitId);

    @Update("UPDATE unit_join_request SET status = 'approving', reviewer_id = #{reviewerId}, updated_at = NOW() " +
            "WHERE id = #{id} AND status = 'pending'")
    int claimPendingForApproval(@Param("id") Long id, @Param("reviewerId") Long reviewerId);

    @Update("UPDATE unit_join_request SET status = 'rejected', reject_reason = #{rejectReason}, reviewer_id = #{reviewerId}, " +
            "reviewed_at = NOW(), updated_at = NOW() WHERE id = #{id} AND status = 'pending'")
    int rejectPending(@Param("id") Long id, @Param("reviewerId") Long reviewerId, @Param("rejectReason") String rejectReason);

    @Update("UPDATE unit_join_request SET status = #{status}, reject_reason = #{rejectReason}, reviewer_id = #{reviewerId}, " +
            "reviewed_at = NOW(), athlete_id = #{athleteId}, created_athlete_id = #{createdAthleteId}, updated_at = NOW() WHERE id = #{id}")
    void updateAudit(UnitJoinRequest request);
}
