package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.Contest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;

import java.util.List;

@Mapper
public interface ContestMapper {
    @Select("SELECT * FROM contest WHERE event_id = #{eventId}")
    List<Contest> findByEventId(Long eventId);

    @Select("SELECT * FROM contest WHERE id = #{id}")
    Contest findById(Long id);

    @Select("SELECT * FROM contest")
    List<Contest> findAll();

    @Select("<script>" +
            "SELECT * FROM contest WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND name LIKE CONCAT('%', #{keyword}, '%')</if>" +
            " ORDER BY created_at DESC" +
            "</script>")
    List<Contest> findByConditions(@Param("eventId") Long eventId, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT * FROM contest WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND name LIKE CONCAT('%', #{keyword}, '%')</if>" +
            " ORDER BY created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<Contest> findByConditionsWithPage(@Param("eventId") Long eventId, @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM contest WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND name LIKE CONCAT('%', #{keyword}, '%')</if>" +
            "</script>")
    int countByConditions(@Param("eventId") Long eventId, @Param("keyword") String keyword);

    @Insert("INSERT INTO contest (event_id, name, created_at, updated_at) VALUES (#{eventId}, #{name}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(Contest contest);

    @Update("UPDATE contest SET event_id = #{eventId}, name = #{name}, updated_at = NOW() WHERE id = #{id}")
    void update(Contest contest);

    @Delete("DELETE FROM contest WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM contest WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
}