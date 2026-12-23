package com.example.signupbackend.mapper;

import org.apache.ibatis.annotations.*;

@Mapper
public interface BuilderRegulationMapper {
    @Insert("""
        INSERT INTO ai_event_regulation (event_id, object_key, contents)
        SELECT #{eventId}, #{key}, source_file FROM ai_event_draft
        WHERE id=#{draft} AND owner_id=#{owner} AND source_file IS NOT NULL
        """)
    int attach(long eventId, String key, String draft, long owner);

    // A bare byte[] mapper return type is interpreted by MyBatis as a list of byte rows.
    record FileRow(byte[] contents) {}

    @Select("SELECT contents FROM ai_event_regulation WHERE object_key=#{key}")
    FileRow file(String key);

    default byte[] read(String key) {
        FileRow row = file(key);
        return row == null ? null : row.contents();
    }

    @Delete("DELETE FROM ai_event_regulation WHERE object_key=#{key}")
    void remove(String key);
}
