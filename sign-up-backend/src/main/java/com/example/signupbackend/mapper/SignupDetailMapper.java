package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SignupDetail;
import org.apache.ibatis.annotations.*;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SignupDetailMapper {
    @Select("SELECT * FROM signup_detail WHERE signup_id = #{signupId}")
    List<SignupDetail> findBySignupId(Long signupId);

    @Select("SELECT * FROM signup_detail WHERE id = #{id}")
    SignupDetail findById(Long id);

    @Select("SELECT * FROM signup_detail")
    List<SignupDetail> findAll();

    @Insert("INSERT INTO signup_detail (signup_id, athlete_id, contest_group_id, item, created_at, updated_at) VALUES (#{signupId}, #{athleteId}, #{contestGroupId}, #{item}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(SignupDetail signupDetail);

    @Update("UPDATE signup_detail SET signup_id = #{signupId}, athlete_id = #{athleteId}, contest_group_id = #{contestGroupId}, item = #{item}, updated_at = NOW() WHERE id = #{id}")
    void update(SignupDetail signupDetail);

    @Delete("DELETE FROM signup_detail WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM signup_detail WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
    
    @Delete("DELETE FROM signup_detail WHERE signup_id = #{signupId}")
    void deleteBySignupId(Long signupId);
}