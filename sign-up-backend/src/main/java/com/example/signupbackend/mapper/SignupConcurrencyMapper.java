package com.example.signupbackend.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SignupConcurrencyMapper {
    // The insert/update itself obtains the exclusive pair lock until the caller commits.
    // No FK to event/unit: the gate must not introduce parent-row lock upgrades.
    @Insert("INSERT INTO signup_unit_lock (event_id, unit_id) VALUES (#{eventId}, #{unitId}) "
            + "ON DUPLICATE KEY UPDATE unit_id = VALUES(unit_id)")
    void lockUnit(@Param("eventId") Long eventId, @Param("unitId") Long unitId);
}
