package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.Coach;
import org.apache.ibatis.annotations.*;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CoachMapper {
    @Select("SELECT * FROM coach WHERE unit_id = #{unitId}")
    List<Coach> findByUnitId(Long unitId);

    @Select("SELECT COUNT(*) FROM coach WHERE unit_id = #{unitId}")
    int countByUnitId(Long unitId);

    @Select("SELECT * FROM coach WHERE id = #{id}")
    Coach findById(Long id);

    @Select("<script>SELECT * FROM coach WHERE id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Coach> findByIds(@Param("ids") List<Long> ids);

    @Select("SELECT * FROM coach")
    List<Coach> findAll();

    @Select("SELECT * FROM coach WHERE unit_id = #{unitId} AND role = #{role}")
    List<Coach> findByUnitIdAndRole(@Param("unitId") Long unitId, @Param("role") String role);

    @Select("<script>" +
            "SELECT * FROM coach WHERE 1=1" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='role != null and role != \"\"'> AND role = #{role}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND name LIKE CONCAT('%', #{keyword}, '%')</if>" +
            " ORDER BY created_at DESC" +
            "</script>")
    List<Coach> findByConditions(@Param("unitId") Long unitId, @Param("role") String role, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT * FROM coach WHERE 1=1" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='role != null and role != \"\"'> AND role = #{role}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND name LIKE CONCAT('%', #{keyword}, '%')</if>" +
            " ORDER BY created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<Coach> findByConditionsWithPage(@Param("unitId") Long unitId, @Param("role") String role, @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM coach WHERE 1=1" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='role != null and role != \"\"'> AND role = #{role}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND name LIKE CONCAT('%', #{keyword}, '%')</if>" +
            "</script>")
    int countByConditions(@Param("unitId") Long unitId, @Param("role") String role, @Param("keyword") String keyword);

    @Insert("INSERT INTO coach (unit_id, name, phone, id_number, role, photo_url, created_at, updated_at) VALUES (#{unitId}, #{name}, #{phone}, #{idNumber}, #{role}, #{photoUrl}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(Coach coach);

    @Update("UPDATE coach SET unit_id = #{unitId}, name = #{name}, phone = #{phone}, id_number = #{idNumber}, role = #{role}, photo_url = #{photoUrl}, updated_at = NOW() WHERE id = #{id}")
    void update(Coach coach);

    @Delete("DELETE FROM coach WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM coach WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
    
    @Delete("DELETE FROM coach WHERE unit_id = #{unitId}")
    void deleteByUnitId(Long unitId);
}
