package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.AthleteEventNumber;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface AthleteEventNumberMapper {

    @Select("SELECT * FROM athlete_event_number WHERE athlete_id = #{athleteId} AND event_id = #{eventId}")
    AthleteEventNumber findByAthleteAndEvent(@Param("athleteId") Long athleteId, @Param("eventId") Long eventId);

    @Select("SELECT * FROM athlete_event_number WHERE event_id = #{eventId} ORDER BY athlete_number")
    List<AthleteEventNumber> findByEventId(Long eventId);

    @Select("SELECT MAX(CAST(athlete_number AS UNSIGNED)) FROM athlete_event_number WHERE event_id = #{eventId}")
    Integer findMaxNumberByEventId(Long eventId);

    @Select("SELECT aen.* FROM athlete_event_number aen " +
            "INNER JOIN signup_detail sd ON aen.athlete_id = sd.athlete_id " +
            "WHERE sd.signup_id = #{signupId}")
    List<AthleteEventNumber> findBySignupId(Long signupId);

    @Insert("INSERT INTO athlete_event_number (athlete_id, event_id, athlete_number, created_at, updated_at) " +
            "VALUES (#{athleteId}, #{eventId}, #{athleteNumber}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(AthleteEventNumber athleteEventNumber);

    @Insert("INSERT IGNORE INTO athlete_event_number (athlete_id, event_id, athlete_number, created_at, updated_at) " +
            "VALUES (#{athleteId}, #{eventId}, #{athleteNumber}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insertIgnore(AthleteEventNumber athleteEventNumber);

    @Update("UPDATE athlete_event_number SET athlete_number = #{athleteNumber}, updated_at = NOW() WHERE id = #{id}")
    void update(AthleteEventNumber athleteEventNumber);

    @Delete("DELETE FROM athlete_event_number WHERE id = #{id}")
    void delete(Long id);

    @Delete("DELETE FROM athlete_event_number WHERE event_id = #{eventId}")
    void deleteByEventId(Long eventId);

    @Delete("DELETE FROM athlete_event_number WHERE athlete_id = #{athleteId} AND event_id = #{eventId}")
    void deleteByAthleteAndEvent(@Param("athleteId") Long athleteId, @Param("eventId") Long eventId);
}
