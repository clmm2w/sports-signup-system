package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.ParticipantMemberInfo;
import com.example.signupbackend.entity.SignupParticipantMember;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface SignupParticipantMemberMapper {
    @Select("SELECT spm.athlete_id, a.name, a.gender, a.birthdate, a.id_card, a.phone, a.photo_url, spm.member_order " +
            "FROM signup_participant_member spm " +
            "LEFT JOIN athlete a ON a.id = spm.athlete_id " +
            "WHERE spm.participant_id = #{participantId} ORDER BY spm.member_order, spm.id")
    List<ParticipantMemberInfo> findMemberInfos(Long participantId);

    @Select("SELECT * FROM signup_participant_member WHERE participant_id = #{participantId} ORDER BY member_order, id")
    List<SignupParticipantMember> findByParticipantId(Long participantId);

    @Insert("INSERT INTO signup_participant_member (participant_id, athlete_id, member_order, created_at, updated_at) " +
            "VALUES (#{participantId}, #{athleteId}, #{memberOrder}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(SignupParticipantMember member);

    @Delete("DELETE FROM signup_participant_member WHERE participant_id = #{participantId}")
    void deleteByParticipantId(Long participantId);
}
