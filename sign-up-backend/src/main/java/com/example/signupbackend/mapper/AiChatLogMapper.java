package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.AiChatLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface AiChatLogMapper {
    @Insert("INSERT INTO ai_chat_log (conversation_id, user_id, user_role, unit_id, event_id, current_path, " +
            "question, answer, answer_source, knowledge_matched, prompt_tokens, completion_tokens, total_tokens, " +
            "duration_ms, error_code, created_at) VALUES (#{conversationId}, #{userId}, #{userRole}, #{unitId}, " +
            "#{eventId}, #{currentPath}, #{question}, #{answer}, #{answerSource}, #{knowledgeMatched}, " +
            "#{promptTokens}, #{completionTokens}, #{totalTokens}, #{durationMs}, #{errorCode}, NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(AiChatLog log);

    @Select("SELECT * FROM ai_chat_log WHERE id = #{id}")
    AiChatLog findById(Long id);

    @Update("UPDATE ai_chat_log SET feedback_resolved = #{resolved} WHERE id = #{id}")
    void updateFeedback(@Param("id") Long id, @Param("resolved") Boolean resolved);

    @Select("SELECT COUNT(*) AS totalQuestions, " +
            "SUM(CASE WHEN created_at >= CURDATE() THEN 1 ELSE 0 END) AS todayQuestions, " +
            "SUM(CASE WHEN answer_source = 'kimi' THEN 1 ELSE 0 END) AS aiAnswers, " +
            "SUM(CASE WHEN answer_source = 'knowledge' THEN 1 ELSE 0 END) AS knowledgeAnswers, " +
            "SUM(CASE WHEN answer_source = 'fallback' THEN 1 ELSE 0 END) AS fallbackAnswers, " +
            "SUM(CASE WHEN feedback_resolved = 1 THEN 1 ELSE 0 END) AS resolvedFeedback, " +
            "SUM(CASE WHEN feedback_resolved = 0 OR " +
            "(feedback_resolved IS NULL AND (knowledge_matched = 0 OR answer_source = 'fallback')) THEN 1 ELSE 0 END) AS unresolvedQuestions, " +
            "COALESCE(SUM(total_tokens), 0) AS totalTokens FROM ai_chat_log")
    Map<String, Object> getStats();

    @Select("SELECT question, COUNT(*) AS askCount, MAX(created_at) AS lastAskedAt " +
            "FROM ai_chat_log WHERE feedback_resolved = 0 OR " +
            "(feedback_resolved IS NULL AND (knowledge_matched = 0 OR answer_source = 'fallback')) " +
            "GROUP BY question ORDER BY askCount DESC, lastAskedAt DESC LIMIT #{limit}")
    List<Map<String, Object>> findTopUnresolved(int limit);

    @Select("SELECT * FROM ai_chat_log ORDER BY created_at DESC LIMIT #{limit}")
    List<AiChatLog> findRecent(int limit);
}
