package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SignupDetail;
import com.example.signupbackend.entity.SignupDetailStats;
import com.example.signupbackend.entity.SignupDetailVO;
import com.example.signupbackend.entity.ParticipantMemberRow;
import org.apache.ibatis.annotations.*;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SignupDetailMapper {
    @SelectProvider(type = SignupDetailSqlProvider.class, method = "selectPage")
    List<SignupDetailVO> findPage(@Param("eventId") Long eventId,
                                  @Param("unitName") String unitName,
                                  @Param("contestId") Long contestId,
                                  @Param("gender") String gender,
                                  @Param("organizerId") Long organizerId,
                                  @Param("offset") int offset,
                                  @Param("size") int size);

    @SelectProvider(type = SignupDetailSqlProvider.class, method = "selectGroupedList")
    List<SignupDetailVO> findGroupedList(@Param("eventId") Long eventId,
                                         @Param("unitName") String unitName,
                                         @Param("contestId") Long contestId,
                                         @Param("gender") String gender,
                                         @Param("organizerId") Long organizerId,
                                         @Param("contestIds") List<Long> contestIds);

    @SelectProvider(type = SignupDetailSqlProvider.class, method = "selectGroupedContestIds")
    List<Long> findGroupedContestIds(@Param("eventId") Long eventId,
                                     @Param("unitName") String unitName,
                                     @Param("contestId") Long contestId,
                                     @Param("gender") String gender,
                                     @Param("organizerId") Long organizerId,
                                     @Param("offset") int offset,
                                     @Param("size") int size);

    @SelectProvider(type = SignupDetailSqlProvider.class, method = "countGroupedContests")
    long countGroupedContests(@Param("eventId") Long eventId,
                              @Param("unitName") String unitName,
                              @Param("contestId") Long contestId,
                              @Param("gender") String gender,
                              @Param("organizerId") Long organizerId);

    @SelectProvider(type = SignupDetailSqlProvider.class, method = "countPage")
    long countPage(@Param("eventId") Long eventId,
                   @Param("unitName") String unitName,
                   @Param("contestId") Long contestId,
                   @Param("gender") String gender,
                   @Param("organizerId") Long organizerId);

    @SelectProvider(type = SignupDetailSqlProvider.class, method = "selectStats")
    SignupDetailStats findStats(@Param("eventId") Long eventId,
                                @Param("unitName") String unitName,
                                @Param("contestId") Long contestId,
                                @Param("gender") String gender,
                                @Param("organizerId") Long organizerId);

    @SelectProvider(type = SignupDetailSqlProvider.class, method = "countDistinctAthletes")
    long countDistinctAthletes(@Param("eventId") Long eventId,
                               @Param("unitName") String unitName,
                               @Param("contestId") Long contestId,
                               @Param("gender") String gender,
                               @Param("organizerId") Long organizerId);

    @Select("<script>SELECT spm.participant_id, spm.athlete_id, a.name, a.gender, a.birthdate, a.id_card, " +
            "a.phone, a.photo_url, spm.member_order FROM signup_participant_member spm " +
            "LEFT JOIN athlete a ON a.id = spm.athlete_id " +
            "WHERE spm.participant_id IN " +
            "<foreach collection='participantIds' item='participantId' open='(' separator=',' close=')'>#{participantId}</foreach> " +
            "ORDER BY spm.participant_id, spm.member_order, spm.id</script>")
    List<ParticipantMemberRow> findParticipantMemberRows(@Param("participantIds") List<Long> participantIds);

    @Select("SELECT sd.id, sd.signup_id, s.event_id, e.name AS event_name, s.unit_id, u.name AS unit_name, " +
            "sd.athlete_id, a.name AS athlete_name, a.gender AS athlete_gender, a.photo_url, " +
            "sd.participant_id, COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type, " +
            "COALESCE(sp.delegation_no, 1) AS delegation_no, " +
            "EXISTS(SELECT 1 FROM event_delegation_rule edr WHERE edr.event_id = s.event_id) AS delegation_enabled, " +
            "sp.name AS participant_name, sp.participant_number, cg.id AS contest_group_id, " +
            "cg.name AS contest_group_name, cg.name AS level_name, c.name AS match_type_name, sd.item, " +
            "cg.male_items, cg.female_items, s.status, sp.participant_number AS athlete_number, " +
            "sd.created_at, sd.updated_at FROM signup_detail sd " +
            "INNER JOIN signup s ON s.id = sd.signup_id " +
            "LEFT JOIN event e ON e.id = s.event_id " +
            "LEFT JOIN unit u ON u.id = s.unit_id " +
            "LEFT JOIN athlete a ON a.id = sd.athlete_id " +
            "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " +
            "LEFT JOIN contest_group cg ON cg.id = sd.contest_group_id " +
            "LEFT JOIN contest c ON c.id = cg.contest_id " +
            "ORDER BY sd.id")
    List<SignupDetailVO> findFullList();

    @Select("SELECT spm.participant_id, spm.athlete_id, a.name, a.gender, a.birthdate, a.id_card, " +
            "a.phone, a.photo_url, spm.member_order FROM signup_participant_member spm " +
            "LEFT JOIN athlete a ON a.id = spm.athlete_id " +
            "ORDER BY spm.participant_id, spm.member_order, spm.id")
    List<ParticipantMemberRow> findAllParticipantMemberRows();

    @Select("SELECT sd.*, sp.name AS participant_name, sp.participant_number, " +
            "COALESCE(sp.delegation_no, 1) AS delegation_no, " +
            "sp.participant_number AS athlete_number, " +
            "a.photo_url AS photo_url, " +
            "COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type FROM signup_detail sd " +
            "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " +
            "LEFT JOIN athlete a ON a.id = sd.athlete_id " +
            "WHERE sd.signup_id = #{signupId}")
    List<SignupDetail> findBySignupId(Long signupId);

    @Select("<script>SELECT sd.*, sp.name AS participant_name, sp.participant_number, " +
            "COALESCE(sp.delegation_no, 1) AS delegation_no, " +
            "sp.participant_number AS athlete_number, " +
            "a.photo_url AS photo_url, " +
            "COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type FROM signup_detail sd " +
            "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " +
            "LEFT JOIN athlete a ON a.id = sd.athlete_id " +
            "WHERE sd.signup_id IN <foreach collection='signupIds' item='signupId' open='(' separator=',' close=')'>#{signupId}</foreach> " +
            "ORDER BY sd.signup_id, sd.id</script>")
    List<SignupDetail> findBySignupIds(@Param("signupIds") List<Long> signupIds);

    @Select("SELECT sd.*, sp.name AS participant_name, sp.participant_number, " +
            "COALESCE(sp.delegation_no, 1) AS delegation_no, " +
            "sp.participant_number AS athlete_number, " +
            "a.photo_url AS photo_url, " +
            "COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type FROM signup_detail sd " +
            "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " +
            "LEFT JOIN athlete a ON a.id = sd.athlete_id " +
            "WHERE sd.id = #{id}")
    SignupDetail findById(Long id);

    @Select("SELECT sd.*, sp.name AS participant_name, sp.participant_number, " +
            "COALESCE(sp.delegation_no, 1) AS delegation_no, " +
            "sp.participant_number AS athlete_number, " +
            "a.photo_url AS photo_url, " +
            "COALESCE(sd.signup_type, sp.participant_type, 'individual') AS signup_type FROM signup_detail sd " +
            "LEFT JOIN signup_participant sp ON sp.id = sd.participant_id " +
            "LEFT JOIN athlete a ON a.id = sd.athlete_id")
    List<SignupDetail> findAll();

    @Select("<script>SELECT sd.*, sp.name AS participant_name, sp.participant_number, " +
            "COALESCE(sp.delegation_no, 1) AS delegation_no, " +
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

    @Delete("<script>DELETE FROM signup_detail WHERE signup_id IN " +
            "<foreach collection='signupIds' item='signupId' open='(' separator=',' close=')'>#{signupId}</foreach></script>")
    void deleteBySignupIds(@Param("signupIds") List<Long> signupIds);
}
