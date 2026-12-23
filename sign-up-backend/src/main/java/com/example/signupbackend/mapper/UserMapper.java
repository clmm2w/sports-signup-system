package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;

import java.util.List;
import java.util.Map;

@Mapper
public interface UserMapper {
    @Select("SELECT * FROM user WHERE username = #{credential} OR phone = #{credential} LIMIT 1")
    User findByUsernameOrPhone(String credential);

    @Select("SELECT * FROM user WHERE username = #{username} LIMIT 1")
    User findByUsername(String username);

    @Select("SELECT * FROM user WHERE phone = #{phone} LIMIT 1")
    User findByPhone(String phone);

    @Select("SELECT * FROM user WHERE id_card = #{idCard} LIMIT 1")
    User findByIdCard(String idCard);

    @Select("SELECT * FROM user WHERE id = #{id}")
    User findById(Long id);

    @Select("SELECT COUNT(*) FROM user WHERE unit_id = #{unitId}")
    int countByUnitId(Long unitId);

    @Select("SELECT * FROM user")
    List<User> findAll();

    @Select("<script>" +
            "SELECT * FROM user WHERE 1=1" +
            "<if test='role != null and role != \"\"'> AND role = #{role}</if>" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (username LIKE CONCAT('%', #{keyword}, '%') OR nickname LIKE CONCAT('%', #{keyword}, '%') OR real_name LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%') OR id_card LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            " ORDER BY created_at DESC" +
            "</script>")
    List<User> findByConditions(@Param("role") String role, @Param("unitId") Long unitId, @Param("keyword") String keyword);

    @Select("<script>" +
            "SELECT * FROM user WHERE 1=1" +
            "<if test='role != null and role != \"\"'> AND role = #{role}</if>" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (username LIKE CONCAT('%', #{keyword}, '%') OR nickname LIKE CONCAT('%', #{keyword}, '%') OR real_name LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%') OR id_card LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            "<if test='username != null and username != \"\"'> AND username LIKE CONCAT('%', #{username}, '%')</if>" +
            "<if test='nickname != null and nickname != \"\"'> AND (nickname LIKE CONCAT('%', #{nickname}, '%') OR real_name LIKE CONCAT('%', #{nickname}, '%'))</if>" +
            "<if test='phone != null and phone != \"\"'> AND phone LIKE CONCAT('%', #{phone}, '%')</if>" +
            " ORDER BY created_at DESC" +
            " LIMIT #{offset}, #{limit}" +
            "</script>")
    List<User> findByConditionsWithPage(@Param("role") String role, @Param("unitId") Long unitId,
                                        @Param("keyword") String keyword, @Param("username") String username,
                                        @Param("nickname") String nickname, @Param("phone") String phone,
                                        @Param("offset") int offset, @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM user WHERE 1=1" +
            "<if test='role != null and role != \"\"'> AND role = #{role}</if>" +
            "<if test='unitId != null'> AND unit_id = #{unitId}</if>" +
            "<if test='keyword != null and keyword != \"\"'> AND (username LIKE CONCAT('%', #{keyword}, '%') OR nickname LIKE CONCAT('%', #{keyword}, '%') OR real_name LIKE CONCAT('%', #{keyword}, '%') OR phone LIKE CONCAT('%', #{keyword}, '%') OR id_card LIKE CONCAT('%', #{keyword}, '%'))</if>" +
            "<if test='username != null and username != \"\"'> AND username LIKE CONCAT('%', #{username}, '%')</if>" +
            "<if test='nickname != null and nickname != \"\"'> AND (nickname LIKE CONCAT('%', #{nickname}, '%') OR real_name LIKE CONCAT('%', #{nickname}, '%'))</if>" +
            "<if test='phone != null and phone != \"\"'> AND phone LIKE CONCAT('%', #{phone}, '%')</if>" +
            "</script>")
    int countByConditions(@Param("role") String role, @Param("unitId") Long unitId,
                          @Param("keyword") String keyword, @Param("username") String username,
                          @Param("nickname") String nickname, @Param("phone") String phone);

    @Insert("INSERT INTO user (username, password, nickname, real_name, phone, identity_type, issuing_country, id_card, gender, birthdate, avatar_url, role, user_type, unit_id, enabled, created_at, updated_at) " +
            "VALUES (#{username}, #{password}, #{nickname}, #{realName}, #{phone}, #{identityType}, #{issuingCountry}, #{idCard}, #{gender}, #{birthdate}, #{avatarUrl}, #{role}, #{userType}, #{unitId}, #{enabled}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(User user);

    @Update("UPDATE user SET username = #{username}, nickname = #{nickname}, real_name = #{realName}, phone = #{phone}, " +
            "identity_type = #{identityType}, issuing_country = #{issuingCountry}, id_card = #{idCard}, gender = #{gender}, birthdate = #{birthdate}, avatar_url = COALESCE(#{avatarUrl}, avatar_url), role = #{role}, user_type = #{userType}, unit_id = #{unitId}, updated_at = NOW() WHERE id = #{id}")
    void update(User user);

    @Update("<script>UPDATE user SET nickname = #{nickname}, phone = #{phone}, role = #{role}, user_type = #{userType}, enabled = #{enabled}, unit_id = #{unitId}, updated_at = NOW() WHERE id = #{id}</script>")
    void updateWithoutPassword(User user);

    @Update("UPDATE user SET username = #{username}, nickname = #{nickname}, real_name = #{realName}, phone = #{phone}, " +
            "identity_type = #{identityType}, issuing_country = #{issuingCountry}, id_card = #{idCard}, gender = #{gender}, birthdate = #{birthdate}, avatar_url = #{avatarUrl}, unit_id = #{unitId}, updated_at = NOW() WHERE id = #{id}")
    void updateProfile(User user);

    @Update("UPDATE user SET password = #{password}, updated_at = NOW() WHERE id = #{id}")
    void updatePassword(@Param("id") Long id, @Param("password") String password);

    // The binary comparison preserves exact legacy credentials under a case-insensitive database collation.
    // Compare-and-set prevents a successful login from overwriting a concurrent password reset.
    @Update("UPDATE user SET password = #{password}, updated_at = NOW() WHERE id = #{id} " +
            "AND CAST(password AS BINARY) = CAST(#{expectedPassword} AS BINARY)")
    int upgradeLegacyPassword(@Param("id") Long id, @Param("expectedPassword") String expectedPassword,
                              @Param("password") String password);

    @Update("UPDATE user SET role = #{role}, updated_at = NOW() WHERE id = #{id}")
    void updateRole(@Param("id") Long id, @Param("role") String role);

    @Update("UPDATE user SET user_type = #{userType}, updated_at = NOW() WHERE id = #{id}")
    void updateUserType(@Param("id") Long id, @Param("userType") String userType);

    @Update("UPDATE user SET unit_id = #{unitId}, updated_at = NOW() WHERE id = #{id}")
    void updateUnitId(@Param("id") Long id, @Param("unitId") Long unitId);

    @Delete("DELETE FROM user WHERE id = #{id}")
    void delete(Long id);

    @Delete("<script>DELETE FROM user WHERE id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    void deleteBatch(List<Long> ids);
    
    @Update("UPDATE user SET unit_id = NULL, user_type = CASE WHEN user_type = 'unit_admin' OR user_type IS NULL THEN 'unit_applicant' ELSE user_type END, updated_at = NOW() WHERE unit_id = #{unitId}")
    void updateUnitIdToNullByUnitId(Long unitId);
    
    @Select("SELECT * FROM user WHERE role = #{role}")
    List<User> findByRole(String role);
}
