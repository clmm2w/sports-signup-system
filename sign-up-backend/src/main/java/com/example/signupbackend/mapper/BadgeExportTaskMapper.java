package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.BadgeExportTask;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface BadgeExportTaskMapper {
    @Insert("INSERT INTO badge_export_task (id, event_id, creator_user_id, request_json, snapshot_json, content_hash, active_key, status, stage, progress, total_badges, completed_badges, skipped_photo_count, file_name, created_at, updated_at) " +
            "VALUES (#{id}, #{eventId}, #{creatorUserId}, #{requestJson}, #{snapshotJson}, #{contentHash}, #{activeKey}, #{status}, #{stage}, #{progress}, #{totalBadges}, #{completedBadges}, #{skippedPhotoCount}, #{fileName}, NOW(), NOW())")
    void insert(BadgeExportTask task);

    @Select("SELECT * FROM badge_export_task WHERE id = #{id}")
    BadgeExportTask findById(String id);

    @Select("SELECT * FROM badge_export_task WHERE active_key = #{activeKey} AND status IN ('queued', 'running') LIMIT 1")
    BadgeExportTask findActive(String activeKey);

    @Select("SELECT * FROM badge_export_task WHERE creator_user_id = #{creatorUserId} AND event_id = #{eventId} AND content_hash = #{contentHash} AND status = 'succeeded' AND expires_at > NOW() ORDER BY completed_at DESC LIMIT 1")
    BadgeExportTask findReusable(@Param("creatorUserId") Long creatorUserId,
                                 @Param("eventId") Long eventId,
                                 @Param("contentHash") String contentHash);

    @Select("SELECT * FROM badge_export_task WHERE creator_user_id = #{creatorUserId} AND event_id = #{eventId} ORDER BY created_at DESC LIMIT #{limit}")
    List<BadgeExportTask> findRecent(@Param("creatorUserId") Long creatorUserId,
                                     @Param("eventId") Long eventId,
                                     @Param("limit") int limit);

    @Select("SELECT * FROM badge_export_task WHERE status = 'queued' ORDER BY created_at LIMIT #{limit}")
    List<BadgeExportTask> findQueued(int limit);

    @Select("SELECT * FROM badge_export_task WHERE status = 'succeeded' AND expires_at IS NOT NULL AND expires_at <= NOW() ORDER BY expires_at LIMIT #{limit}")
    List<BadgeExportTask> findExpired(int limit);

    @Update("UPDATE badge_export_task SET status = 'running', stage = 'preparing', progress = 2, started_at = NOW(), updated_at = NOW() WHERE id = #{id} AND status = 'queued'")
    int markRunning(String id);

    @Update("UPDATE badge_export_task SET stage = #{stage}, progress = #{progress}, completed_badges = #{completedBadges}, skipped_photo_count = #{skippedPhotoCount}, updated_at = NOW() WHERE id = #{id} AND status = 'running'")
    int updateProgress(@Param("id") String id,
                       @Param("stage") String stage,
                       @Param("progress") int progress,
                       @Param("completedBadges") int completedBadges,
                       @Param("skippedPhotoCount") int skippedPhotoCount);

    @Update("UPDATE badge_export_task SET status = 'succeeded', stage = 'completed', progress = 100, completed_badges = total_badges, skipped_photo_count = #{skippedPhotoCount}, object_key = #{objectKey}, file_size = #{fileSize}, expires_at = #{expiresAt}, completed_at = NOW(), active_key = NULL, error_message = NULL, updated_at = NOW() WHERE id = #{id}")
    int markSucceeded(@Param("id") String id,
                      @Param("objectKey") String objectKey,
                      @Param("fileSize") long fileSize,
                      @Param("expiresAt") java.time.LocalDateTime expiresAt,
                      @Param("skippedPhotoCount") int skippedPhotoCount);

    @Update("UPDATE badge_export_task SET status = 'failed', stage = 'failed', active_key = NULL, error_message = #{errorMessage}, completed_at = NOW(), updated_at = NOW() WHERE id = #{id}")
    int markFailed(@Param("id") String id, @Param("errorMessage") String errorMessage);

    @Update("UPDATE badge_export_task SET status = 'queued', stage = 'queued', progress = 0, started_at = NULL, updated_at = NOW() WHERE status = 'running'")
    int requeueRunning();

    @Update("UPDATE badge_export_task SET status = 'expired', stage = 'expired', active_key = NULL, object_key = NULL, updated_at = NOW() WHERE id = #{id} AND status = 'succeeded'")
    int markExpired(String id);

    @Delete("DELETE FROM badge_export_task WHERE status IN ('failed', 'expired') AND updated_at < DATE_SUB(NOW(), INTERVAL 30 DAY)")
    int deleteOld();
}
