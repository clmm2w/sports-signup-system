package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.Event;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;

import java.util.List;

@Mapper
public interface EventMapper {
    @Select("SELECT e.*, COALESCE(NULLIF(u.nickname, ''), u.username) AS creatorName, COALESCE(NULLIF(o.nickname, ''), o.username) AS organizerNickname FROM event e LEFT JOIN user u ON e.creator_id = u.id LEFT JOIN user o ON e.organizer_id = o.id ORDER BY e.date DESC")
    List<Event> findAll();

    @Select("""
            SELECT id FROM event WHERE audit_status='approved'
                OR organizer_id=#{manager} OR creator_id=#{manager}
            """)
    List<Long> findPublishedOrManagedIds(@Param("manager") Long manager);

    @Select("SELECT e.*, COALESCE(NULLIF(u.nickname, ''), u.username) AS creatorName, NULLIF(TRIM(o.nickname), '') AS organizerNickname FROM event e LEFT JOIN user u ON e.creator_id = u.id LEFT JOIN user o ON e.organizer_id = o.id WHERE e.id = #{id}")
    Event findById(Long id);

    @Select("SELECT * FROM event WHERE id = #{id} FOR UPDATE")
    Event findByIdForUpdate(Long id);

    // Registration readers may run concurrently; event/rule writers still use FOR UPDATE.
    @Select("SELECT * FROM event WHERE id = #{id} FOR SHARE")
    Event findByIdForShare(Long id);

    @Select("SELECT e.*, COALESCE(NULLIF(u.nickname, ''), u.username) AS creatorName, NULLIF(TRIM(o.nickname), '') AS organizerNickname FROM event e LEFT JOIN user u ON e.creator_id = u.id LEFT JOIN user o ON e.organizer_id = o.id WHERE e.audit_status = 'approved' ORDER BY e.date DESC")
    List<Event> findApproved();

