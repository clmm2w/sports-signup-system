package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.Athlete;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface AthleteMapper {
    @Select("SELECT * FROM athlete WHERE unit_id = #{unitId}")
    List<Athlete> findByUnitId(Long unitId);

    @Select("SELECT * FROM athlete WHERE id = #{id}")
    Athlete findById(Long id);

    @Select("SELECT * FROM athlete WHERE id_card = #{idCard} LIMIT 1")
    Athlete findByIdCard(String idCard);

    @Select("SELECT * FROM athlete")
    List<Athlete> findAll();

    @Select("<script>" +
            "SELECT * FROM athlete WHERE 1=1" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='gender != null and gender != \"\"'> AND gender = #{gender}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR id_card LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            "</script>")
    List<Athlete> findByConditions(@Param("unitId") Long unitId, @Param("gender") String gender, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT * FROM athlete WHERE 1=1" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='gender != null and gender != \"\"'> AND gender = #{gender}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR id_card LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<Athlete> findByConditionsWithPage(@Param("unitId") Long unitId, @Param("gender") String gender, @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM athlete WHERE 1=1" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='gender != null and gender != \"\"'> AND gender = #{gender}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (name LIKE CONCAT('%', #{keyword}, '%') OR id_card LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            "</script>")
    int countByConditions(@Param("unitId") Long unitId, @Param("gender") String gender, @Param("keyword") String keyword);

    @Insert("INSERT INTO athlete (unit_id, name, identity_type, issuing_country, id_card, phone, gender, birthdate, photo_url, created_at, updated_at) VALUES (#{unitId}, #{name}, #{identityType}, #{issuingCountry}, #{idCard}, #{phone}, #{gender}, #{birthdate}, #{photoUrl}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(Athlete athlete);

    @Update("UPDATE athlete SET unit_id = #{unitId}, name = #{name}, identity_type = #{identityType}, issuing_country = #{issuingCountry}, id_card = #{idCard}, phone = #{phone}, gender = #{gender}, birthdate = #{birthdate}, photo_url = #{photoUrl}, updated_at = NOW() WHERE id = #{id}")
    int update(Athlete athlete);

    @Delete("DELETE FROM athlete WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM athlete WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
    
    @Delete("DELETE FROM athlete WHERE unit_id = #{unitId}")
    void deleteByUnitId(Long unitId);
}
