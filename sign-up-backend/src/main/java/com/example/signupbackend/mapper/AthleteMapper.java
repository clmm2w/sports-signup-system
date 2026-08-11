package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.Athlete;
import com.example.signupbackend.entity.SignupAthleteRow;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface AthleteMapper {
    @Select("SELECT * FROM athlete WHERE unit_id = #{unitId} AND status = 'active'")
    List<Athlete> findByUnitId(Long unitId);

    @Select("SELECT COUNT(*) FROM athlete WHERE unit_id = #{unitId}")
    int countAllByUnitId(Long unitId);

    @Select("SELECT * FROM athlete WHERE id = #{id}")
    Athlete findById(Long id);

    @Select("<script>SELECT * FROM athlete WHERE id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Athlete> findByIds(@Param("ids") List<Long> ids);

    @Select("SELECT * FROM athlete WHERE id_card = #{idCard} LIMIT 1")
    Athlete findByIdCard(String idCard);

    @Select("SELECT * FROM athlete WHERE unit_id = #{unitId} AND id_card = #{idCard} ORDER BY id DESC LIMIT 1")
    Athlete findByUnitIdAndIdCard(@Param("unitId") Long unitId, @Param("idCard") String idCard);

    /**
     * Locks the unit-scoped identity row (or its unique-index gap) while an
     * approval either reuses it or creates it. This prevents two reviewers
     * from creating/claiming the same archive concurrently.
     */
    @Select("SELECT * FROM athlete WHERE unit_id = #{unitId} AND id_card = #{idCard} ORDER BY id DESC LIMIT 1 FOR UPDATE")
    Athlete findByUnitIdAndIdCardForUpdate(@Param("unitId") Long unitId, @Param("idCard") String idCard);

    @Select("SELECT * FROM athlete WHERE status = 'active'")
    List<Athlete> findAll();

    @Select("<script>SELECT DISTINCT a.* FROM athlete a WHERE a.id IN (" +
            "SELECT sd.athlete_id FROM signup_detail sd WHERE sd.signup_id = #{signupId} AND sd.athlete_id IS NOT NULL " +
            "UNION SELECT spm.athlete_id FROM signup_detail sd " +
            "INNER JOIN signup_participant_member spm ON spm.participant_id = sd.participant_id " +
            "WHERE sd.signup_id = #{signupId}) ORDER BY a.id</script>")
    List<Athlete> findBySignupId(Long signupId);

    @Select("<script>SELECT DISTINCT linked.signup_id, a.* FROM (" +
            "SELECT sd.signup_id, sd.athlete_id FROM signup_detail sd " +
            "WHERE sd.signup_id IN <foreach collection='signupIds' item='signupId' open='(' separator=',' close=')'>#{signupId}</foreach> " +
            "AND sd.athlete_id IS NOT NULL " +
            "UNION SELECT sd.signup_id, spm.athlete_id FROM signup_detail sd " +
            "INNER JOIN signup_participant_member spm ON spm.participant_id = sd.participant_id " +
            "WHERE sd.signup_id IN <foreach collection='signupIds' item='signupId' open='(' separator=',' close=')'>#{signupId}</foreach>" +
            ") linked INNER JOIN athlete a ON a.id = linked.athlete_id " +
            "ORDER BY linked.signup_id, a.id</script>")
    List<SignupAthleteRow> findBySignupIds(@Param("signupIds") List<Long> signupIds);

    @Select("<script>" +
            "SELECT * FROM athlete WHERE status = 'active'" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='gender != null and gender != \"\"'> AND gender = #{gender}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR id_card LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            "</script>")
    List<Athlete> findByConditions(@Param("unitId") Long unitId, @Param("gender") String gender, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT * FROM athlete WHERE status = 'active'" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='gender != null and gender != \"\"'> AND gender = #{gender}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR id_card LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<Athlete> findByConditionsWithPage(@Param("unitId") Long unitId, @Param("gender") String gender, @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM athlete WHERE status = 'active'" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='gender != null and gender != \"\"'> AND gender = #{gender}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR id_card LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            "</script>")
    int countByConditions(@Param("unitId") Long unitId, @Param("gender") String gender, @Param("keyword") String keyword);

    @Insert("INSERT INTO athlete (unit_id, name, identity_type, issuing_country, id_card, phone, gender, birthdate, photo_url, status, created_at, updated_at) VALUES (#{unitId}, #{name}, #{identityType}, #{issuingCountry}, #{idCard}, #{phone}, #{gender}, #{birthdate}, #{photoUrl}, 'active', NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(Athlete athlete);

    @Update("UPDATE athlete SET unit_id = #{unitId}, name = #{name}, identity_type = #{identityType}, issuing_country = #{issuingCountry}, id_card = #{idCard}, phone = #{phone}, gender = #{gender}, birthdate = #{birthdate}, photo_url = #{photoUrl}, updated_at = NOW() WHERE id = #{id}")
    int update(Athlete athlete);

    @Update("UPDATE athlete SET status = 'removed', removed_at = NOW(), removed_reason = #{reason}, updated_at = NOW() WHERE id = #{id}")
    void markRemoved(@Param("id") Long id, @Param("reason") String reason);

    @Update("UPDATE athlete SET status = 'active', removed_at = NULL, removed_reason = NULL, updated_at = NOW() WHERE id = #{id}")
    void reactivate(Long id);

    @Select("SELECT " +
            "(SELECT COUNT(*) FROM signup_detail WHERE athlete_id = #{athleteId}) + " +
            "(SELECT COUNT(*) FROM signup_participant_member WHERE athlete_id = #{athleteId}) + " +
            "(SELECT COUNT(*) FROM signup_intention WHERE athlete_id = #{athleteId}) + " +
            "(SELECT COUNT(*) FROM user_unit_binding WHERE athlete_id = #{athleteId}) + " +
            "(SELECT COUNT(*) FROM unit_join_request WHERE athlete_id = #{athleteId} OR created_athlete_id = #{athleteId})")
    int countRetentionReferences(@Param("athleteId") Long athleteId);

    @Delete("DELETE FROM athlete WHERE id = #{id}")
    void delete(Long id);

}
