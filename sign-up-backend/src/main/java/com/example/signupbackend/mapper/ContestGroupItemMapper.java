package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.ContestGroupItem;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface ContestGroupItemMapper {
    @Select("<script>" +
            "SELECT cgi.*, cg.event_id, cg.contest_id FROM contest_group_item cgi " +
            "INNER JOIN contest_group cg ON cg.id = cgi.contest_group_id WHERE 1=1" +
            "<if test='eventId != null'> AND cg.event_id = #{eventId}</if>" +
            "<if test='contestGroupId != null'> AND cgi.contest_group_id = #{contestGroupId}</if>" +
            "<if test='signupType != null and signupType != \"\"'> AND cgi.signup_type = #{signupType}</if>" +
            " ORDER BY cg.contest_id, cgi.contest_group_id, cgi.signup_type, cgi.gender_scope, cgi.item_name" +
            "</script>")
    List<ContestGroupItem> findByConditions(@Param("eventId") Long eventId,
                                            @Param("contestGroupId") Long contestGroupId,
                                            @Param("signupType") String signupType);

    @Select("<script>SELECT cgi.*, cg.event_id, cg.contest_id FROM contest_group_item cgi " +
            "INNER JOIN contest_group cg ON cg.id = cgi.contest_group_id " +
            "WHERE cgi.contest_group_id IN " +
            "<foreach collection='contestGroupIds' item='contestGroupId' open='(' separator=',' close=')'>#{contestGroupId}</foreach> " +
            "ORDER BY cgi.contest_group_id, cgi.signup_type, cgi.gender_scope, cgi.item_name</script>")
    List<ContestGroupItem> findByContestGroupIds(@Param("contestGroupIds") List<Long> contestGroupIds);

    @Insert("""
            INSERT INTO contest_group_item (contest_group_id, signup_type, gender_scope, item_name,
                                            min_members, max_members, min_male, max_male, min_female, max_female,
                                            max_athletes_per_unit, created_at, updated_at)
            VALUES (#{contestGroupId}, #{signupType}, #{genderScope}, #{itemName},
                    #{minMembers}, #{maxMembers}, #{minMale}, #{maxMale}, #{minFemale}, #{maxFemale},
                    #{maxAthletesPerUnit}, NOW(), NOW())
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(ContestGroupItem item);

    @Delete("DELETE FROM contest_group_item WHERE contest_group_id = #{contestGroupId}")
    void deleteByContestGroupId(Long contestGroupId);
}
