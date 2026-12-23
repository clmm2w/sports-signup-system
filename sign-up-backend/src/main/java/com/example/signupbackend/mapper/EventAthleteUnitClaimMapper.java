package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.EventAthleteUnitClaim;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface EventAthleteUnitClaimMapper {
    @Insert("INSERT IGNORE INTO event_athlete_unit_claim (event_id, identity_key, unit_id, created_at, updated_at) " +
            "VALUES (#{eventId}, #{identityKey}, #{unitId}, NOW(), NOW())")
    int insertIgnore(@Param("eventId") Long eventId,
                     @Param("identityKey") String identityKey,
                     @Param("unitId") Long unitId);

    @Select("SELECT * FROM event_athlete_unit_claim WHERE event_id = #{eventId} AND identity_key = #{identityKey} FOR UPDATE")
    EventAthleteUnitClaim findForUpdate(@Param("eventId") Long eventId,
                                        @Param("identityKey") String identityKey);

    @Update("UPDATE event_athlete_unit_claim SET unit_id = #{unitId}, updated_at = NOW() WHERE id = #{id}")
    void updateUnit(@Param("id") Long id, @Param("unitId") Long unitId);

    @Delete("DELETE FROM event_athlete_unit_claim WHERE id = #{id}")
    void delete(Long id);

    @Select("SELECT (" +
            "  (SELECT COUNT(*) FROM signup_intention si " +
            "   INNER JOIN athlete a ON a.id = si.athlete_id " +
            "   WHERE #{includeIntentions} AND si.event_id = #{eventId} AND si.unit_id = #{unitId} " +
            "     AND a.id_card = #{identityKey} AND si.status IN ('pending', 'approved')) + " +
            "  (SELECT COUNT(*) FROM signup s " +
            "   INNER JOIN signup_detail sd ON sd.signup_id = s.id " +
            "   INNER JOIN athlete a ON a.id = sd.athlete_id " +
            "   WHERE s.event_id = #{eventId} AND s.unit_id = #{unitId} " +
            "     AND a.id_card = #{identityKey} AND s.status IN ('pending', 'approved')) + " +
            "  (SELECT COUNT(*) FROM signup s " +
            "   INNER JOIN signup_detail sd ON sd.signup_id = s.id " +
            "   INNER JOIN signup_participant_member spm ON spm.participant_id = sd.participant_id " +
            "   INNER JOIN athlete a ON a.id = spm.athlete_id " +
            "   WHERE s.event_id = #{eventId} AND s.unit_id = #{unitId} " +
            "     AND a.id_card = #{identityKey} AND s.status IN ('pending', 'approved'))" +
            ")")
    int countEffectiveRepresentation(@Param("eventId") Long eventId,
                                     @Param("unitId") Long unitId,
                                     @Param("identityKey") String identityKey,
                                     @Param("includeIntentions") boolean includeIntentions);

    @Select("SELECT represented.unit_id FROM (" +
            "  SELECT si.unit_id FROM signup_intention si " +
            "  INNER JOIN athlete a ON a.id = si.athlete_id " +
            "  WHERE #{includeIntentions} AND si.event_id = #{eventId} AND a.id_card = #{identityKey} " +
            "    AND si.status IN ('pending', 'approved') " +
            "  UNION " +
            "  SELECT s.unit_id FROM signup s " +
            "  INNER JOIN signup_detail sd ON sd.signup_id = s.id " +
            "  INNER JOIN athlete a ON a.id = sd.athlete_id " +
            "  WHERE s.event_id = #{eventId} AND a.id_card = #{identityKey} " +
            "    AND s.status IN ('pending', 'approved') " +
            "  UNION " +
            "  SELECT s.unit_id FROM signup s " +
            "  INNER JOIN signup_detail sd ON sd.signup_id = s.id " +
            "  INNER JOIN signup_participant_member spm ON spm.participant_id = sd.participant_id " +
            "  INNER JOIN athlete a ON a.id = spm.athlete_id " +
            "  WHERE s.event_id = #{eventId} AND a.id_card = #{identityKey} " +
            "    AND s.status IN ('pending', 'approved')" +
            ") represented WHERE represented.unit_id != #{unitId} LIMIT 1")
    Long findOtherEffectiveUnit(@Param("eventId") Long eventId,
                                @Param("unitId") Long unitId,
                                @Param("identityKey") String identityKey,
                                @Param("includeIntentions") boolean includeIntentions);
}
