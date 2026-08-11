package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.AiKnowledge;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface AiKnowledgeMapper {
    @Select("SELECT * FROM ai_knowledge WHERE enabled = 1 ORDER BY category, id")
    List<AiKnowledge> findEnabled();

    @Select("SELECT * FROM ai_knowledge ORDER BY updated_at DESC, id DESC")
    List<AiKnowledge> findAll();

    @Select("SELECT * FROM ai_knowledge WHERE id = #{id}")
    AiKnowledge findById(Long id);

    @Insert("INSERT INTO ai_knowledge (source_key, category, title, keywords, content, roles, action_label, " +
            "action_route, action_query_json, enabled, created_at, updated_at) VALUES " +
            "(#{sourceKey}, #{category}, #{title}, #{keywords}, #{content}, #{roles}, #{actionLabel}, " +
            "#{actionRoute}, #{actionQueryJson}, #{enabled}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(AiKnowledge knowledge);

    @Update("UPDATE ai_knowledge SET category = #{category}, title = #{title}, keywords = #{keywords}, " +
            "content = #{content}, roles = #{roles}, action_label = #{actionLabel}, action_route = #{actionRoute}, " +
            "action_query_json = #{actionQueryJson}, enabled = #{enabled}, updated_at = NOW() WHERE id = #{id}")
    void update(AiKnowledge knowledge);

    @Delete("DELETE FROM ai_knowledge WHERE id = #{id}")
    void delete(Long id);
}
