package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.Unit;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UnitMapper {
    @Select("SELECT id, name, area, type, contact_person, contact_phone, address, logo_url, created_at, updated_at FROM unit")
    List<Unit> findAll();

    @Select("SELECT id, name, area, type, contact_person, contact_phone, address, logo_url, created_at, updated_at FROM unit WHERE id = #{id}")
    Unit findById(Long id);

    @Select("<script>SELECT id, name, area, type, contact_person, contact_phone, address, logo_url, created_at, updated_at FROM unit " +
            "WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<Unit> findByIds(@Param("ids") List<Long> ids);

    @Select("SELECT id, name, area, type, contact_person, contact_phone, address, logo_url, created_at, updated_at FROM unit WHERE name = #{name} LIMIT 1")
    Unit findByName(String name);

    @Select("<script>" +
            "SELECT id, name, area, type, contact_person, contact_phone, address, logo_url, created_at, updated_at FROM unit WHERE 1=1" +
            "<if test='type != null and type != \"\"'> AND type = #{type}</if>" +
            "<if test='area != null and area != \"\"'> AND area LIKE CONCAT('%', #{area}, '%')</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR contact_person LIKE CONCAT('%', #{keyword}, '%') OR contact_phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            "</script>")
    List<Unit> findByConditions(@Param("type") String type, @Param("area") String area, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT id, name, area, type, contact_person, contact_phone, address, logo_url, created_at, updated_at FROM unit WHERE 1=1" +
            "<if test='type != null and type != \"\"'> AND type = #{type}</if>" +
            "<if test='area != null and area != \"\"'> AND area LIKE CONCAT('%', #{area}, '%')</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR contact_person LIKE CONCAT('%', #{keyword}, '%') OR contact_phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<Unit> findByConditionsWithPage(@Param("type") String type, @Param("area") String area, @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM unit WHERE 1=1" +
            "<if test='type != null and type != \"\"'> AND type = #{type}</if>" +
            "<if test='area != null and area != \"\"'> AND area LIKE CONCAT('%', #{area}, '%')</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR contact_person LIKE CONCAT('%', #{keyword}, '%') OR contact_phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            "</script>")
    int countByConditions(@Param("type") String type, @Param("area") String area, @Param("keyword") String keyword);

    @Insert("INSERT INTO unit (name, type, contact_person, contact_phone, area, address, logo_url, created_at, updated_at) VALUES (#{name}, #{type}, #{contactPerson}, #{contactPhone}, #{area}, #{address}, #{logoUrl}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(Unit unit);

    @Update("UPDATE unit SET name = #{name}, type = #{type}, contact_person = #{contactPerson}, contact_phone = #{contactPhone}, area = #{area}, address = #{address}, logo_url = #{logoUrl}, updated_at = NOW() WHERE id = #{id}")
    void update(Unit unit);

    @Delete("DELETE FROM unit WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM unit WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
}
