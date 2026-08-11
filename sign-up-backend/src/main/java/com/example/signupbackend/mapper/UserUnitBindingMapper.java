package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.UserUnitBinding;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface UserUnitBindingMapper {
    String SELECT_WITH_JOIN = "SELECT b.*, u.name AS unit_name, a.name AS athlete_name, a.gender AS athlete_gender, " +
            "a.id_card AS athlete_id_card, a.phone AS athlete_phone, a.photo_url AS athlete_photo_url FROM user_unit_binding b " +
            "LEFT JOIN unit u ON u.id = b.unit_id " +
            "LEFT JOIN athlete a ON a.id = b.athlete_id ";

    @Select(SELECT_WITH_JOIN + "WHERE b.id = #{id}")
    UserUnitBinding findById(Long id);

    @Select(SELECT_WITH_JOIN + "WHERE b.user_id = #{userId} ORDER BY b.updated_at DESC, b.id DESC")
    List<UserUnitBinding> findByUserId(Long userId);

    @Select("SELECT COUNT(*) FROM user_unit_binding WHERE unit_id = #{unitId}")
    int countByUnitId(Long unitId);

    @Select(SELECT_WITH_JOIN + "WHERE b.user_id = #{userId} AND b.status = 'active' ORDER BY b.updated_at DESC, b.id DESC LIMIT 1")
    UserUnitBinding findActiveByUserId(Long userId);

    @Select(SELECT_WITH_JOIN + "WHERE b.user_id = #{userId} AND b.status = 'active' AND b.id != #{excludedId} ORDER BY b.updated_at DESC, b.id DESC LIMIT 1")
    UserUnitBinding findActiveByUserIdExcluding(@Param("userId") Long userId, @Param("excludedId") Long excludedId);

    @Select(SELECT_WITH_JOIN + "WHERE b.user_id = #{userId} AND b.unit_id = #{unitId} AND b.status = 'active' ORDER BY b.id DESC LIMIT 1")
    UserUnitBinding findActiveByUserIdAndUnitId(@Param("userId") Long userId, @Param("unitId") Long unitId);

    @Select(SELECT_WITH_JOIN + "WHERE b.user_id = #{userId} AND b.unit_id = #{unitId} AND b.status = 'active' ORDER BY b.id DESC LIMIT 1 FOR UPDATE")
    UserUnitBinding findActiveByUserIdAndUnitIdForUpdate(@Param("userId") Long userId, @Param("unitId") Long unitId);

    @Select(SELECT_WITH_JOIN + "WHERE b.user_id = #{userId} AND b.athlete_id = #{athleteId} AND b.status = 'active' ORDER BY b.id DESC LIMIT 1")
    UserUnitBinding findActiveByUserIdAndAthleteId(@Param("userId") Long userId, @Param("athleteId") Long athleteId);

    @Select(SELECT_WITH_JOIN + "WHERE b.athlete_id = #{athleteId} AND b.status = 'active' ORDER BY b.updated_at DESC, b.id DESC LIMIT 1")
    UserUnitBinding findActiveByAthleteId(Long athleteId);

    @Select(SELECT_WITH_JOIN + "WHERE b.athlete_id = #{athleteId} AND b.status = 'active' ORDER BY b.updated_at DESC, b.id DESC LIMIT 1 FOR UPDATE")
    UserUnitBinding findActiveByAthleteIdForUpdate(Long athleteId);

    @Insert("INSERT INTO user_unit_binding (user_id, unit_id, athlete_id, status, source_request_id, source_type, reviewer_id, reviewed_at, created_at, updated_at) " +
            "VALUES (#{userId}, #{unitId}, #{athleteId}, #{status}, #{sourceRequestId}, #{sourceType}, #{reviewerId}, #{reviewedAt}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(UserUnitBinding binding);

    @Update("UPDATE user_unit_binding SET status = 'unbound', unbind_reason = #{reason}, updated_at = NOW() WHERE user_id = #{userId} AND status = 'active'")
    int unbindActiveByUserId(@Param("userId") Long userId, @Param("reason") String reason);

    @Update("UPDATE user_unit_binding SET status = 'unbound', unbind_reason = #{reason}, updated_at = NOW() WHERE unit_id = #{unitId} AND status = 'active'")
    void unbindActiveByUnitId(@Param("unitId") Long unitId, @Param("reason") String reason);

    @Update("UPDATE user_unit_binding SET status = 'unbound', unbind_reason = #{reason}, updated_at = NOW() WHERE id = #{id}")
    void unbindById(@Param("id") Long id, @Param("reason") String reason);

    @Update("UPDATE user_unit_binding SET status = 'unbound', unbind_reason = #{reason}, updated_at = NOW() WHERE athlete_id = #{athleteId} AND status = 'active'")
    void unbindActiveByAthleteId(@Param("athleteId") Long athleteId, @Param("reason") String reason);

    @Update("UPDATE user_unit_binding SET athlete_id = #{athleteId}, source_type = #{sourceType}, updated_at = NOW() WHERE id = #{id}")
    void updateAthleteId(@Param("id") Long id, @Param("athleteId") Long athleteId, @Param("sourceType") String sourceType);

    @Update("UPDATE user_unit_binding SET unit_id = #{unitId}, updated_at = NOW() WHERE id = #{id}")
    void updateUnitId(@Param("id") Long id, @Param("unitId") Long unitId);
}