    @Select("<script>" +
            "SELECT e.*, COALESCE(NULLIF(u.nickname, ''), u.username) AS creatorName, COALESCE(NULLIF(o.nickname, ''), o.username) AS organizerNickname FROM event e LEFT JOIN user u ON e.creator_id = u.id LEFT JOIN user o ON e.organizer_id = o.id WHERE 1=1" +
            "<if test='status != null and status != \"\"'> AND e.status = #{status}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (e.name LIKE CONCAT('%', #{keyword}, '%') OR o.nickname LIKE CONCAT('%', #{keyword}, '%') OR e.location LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY e.date DESC" +
            "</script>")
    List<Event> findByConditions(@Param("status") String status, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT e.*, COALESCE(NULLIF(u.nickname, ''), u.username) AS creatorName, COALESCE(NULLIF(o.nickname, ''), o.username) AS organizerNickname FROM event e LEFT JOIN user u ON e.creator_id = u.id LEFT JOIN user o ON e.organizer_id = o.id WHERE 1=1" +
            "<if test='status != null and status != \"\"'> AND e.status = #{status}</if>" +
            "<if test='auditStatus != null and auditStatus != \"\"'> AND e.audit_status = #{auditStatus}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (e.name LIKE CONCAT('%', #{keyword}, '%') OR o.nickname LIKE CONCAT('%', #{keyword}, '%') OR e.location LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY e.date DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<Event> findByConditionsWithPage(@Param("status") String status, @Param("auditStatus") String auditStatus, @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM event e LEFT JOIN user o ON e.organizer_id = o.id WHERE 1=1" +
            "<if test='status != null and status != \"\"'> AND e.status = #{status}</if>" +
            "<if test='auditStatus != null and auditStatus != \"\"'> AND e.audit_status = #{auditStatus}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (e.name LIKE CONCAT('%', #{keyword}, '%') OR o.nickname LIKE CONCAT('%', #{keyword}, '%') OR e.location LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            "</script>")
    int countByConditions(@Param("status") String status, @Param("auditStatus") String auditStatus, @Param("keyword") String keyword);

    @Select("SELECT e.*, COALESCE(NULLIF(u.nickname, ''), u.username) AS creatorName, COALESCE(NULLIF(o.nickname, ''), o.username) AS organizerNickname FROM event e LEFT JOIN user u ON e.creator_id = u.id LEFT JOIN user o ON e.organizer_id = o.id WHERE e.creator_id = #{creatorId} ORDER BY e.date DESC")
    List<Event> findByCreatorId(Long creatorId);

    @Select("SELECT e.*, COALESCE(NULLIF(u.nickname, ''), u.username) AS creatorName, COALESCE(NULLIF(o.nickname, ''), o.username) AS organizerNickname FROM event e LEFT JOIN user u ON e.creator_id = u.id LEFT JOIN user o ON e.organizer_id = o.id WHERE e.organizer_id = #{organizerId} ORDER BY e.date DESC")
    List<Event> findByOrganizerId(Long organizerId);

    @Insert("INSERT INTO event (team_scoring, registration_mode, name, date, location, status, audit_status, host, organizer_id, signup_start, signup_end, game_start, game_end, contact, cover_url, creator_id, created_at, updated_at) VALUES ('[]', COALESCE(#{registrationMode}, 'STANDARD'), #{name}, #{date}, #{location}, #{status}, 'pending', #{host}, #{organizerId}, #{signupStart}, #{signupEnd}, #{gameStart}, #{gameEnd}, #{contact}, #{coverUrl}, #{creatorId}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(Event event);

    @Select("SELECT team_scoring FROM event WHERE id = #{id}")
    String getTeamScoring(Long id);

    @Update("UPDATE event SET team_scoring = #{rules} WHERE id = #{id}")
    void saveTeamScoring(@Param("id") Long id, @Param("rules") String rules);

    @Update("UPDATE event SET registration_mode = COALESCE(#{registrationMode}, registration_mode), name = #{name}, date = #{date}, location = #{location}, status = #{status}, audit_status = #{auditStatus}, host = #{host}, organizer_id = #{organizerId}, signup_start = #{signupStart}, signup_end = #{signupEnd}, game_start = #{gameStart}, game_end = #{gameEnd}, contact = #{contact}, cover_url = #{coverUrl}, updated_at = NOW() WHERE id = #{id}")
    void update(Event event);

    @Update("UPDATE event SET status = #{status}, updated_at = NOW() WHERE id = #{id}")
    void updateStatus(@Param("id") Long id, @Param("status") String status);

    @Update("UPDATE event SET audit_status = #{auditStatus}, " +
            "reject_reason = CASE WHEN #{auditStatus} = 'approved' THEN NULL ELSE #{rejectReason} END, " +
            "audited_by = #{auditedBy}, audited_at = NOW(), updated_at = NOW() WHERE id = #{id}")
    void updateAuditStatus(@Param("id") Long id,
                           @Param("auditStatus") String auditStatus,
                           @Param("rejectReason") String rejectReason,
                           @Param("auditedBy") Long auditedBy);

    @Update("UPDATE event SET order_book_path = #{orderBookPath}, updated_at = NOW() WHERE id = #{id}")
    void updateOrderBookPath(@Param("id") Long id, @Param("orderBookPath") String orderBookPath);

    @Update("UPDATE event SET regulation_object_key = #{objectKey}, regulation_file_name = #{fileName}, " +
            "regulation_file_size = #{fileSize}, regulation_uploaded_at = NOW(), updated_at = NOW() WHERE id = #{id}")
    void updateRegulation(@Param("id") Long id,
                          @Param("objectKey") String objectKey,
                          @Param("fileName") String fileName,
                          @Param("fileSize") Long fileSize);

    @Update("UPDATE event SET regulation_object_key = NULL, regulation_file_name = NULL, " +
            "regulation_file_size = NULL, regulation_uploaded_at = NULL, updated_at = NOW() WHERE id = #{id}")
    void clearRegulation(Long id);

    @Delete("DELETE FROM event WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM event WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
}
