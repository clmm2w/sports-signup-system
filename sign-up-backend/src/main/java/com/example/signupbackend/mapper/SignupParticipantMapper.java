package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SignupParticipant;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface SignupParticipantMapper {
    @Select("SELECT * FROM signup_participant WHERE id = #{id}")
    SignupParticipant findById(Long id);

    @Select("SELECT * FROM signup_participant WHERE event_id = #{eventId} AND unit_id = #{unitId} " +
            "AND participant_type = #{participantType} AND name = #{name} " +
            "AND roster_hash = SHA2(#{rosterKey}, 256) AND roster_key = #{rosterKey}")
    SignupParticipant findByIdentity(@Param("eventId") Long eventId,
                                     @Param("unitId") Long unitId,
                                     @Param("participantType") String participantType,
                                     @Param("name") String name,
                                     @Param("rosterKey") String rosterKey);

    @Select("SELECT * FROM signup_participant WHERE signup_id = #{signupId} ORDER BY participant_number")
    List<SignupParticipant> findBySignupId(Long signupId);

    @Select("SELECT DISTINCT sp.* FROM signup_participant sp " +
            "INNER JOIN signup_detail sd ON sd.participant_id = sp.id " +
            "WHERE sd.signup_id = #{signupId} ORDER BY sp.participant_number")
    List<SignupParticipant> findUsedBySignupId(Long signupId);

    @Select("SELECT MAX(CAST(participant_number AS UNSIGNED)) FROM signup_participant WHERE event_id = #{eventId}")
    Integer findMaxNumberByEventId(Long eventId);

    @Insert("INSERT INTO signup_participant (event_id, unit_id, signup_id, delegation_no, participant_type, name, roster_key, participant_number, created_at, updated_at) " +
            "VALUES (#{eventId}, #{unitId}, #{signupId}, #{delegationNo}, #{participantType}, #{name}, #{rosterKey}, #{participantNumber}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(SignupParticipant participant);

    @Update("UPDATE signup_participant SET delegation_no = #{delegationNo}, updated_at = NOW() WHERE id = #{id}")
    void updateDelegationNo(@Param("id") Long id, @Param("delegationNo") Integer delegationNo);

    @Update("UPDATE signup_participant sp " +
            "INNER JOIN signup_participant_member spm ON spm.participant_id = sp.id " +
            "SET sp.name = #{name}, sp.updated_at = NOW() " +
            "WHERE spm.athlete_id = #{athleteId} AND sp.participant_type = 'individual' AND sp.name <> #{name}")
    int updateIndividualNamesByAthleteId(@Param("athleteId") Long athleteId, @Param("name") String name);

    @Delete("DELETE FROM signup_participant WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM signup_participant WHERE id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "AND NOT EXISTS (SELECT 1 FROM signup_detail sd WHERE sd.participant_id = signup_participant.id)" +
            "</script>")
    void deleteUnusedByIds(@Param("ids") List<Long> ids);
}
