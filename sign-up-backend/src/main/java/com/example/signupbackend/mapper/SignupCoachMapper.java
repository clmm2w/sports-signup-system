package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SignupCoach;
import org.apache.ibatis.annotations.*;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SignupCoachMapper {
    @Select("SELECT * FROM signup_coach WHERE signup_id = #{signupId}")
    List<SignupCoach> findBySignupId(Long signupId);

    @Select("<script>SELECT * FROM signup_coach WHERE signup_id IN " +
            "<foreach collection='signupIds' item='signupId' open='(' separator=',' close=')'>#{signupId}</foreach> " +
            "ORDER BY signup_id, id</script>")
    List<SignupCoach> findBySignupIds(@Param("signupIds") List<Long> signupIds);

    @Select("SELECT * FROM signup_coach WHERE id = #{id}")
    SignupCoach findById(Long id);

    @Select("SELECT * FROM signup_coach")
    List<SignupCoach> findAll();

    @Insert("INSERT INTO signup_coach (signup_id, coach_id, created_at) VALUES (#{signupId}, #{coachId}, NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(SignupCoach signupCoach);

    @Delete("DELETE FROM signup_coach WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM signup_coach WHERE signup_id = #{signupId}</script>")
    void deleteBySignupId(Long signupId);

    @Delete("<script>DELETE FROM signup_coach WHERE signup_id IN " +
            "<foreach collection='signupIds' item='signupId' open='(' separator=',' close=')'>#{signupId}</foreach></script>")
    void deleteBySignupIds(@Param("signupIds") List<Long> signupIds);
}
