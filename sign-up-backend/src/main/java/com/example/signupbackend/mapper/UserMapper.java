package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface UserMapper {
    @Select("SELECT * FROM user WHERE username = #{username} OR phone = #{username}")
    User findByUsernameOrPhone(String username);

    @Select("SELECT * FROM user WHERE id = #{id}")
    User findById(Long id);

    @Select("SELECT * FROM user")
    List<User> findAll();

    @Select("<script>" +
            "SELECT * FROM user WHERE 1=1" +
            "<if test='role != null and role != \"\"'> AND role = #{role}</if>" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (username LIKE CONCAT('%', #{keyword}, '%') OR nickname LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            "</script>")
    List<User> findByConditions(@Param("role") String role, @Param("unitId") Long unitId, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT * FROM user WHERE 1=1" +
            "<if test='role != null and role != \"\"'> AND role = #{role}</if>" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (username LIKE CONCAT('%', #{keyword}, '%') OR nickname LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<User> findByConditionsWithPage(@Param("role") String role, @Param("unitId") Long unitId, @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM user WHERE 1=1" +
            "<if test='role != null and role != \"\"'> AND role = #{role}</if>" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (username LIKE CONCAT('%', #{keyword}, '%') OR nickname LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            "</script>")
    int countByConditions(@Param("role") String role, @Param("unitId") Long unitId, @Param("keyword") String keyword);

    @Insert("INSERT INTO user (username, password, nickname, phone, role, unit_id, created_at, updated_at) VALUES (#{username}, #{password}, #{nickname}, #{phone}, #{role}, #{unitId}, NOW(), NOW())")
    void insert(User user);

    @Update("UPDATE user SET username = #{username}, password = #{password}, nickname = #{nickname}, phone = #{phone}, role = #{role}, unit_id = #{unitId}, updated_at = NOW() WHERE id = #{id}")
    void update(User user);

    @Update("<script>UPDATE user SET nickname = #{nickname}, phone = #{phone}, role = #{role}, enabled = #{enabled}, unit_id = #{unitId}, updated_at = NOW() WHERE id = #{id}</script>")
    void updateWithoutPassword(User user);

    @Update("UPDATE user SET password = #{password}, updated_at = NOW() WHERE id = #{id}")
    void updatePassword(@Param("id") Long id, @Param("password") String password);

    @Update("UPDATE user SET role = #{role}, updated_at = NOW() WHERE id = #{id}")
    void updateRole(@Param("id") Long id, @Param("role") String role);

    @Delete("DELETE FROM user WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM user WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
    
    @Update("UPDATE user SET unit_id = NULL, updated_at = NOW() WHERE unit_id = #{unitId}")
    void updateUnitIdToNullByUnitId(Long unitId);
    
    @Select("SELECT * FROM user WHERE role = #{role}")
    List<User> findByRole(String role);
}