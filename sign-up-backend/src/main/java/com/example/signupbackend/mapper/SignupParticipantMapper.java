package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SignupParticipant;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface SignupParticipantMapper {
    @Select("SELECT * FROM signup_participant WHERE id = #{id}")
    SignupParticipant findById(Long id);

    @Select("SELECT * FROM signup_participant WHERE event_id = #{eventId} AND unit_id = #{unitId} " +
            "AND participant_type = #{participantType} AND name = #{name} AND roster_key = #{rosterKey}")
    SignupParticipant findByIdentity(@Param("eventId") Long eventId,
                                     @Param("unitId") Long unitId,
                                     @Param("participantType") String participantType,
                                     @Param("name") String name,
                                     @Param("rosterKey") String rosterKey);

    @Select("SELECT * FROM signup_participant WHERE signup_id = #{signupId} ORDER BY participant_number")
    List<SignupParticipant> findBySignupId(Long signupId);

    @Select("SELECT MAX(CAST(participant_number AS UNSIGNED)) FROM signup_participant WHERE event_id = #{eventId}")
    Integer findMaxNumberByEventId(Long eventId);

    @Insert("INSERT INTO signup_participant (event_id, unit_id, signup_id, participant_type, name, roster_key, participant_number, created_at, updated_at) " +
            "VALUES (#{eventId}, #{unitId}, #{signupId}, #{participantType}, #{name}, #{rosterKey}, #{participantNumber}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(SignupParticipant participant);

    @Delete("DELETE FROM signup_participant WHERE id = #{id}")
    void delete(Long id);
}
