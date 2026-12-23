package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.ContestGroup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;

import java.util.List;

@Mapper
public interface ContestGroupMapper {
    @Select("SELECT * FROM contest_group WHERE contest_id = #{contestId}")
    List<ContestGroup> findByContestId(Long contestId);

    @Select("SELECT * FROM contest_group WHERE event_id = #{eventId}")
    List<ContestGroup> findByEventId(Long eventId);

    @Select("SELECT * FROM contest_group WHERE id = #{id}")
    ContestGroup findById(Long id);

    @Select("<script>SELECT * FROM contest_group WHERE id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<ContestGroup> findByIds(@Param("ids") List<Long> ids);

    @Select("SELECT * FROM contest_group")
    List<ContestGroup> findAll();

    @Select("<script>" +
            "SELECT * FROM contest_group WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='contestId != null'> AND contest_id = #{contestId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR years LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            "</script>")
    List<ContestGroup> findByConditions(@Param("eventId") Long eventId, @Param("contestId") Long contestId, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT * FROM contest_group WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='contestId != null'> AND contest_id = #{contestId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR years LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<ContestGroup> findByConditionsWithPage(@Param("eventId") Long eventId, @Param("contestId") Long contestId, @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM contest_group WHERE 1=1" +
            "<if test='eventId != null'> AND event_id = #{eventId}</if>" +
            "<if test='contestId != null'> AND contest_id = #{contestId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR years LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            "</script>")
    int countByConditions(@Param("eventId") Long eventId, @Param("contestId") Long contestId, @Param("keyword") String keyword);

    @Insert("""
            INSERT INTO contest_group (contest_id, event_id, name, years, male_items, female_items,
                                       max_male_teams_per_unit, max_female_teams_per_unit, created_at, updated_at)
            VALUES (#{contestId}, #{eventId}, #{name}, #{years}, #{maleItems}, #{femaleItems},
                    #{maxMaleTeamsPerUnit}, #{maxFemaleTeamsPerUnit}, NOW(), NOW())
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(ContestGroup contestGroup);

    @Update("""
            UPDATE contest_group
            SET contest_id = #{contestId}, event_id = #{eventId}, name = #{name}, years = #{years},
                male_items = #{maleItems}, female_items = #{femaleItems},
                max_male_teams_per_unit = #{maxMaleTeamsPerUnit},
                max_female_teams_per_unit = #{maxFemaleTeamsPerUnit}, updated_at = NOW()
            WHERE id = #{id}
            """)
    void update(ContestGroup contestGroup);

    @Delete("DELETE FROM contest_group WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM contest_group WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);

    @Delete("DELETE FROM contest_group WHERE contest_id = #{contestId}")
    void deleteByContestId(Long contestId);
}
