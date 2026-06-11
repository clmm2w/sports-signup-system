package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.UnitCreateRequest;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface UnitCreateRequestMapper {
    String SELECT_WITH_JOIN = "SELECT r.*, usr.username, usr.nickname, reviewer.nickname AS reviewer_name FROM unit_create_request r " +
            "LEFT JOIN user usr ON usr.id = r.user_id " +
            "LEFT JOIN user reviewer ON reviewer.id = r.reviewer_id ";

    @Insert("INSERT INTO unit_create_request (user_id, name, type, contact_person, contact_phone, area, address, status, created_at, updated_at) " +
            "VALUES (#{userId}, #{name}, #{type}, #{contactPerson}, #{contactPhone}, #{area}, #{address}, #{status}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(UnitCreateRequest request);

    @Select(SELECT_WITH_JOIN + "WHERE r.id = #{id}")
    UnitCreateRequest findById(Long id);

    @Select(SELECT_WITH_JOIN + "WHERE r.user_id = #{userId} ORDER BY r.created_at DESC, r.id DESC")
    List<UnitCreateRequest> findByUserId(Long userId);

    @Select("<script>" + SELECT_WITH_JOIN +
            "WHERE 1=1 " +
            "<if test='status != null and status != \"\"'>AND r.status = #{status} </if>" +
            "ORDER BY r.created_at DESC, r.id DESC</script>")
    List<UnitCreateRequest> findByStatus(@Param("status") String status);

    @Select("SELECT COUNT(*) FROM unit_create_request WHERE user_id = #{userId} AND name = #{name} AND status = 'pending'")
    int countPendingByUserAndName(@Param("userId") Long userId, @Param("name") String name);

    @Select("SELECT COUNT(*) FROM unit_create_request WHERE user_id = #{userId} AND status = 'pending'")
    int countPendingByUser(Long userId);

    @Update("UPDATE unit_create_request SET status = #{status}, reject_reason = #{rejectReason}, reviewer_id = #{reviewerId}, " +
            "reviewed_at = NOW(), created_unit_id = #{createdUnitId}, updated_at = NOW() WHERE id = #{id}")
    void updateAudit(UnitCreateRequest request);
}
