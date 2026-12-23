package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.EventStaffMember;
import com.example.signupbackend.entity.EventStaffRole;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface EventStaffMapper {
    @Select("SELECT id, name FROM event_staff_role WHERE event_id = #{eventId} ORDER BY id")
    List<EventStaffRole> findRoles(Long eventId);

    @Select("SELECT id, name FROM event_staff_role WHERE event_id = #{eventId} AND id = #{id}")
    EventStaffRole findRole(@Param("eventId") Long eventId, @Param("id") Long id);

    @Insert("INSERT INTO event_staff_role (event_id, name) VALUES (#{eventId}, #{role.name})")
    @Options(useGeneratedKeys = true, keyProperty = "role.id")
    void insertRole(@Param("eventId") Long eventId, @Param("role") EventStaffRole role);

    @Update("UPDATE event_staff_role SET name = #{role.name} WHERE event_id = #{eventId} AND id = #{role.id}")
    void updateRole(@Param("eventId") Long eventId, @Param("role") EventStaffRole role);

    @Delete("DELETE FROM event_staff_role WHERE event_id = #{eventId} AND id = #{id}")
    void deleteRole(@Param("eventId") Long eventId, @Param("id") Long id);

    @Select("SELECT EXISTS(SELECT 1 FROM event_staff_member WHERE event_id = #{eventId} AND role_id = #{roleId})")
    boolean hasMembers(@Param("eventId") Long eventId, @Param("roleId") Long roleId);

    @Select("""
            <script>
            SELECT member.id, member.name, member.role_id, role.name AS role_name, member.photo_url
            FROM event_staff_member member
            JOIN event_staff_role role ON role.id = member.role_id AND role.event_id = member.event_id
            WHERE member.event_id = #{eventId}
            <if test="roleId != null">AND member.role_id = #{roleId}</if>
            ORDER BY member.role_id, member.id
            </script>
            """)
    List<EventStaffMember> findMembers(@Param("eventId") Long eventId, @Param("roleId") Long roleId);

    @Select("""
            SELECT member.id, member.name, member.role_id, role.name AS role_name, member.photo_url
            FROM event_staff_member member
            JOIN event_staff_role role ON role.id = member.role_id AND role.event_id = member.event_id
            WHERE member.event_id = #{eventId} AND member.id = #{id}
            """)
    EventStaffMember findMember(@Param("eventId") Long eventId, @Param("id") Long id);

    @Insert("""
            INSERT INTO event_staff_member (event_id, role_id, name, photo_url)
            VALUES (#{eventId}, #{member.roleId}, #{member.name}, #{member.photoUrl})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "member.id")
    void insertMember(@Param("eventId") Long eventId, @Param("member") EventStaffMember member);

    @Update("""
            UPDATE event_staff_member SET role_id = #{member.roleId}, name = #{member.name}, photo_url = #{member.photoUrl}
            WHERE event_id = #{eventId} AND id = #{member.id}
            """)
    void updateMember(@Param("eventId") Long eventId, @Param("member") EventStaffMember member);

    @Delete("DELETE FROM event_staff_member WHERE event_id = #{eventId} AND id = #{id}")
    int deleteMember(@Param("eventId") Long eventId, @Param("id") Long id);
}
