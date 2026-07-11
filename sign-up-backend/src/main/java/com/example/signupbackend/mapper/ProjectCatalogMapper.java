package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.ProjectCatalogEntry;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ProjectCatalogMapper {
    @Select("SELECT pc.*, CASE WHEN EXISTS (SELECT 1 FROM contest c WHERE c.project_code = pc.code) THEN TRUE ELSE FALSE END AS referenced " +
            "FROM project_catalog pc ORDER BY pc.code")
    List<ProjectCatalogEntry> findAllWithUsage();

    @Select("SELECT * FROM project_catalog ORDER BY code")
    List<ProjectCatalogEntry> findAll();

    @Select("SELECT * FROM project_catalog WHERE code = #{code}")
    ProjectCatalogEntry findByCode(Integer code);

    @Select("SELECT COALESCE(MAX(code), -1) FROM project_catalog")
    Integer findMaxCode();

    @Select("SELECT COUNT(*) FROM project_catalog WHERE name = #{name}")
    int countByName(String name);

    @Select("SELECT COUNT(*) FROM project_catalog WHERE name = #{name} AND code <> #{code}")
    int countByNameExceptCode(@Param("name") String name, @Param("code") Integer code);

    @Select("SELECT COUNT(*) FROM contest WHERE project_code = #{code}")
    int countContestReferences(Integer code);

    @Insert("INSERT INTO project_catalog (code, name, signup_type, created_at, updated_at) " +
            "VALUES (#{code}, #{name}, #{signupType}, NOW(), NOW())")
    void insert(ProjectCatalogEntry item);

    @Update("UPDATE project_catalog SET name = #{name}, signup_type = #{signupType}, updated_at = NOW() WHERE code = #{code}")
    void update(ProjectCatalogEntry item);
}
