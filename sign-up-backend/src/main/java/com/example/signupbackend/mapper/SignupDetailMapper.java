package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SignupDetail;
import org.apache.ibatis.annotations.*;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SignupDetailMapper {
    @Select("SELECT sd.*, sp.name AS participant_name, sp.participant_number, " +
            "sp.participant_number AS athlete_number, " +
            "a.photo_url AS photo_url, " +
            "COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type FROM signup_detail sd " +
            "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " +
            "LEFT JOIN athlete a ON a.id = sd.athlete_id " +
            "WHERE sd.signup_id = #{signupId}")
    List<SignupDetail> findBySignupId(Long signupId);

    @Select("SELECT sd.*, sp.name AS participant_name, sp.participant_number, " +
            "sp.participant_number AS athlete_number, " +
            "a.photo_url AS photo_url, " +
            "COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type FROM signup_detail sd " +
            "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " +
            "LEFT JOIN athlete a ON a.id = sd.athlete_id " +
            "WHERE sd.id = #{id}")
    SignupDetail findById(Long id);

    @Select("SELECT sd.*, sp.name AS participant_name, sp.participant_number, " +
            "sp.participant_number AS athlete_number, " +
            "a.photo_url AS photo_url, " +
            "COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type FROM signup_detail sd " +
            "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " +
            "LEFT JOIN athlete a ON a.id = sd.athlete_id")
    List<SignupDetail> findAll();

    @Select("<script>SELECT sd.*, sp.name AS participant_name, sp.participant_number, " +
            "sp.participant_number AS athlete_number, " +
            "a.photo_url AS photo_url, " +
            "COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type FROM signup_detail sd " +
            "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " +
            "LEFT JOIN athlete a ON a.id = sd.athlete_id " +
            "WHERE sd.id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<SignupDetail> findByIds(@Param("ids") List<Long> ids);

    @Select("SELECT COUNT(*) FROM signup_detail WHERE participant_id = #{participantId}")
    int countByParticipantId(Long participantId);

    @Select("SELECT COUNT(*) FROM signup_detail WHERE contest_group_id = #{contestGroupId}")
    int countByContestGroupId(Long contestGroupId);

    @Select("SELECT COUNT(*) FROM signup_detail sd INNER JOIN contest_group cg ON cg.id = sd.contest_group_id WHERE cg.contest_id = #{contestId}")
    int countByContestId(Long contestId);

    @Insert("INSERT INTO signup_detail (signup_id, athlete_id, participant_id, signup_type, contest_group_id, item, created_at, updated_at) " +
            "VALUES (#{signupId}, #{athleteId}, #{participantId}, #{signupType}, #{contestGroupId}, #{item}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(SignupDetail signupDetail);

    @Update("UPDATE signup_detail SET signup_id = #{signupId}, athlete_id = #{athleteId}, participant_id = #{participantId}, signup_type = #{signupType}, contest_group_id = #{contestGroupId}, item = #{item}, updated_at = NOW() WHERE id = #{id}")
    void update(SignupDetail signupDetail);

    @Delete("DELETE FROM signup_detail WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM signup_detail WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
    
    @Delete("DELETE FROM signup_detail WHERE signup_id = #{signupId}")
    void deleteBySignupId(Long signupId);
}
