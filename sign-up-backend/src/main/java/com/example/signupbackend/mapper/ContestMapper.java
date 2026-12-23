package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.Contest;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;

import java.util.List;

@Mapper
public interface ContestMapper {
    @Select("SELECT * FROM contest WHERE event_id = #{eventId} ORDER BY project_code IS NULL, project_code, created_at")
    List<Contest> findByEventId(Long eventId);

    @Select("SELECT * FROM contest WHERE id = #{id}")
    Contest findById(Long id);

    @Select("SELECT * FROM contest WHERE id = #{id} FOR UPDATE")
    Contest findByIdForUpdate(Long id);

    @Select("<script>SELECT * FROM contest WHERE id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Contest> findByIds(@Param("ids") List<Long> ids);

    @Select("SELECT COUNT(*) FROM contest WHERE event_id = #{eventId} AND project_code = #{projectCode}")
    int countByEventIdAndProjectCode(@Param("eventId") Long eventId, @Param("projectCode") Integer projectCode);

    @Select("SELECT COUNT(*) FROM contest WHERE event_id = #{eventId} AND project_code = #{projectCode} AND id <> #{id}")
    int countByEventIdAndProjectCodeExceptId(@Param("eventId") Long eventId,
                                             @Param("projectCode") Integer projectCode,
                                             @Param("id") Long id);

    @Select("SELECT COUNT(*) FROM contest WHERE event_id = #{eventId} AND name = #{name}")
    int countByEventIdAndName(@Param("eventId") Long eventId, @Param("name") String name);

    @Select("SELECT COUNT(*) FROM contest WHERE event_id = #{eventId} AND name = #{name} AND id <> #{id}")
    int countByEventIdAndNameExceptId(@Param("eventId") Long eventId,
                                      @Param("name") String name,
                                      @Param("id") Long id);

    @Select("SELECT * FROM contest")
    List<Contest> findAll();

    @Select("<script>" +
            "SELECT * FROM contest WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND name LIKE CONCAT('%', #{keyword}, '%')</if>" +
            " ORDER BY project_code IS NULL, project_code, created_at DESC" +
            "</script>")
    List<Contest> findByConditions(@Param("eventId") Long eventId, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT * FROM contest WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND name LIKE CONCAT('%', #{keyword}, '%')</if>" +
            " ORDER BY project_code IS NULL, project_code, created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<Contest> findByConditionsWithPage(@Param("eventId") Long eventId, @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM contest WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND name LIKE CONCAT('%', #{keyword}, '%')</if>" +
            "</script>")
    int countByConditions(@Param("eventId") Long eventId, @Param("keyword") String keyword);

    @Insert("INSERT INTO contest (event_id, project_code, name, age_policy, max_athletes_per_unit, max_athletes_per_delegation, exclusive_group, allow_multiple_items, deduplicate_by_member, created_at, updated_at) VALUES (#{eventId}, #{projectCode}, #{name}, #{agePolicy}, #{maxAthletesPerUnit}, #{maxAthletesPerDelegation}, #{exclusiveGroup}, #{allowMultipleItems}, #{deduplicateByMember}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(Contest contest);

    @Update("UPDATE contest SET event_id = #{eventId}, project_code = #{projectCode}, name = #{name}, age_policy = #{agePolicy}, max_athletes_per_unit = #{maxAthletesPerUnit}, max_athletes_per_delegation = #{maxAthletesPerDelegation}, exclusive_group = #{exclusiveGroup}, allow_multiple_items = #{allowMultipleItems}, deduplicate_by_member = #{deduplicateByMember}, updated_at = NOW() WHERE id = #{id}")
    void update(Contest contest);

    @Delete("DELETE FROM contest WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM contest WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
}
