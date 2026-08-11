package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.UserIdentityChangeLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserIdentityChangeLogMapper {
    @Insert("INSERT INTO user_identity_change_log (user_id, old_identity_type, old_issuing_country, old_id_card, " +
            "new_identity_type, new_issuing_country, new_id_card, released_binding_count, reason, created_at) " +
            "VALUES (#{userId}, #{oldIdentityType}, #{oldIssuingCountry}, #{oldIdCard}, " +
            "#{newIdentityType}, #{newIssuingCountry}, #{newIdCard}, #{releasedBindingCount}, #{reason}, NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(UserIdentityChangeLog log);

    @Update("UPDATE user_identity_change_log SET released_binding_count = #{releasedBindingCount} WHERE id = #{id}")
    void updateReleasedBindingCount(@Param("id") Long id, @Param("releasedBindingCount") int releasedBindingCount);
}
