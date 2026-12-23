package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.Signup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;

import java.util.List;

@Mapper
public interface SignupMapper {
    @Insert("INSERT INTO signup (event_id, unit_id, user_id, status, created_at, updated_at) VALUES (#{eventId}, #{unitId}, #{userId}, #{status}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(Signup signup);

    @Update("UPDATE signup SET status = #{status}, revision = revision + 1, updated_at = NOW() WHERE id = #{id}")
    void update(Signup signup);

    @Update("UPDATE signup SET status = #{status}, revision = revision + 1, updated_at = NOW() WHERE id = #{id}")
    void updateStatus(@Param("id") Long id, @Param("status") String status);

    @Update("UPDATE signup SET revision = revision + 1, updated_at = NOW() WHERE id = #{id}")
    void bumpRevision(Long id);

    @Update("""
            UPDATE signup SET status = 'pending', reject_reason = NULL, audited_by = NULL, audited_at = NULL,
                revision = revision + 1, revision_required = revision_required OR #{amendment}, updated_at = NOW()
            WHERE id = #{id}
            """)
    void resetForSubmission(@Param("id") Long id, @Param("amendment") boolean amendment);

    @Update("UPDATE signup SET status = #{status}, " +
            "reject_reason = CASE WHEN #{status} = 'approved' THEN NULL ELSE #{rejectReason} END, " +
            "audited_by = #{auditedBy}, audited_at = NOW(), revision = revision + 1, updated_at = NOW() WHERE id = #{id}")
    void updateAuditStatus(@Param("id") Long id,
                           @Param("status") String status,
                           @Param("rejectReason") String rejectReason,
                           @Param("auditedBy") Long auditedBy);

    @Select("SELECT * FROM signup WHERE id = #{id}")
    Signup findById(Long id);

    @Select("SELECT * FROM signup WHERE id = #{id} FOR UPDATE")
    Signup findByIdForUpdate(Long id);

    @Select("<script>SELECT * FROM signup WHERE id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Signup> findByIds(@Param("ids") List<Long> ids);

    @Select("<script>SELECT * FROM signup WHERE id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "ORDER BY event_id, unit_id, id FOR UPDATE</script>")
    List<Signup> findByIdsForUpdate(@Param("ids") List<Long> ids);

    @Select("SELECT * FROM signup WHERE event_id = #{eventId}")
    List<Signup> findByEventId(Long eventId);

    @Select("SELECT * FROM signup WHERE event_id = #{eventId} AND unit_id = #{unitId} ORDER BY id DESC LIMIT 1")
    Signup findByEventIdAndUnitId(@Param("eventId") Long eventId, @Param("unitId") Long unitId);

    @Select("SELECT * FROM signup WHERE unit_id = #{unitId}")
    List<Signup> findByUnitId(Long unitId);

    @Select("SELECT COUNT(*) FROM signup WHERE unit_id = #{unitId}")
    int countByUnitId(Long unitId);

    @Select("SELECT * FROM signup WHERE user_id = #{userId}")
    List<Signup> findByUserId(Long userId);

    @Select("SELECT * FROM signup")
    List<Signup> findAll();

    @Select("<script>" +
            "SELECT * FROM signup WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='status != null and status != \"\"'> AND status = #{status}</if>" +
            " ORDER BY created_at DESC" +
            "</script>")
    List<Signup> findByConditions(@Param("eventId") Long eventId, @Param("unitId") Long unitId, @Param("status") String status);

    @Select("<script>" +
            "SELECT * FROM signup WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='status != null and status != \"\"'> AND status = #{status}</if>" +
            " ORDER BY created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<Signup> findByConditionsWithPage(@Param("eventId") Long eventId, @Param("unitId") Long unitId, @Param("status") String status, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM signup WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='status != null and status != \"\"'> AND status = #{status}</if>" +
            "</script>")
    int countByConditions(@Param("eventId") Long eventId, @Param("unitId") Long unitId, @Param("status") String status);

    @Select("SELECT s.* FROM signup s INNER JOIN event e ON s.event_id = e.id WHERE e.organizer_id = #{organizerId} OR e.creator_id = #{organizerId} ORDER BY s.created_at DESC")
    List<Signup> findByEventOrganizerId(Long organizerId);

    String SCOPED_WHERE = " FROM signup s WHERE 1=1"
            + "<if test='eventId != null'> AND s.event_id = #{eventId}</if>"
            + "<if test='unitId != null'> AND s.unit_id = #{unitId}</if>"
            + "<if test='status != null and status != \"\"'> AND s.status = #{status}</if>"
            + "<if test='organizerId != null'> AND EXISTS (SELECT 1 FROM event e WHERE e.id = s.event_id"
            + " AND (e.organizer_id = #{organizerId} OR e.creator_id = #{organizerId}))</if>";

    @Select("<script>SELECT s.*" + SCOPED_WHERE + " ORDER BY s.created_at DESC, s.id DESC LIMIT #{offset}, #{limit}</script>")
    List<Signup> findScopedPage(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                                @Param("status") String status, @Param("organizerId") Long organizerId,
                                @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*)" + SCOPED_WHERE + "</script>")
    int countScoped(@Param("eventId") Long eventId, @Param("unitId") Long unitId,
                    @Param("status") String status, @Param("organizerId") Long organizerId);

    @Delete("DELETE FROM signup WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM signup WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);

    @Update("<script>UPDATE signup SET status = #{status}, revision = revision + 1, updated_at = NOW() WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void updateStatusBatch(@Param("ids") List<Long> ids, @Param("status") String status);

    @Update("<script>UPDATE signup SET status = #{status}, " +
            "reject_reason = CASE WHEN #{status} = 'approved' THEN NULL ELSE #{rejectReason} END, " +
            "audited_by = #{auditedBy}, audited_at = NOW(), revision = revision + 1, updated_at = NOW() WHERE id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void updateAuditStatusBatch(@Param("ids") List<Long> ids,
                                @Param("status") String status,
                                @Param("rejectReason") String rejectReason,
                                @Param("auditedBy") Long auditedBy);
    
    @Delete("DELETE FROM signup WHERE unit_id = #{unitId}")
    void deleteByUnitId(Long unitId);
}
