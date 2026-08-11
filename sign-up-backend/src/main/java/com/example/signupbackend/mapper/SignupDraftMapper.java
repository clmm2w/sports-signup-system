package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SignupDraft;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SignupDraftMapper {

    @Insert("""
            INSERT INTO signup_draft
                (event_id, unit_id, user_id, payload_json, content_hash, created_at, updated_at)
            VALUES
                (#{eventId}, #{unitId}, #{userId}, #{payloadJson}, #{contentHash}, NOW(), NOW())
            ON DUPLICATE KEY UPDATE
                user_id = VALUES(user_id),
                payload_json = IF(content_hash <> VALUES(content_hash), VALUES(payload_json), payload_json),
                updated_at = IF(content_hash <> VALUES(content_hash), NOW(), updated_at),
                content_hash = VALUES(content_hash)
            """)
    int upsert(SignupDraft draft);

    @Select("""
            SELECT *
            FROM signup_draft
            WHERE event_id = #{eventId} AND unit_id = #{unitId}
            LIMIT 1
            """)
    SignupDraft findByEventIdAndUnitId(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Delete("DELETE FROM signup_draft WHERE event_id = #{eventId} AND unit_id = #{unitId}")
    int deleteByEventIdAndUnitId(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Delete("DELETE FROM signup_draft WHERE unit_id = #{unitId}")
    int deleteByUnitId(Long unitId);
}
