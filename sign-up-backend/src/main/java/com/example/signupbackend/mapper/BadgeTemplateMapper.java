package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.BadgeTemplateVersion;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface BadgeTemplateMapper {
    @Select("""
            SELECT v.*, COALESCE(NULLIF(u.nickname, ''), u.username) AS uploader_name
            FROM event_badge_template current_template
            JOIN event_badge_template_version v ON v.id = current_template.current_version_id
            LEFT JOIN user u ON u.id = v.uploaded_by
            WHERE current_template.event_id = #{eventId}
            ORDER BY FIELD(v.role, 'athlete', 'coach', 'leader', 'staff')
            """)
    List<BadgeTemplateVersion> findCurrentByEvent(Long eventId);

    @Select("""
            SELECT v.*, COALESCE(NULLIF(u.nickname, ''), u.username) AS uploader_name
            FROM event_badge_template current_template
            JOIN event_badge_template_version v ON v.id = current_template.current_version_id
            LEFT JOIN user u ON u.id = v.uploaded_by
            WHERE current_template.event_id = #{eventId} AND current_template.role = #{role}
            LIMIT 1
            """)
    BadgeTemplateVersion findCurrent(@Param("eventId") Long eventId, @Param("role") String role);

    @Select("SELECT COALESCE(MAX(version), 0) FROM event_badge_template_version WHERE event_id = #{eventId} AND role = #{role}")
    int findMaxVersion(@Param("eventId") Long eventId, @Param("role") String role);

    @Insert("""
            INSERT INTO event_badge_template_version
              (event_id, role, version, object_key, original_file_name, file_size, source_width, source_height,
               content_sha256, uploaded_by, uploaded_at)
            VALUES
              (#{eventId}, #{role}, #{version}, #{objectKey}, #{originalFileName}, #{fileSize}, #{sourceWidth},
               #{sourceHeight}, #{contentSha256}, #{uploadedBy}, NOW())
            """)
    @org.apache.ibatis.annotations.Options(useGeneratedKeys = true, keyProperty = "id")
    void insertVersion(BadgeTemplateVersion version);

    @Insert("""
            INSERT INTO event_badge_template (event_id, role, current_version_id, updated_at)
            VALUES (#{eventId}, #{role}, #{versionId}, NOW())
            ON DUPLICATE KEY UPDATE current_version_id = VALUES(current_version_id), updated_at = NOW()
            """)
    void switchCurrent(@Param("eventId") Long eventId,
                       @Param("role") String role,
                       @Param("versionId") Long versionId);

    @Delete("DELETE FROM event_badge_template WHERE event_id = #{eventId}")
    int retireEvent(Long eventId);

    @Select("""
            SELECT v.*
            FROM event_badge_template_version v
            LEFT JOIN event_badge_template current_template ON current_template.current_version_id = v.id
            WHERE current_template.current_version_id IS NULL
              AND NOT EXISTS (
                SELECT 1
                FROM badge_export_task_template task_template
                JOIN badge_export_task task ON task.id = task_template.task_id
                WHERE task_template.template_version_id = v.id
                  AND task.status IN ('queued', 'running')
              )
            ORDER BY v.id
            LIMIT #{limit}
            """)
    List<BadgeTemplateVersion> findUnusedVersions(int limit);

    @Delete("DELETE FROM badge_export_task_template WHERE template_version_id = #{versionId}")
    int deleteTaskReferences(Long versionId);

    @Delete("DELETE FROM event_badge_template_version WHERE id = #{id}")
    int deleteVersion(Long id);
}
