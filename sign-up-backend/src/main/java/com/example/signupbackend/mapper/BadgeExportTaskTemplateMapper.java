package com.example.signupbackend.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BadgeExportTaskTemplateMapper {
    @Insert("""
            INSERT IGNORE INTO badge_export_task_template (task_id, template_version_id, created_at)
            VALUES (#{taskId}, #{templateVersionId}, NOW())
            """)
    void insert(@Param("taskId") String taskId, @Param("templateVersionId") Long templateVersionId);

    @Delete("""
            DELETE task_template
            FROM badge_export_task_template task_template
            LEFT JOIN badge_export_task task ON task.id = task_template.task_id
            WHERE task.id IS NULL
               OR (task.status IN ('failed', 'expired', 'succeeded') AND task.updated_at < DATE_SUB(NOW(), INTERVAL 30 DAY))
            """)
    int deleteOldReferences();
}
