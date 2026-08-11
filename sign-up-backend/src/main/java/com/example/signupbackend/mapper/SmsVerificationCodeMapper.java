package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SmsVerificationCode;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface SmsVerificationCodeMapper {
    @Select("SELECT MAX(created_at) FROM sms_verification_code WHERE phone = #{phone}")
    LocalDateTime findLatestCreatedAtByPhone(@Param("phone") String phone);

    @Select("SELECT COUNT(*) FROM sms_verification_code WHERE phone = #{phone} AND created_at >= #{since}")
    int countCreatedSince(@Param("phone") String phone, @Param("since") LocalDateTime since);

    @Update("UPDATE sms_verification_code SET status = 'INVALIDATED', used_at = COALESCE(used_at, NOW()) "
            + "WHERE phone = #{phone} AND purpose = #{purpose} AND status IN ('PENDING', 'SENT') AND used_at IS NULL")
    void invalidateActive(@Param("phone") String phone, @Param("purpose") String purpose);

    @Insert("INSERT INTO sms_verification_code "
            + "(phone, purpose, code_hash, status, attempt_count, expires_at, sent_at, created_at) "
            + "VALUES (#{phone}, #{purpose}, #{codeHash}, #{status}, #{attemptCount}, #{expiresAt}, #{sentAt}, NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    void insert(SmsVerificationCode code);

    @Update("UPDATE sms_verification_code SET status = 'SENT', sent_at = NOW() WHERE id = #{id} AND status = 'PENDING'")
    int markSent(@Param("id") Long id);

    @Update("UPDATE sms_verification_code SET status = 'FAILED' WHERE id = #{id} AND status = 'PENDING'")
    void markFailed(@Param("id") Long id);

    @Select("SELECT * FROM sms_verification_code "
            + "WHERE phone = #{phone} AND purpose = #{purpose} AND status = 'SENT' "
            + "AND used_at IS NULL AND expires_at > NOW() AND attempt_count < #{maxAttempts} "
            + "ORDER BY id DESC LIMIT 1 FOR UPDATE")
    SmsVerificationCode findLatestAvailableForUpdate(@Param("phone") String phone,
                                                      @Param("purpose") String purpose,
                                                      @Param("maxAttempts") int maxAttempts);

    @Update("UPDATE sms_verification_code SET attempt_count = attempt_count + 1 WHERE id = #{id}")
    void incrementAttempt(@Param("id") Long id);

    @Update("UPDATE sms_verification_code SET status = 'EXHAUSTED' "
            + "WHERE id = #{id} AND attempt_count >= #{maxAttempts}")
    void markExhaustedIfNeeded(@Param("id") Long id, @Param("maxAttempts") int maxAttempts);

    @Update("UPDATE sms_verification_code SET status = 'USED', used_at = NOW() "
            + "WHERE id = #{id} AND status = 'SENT' AND used_at IS NULL "
            + "AND expires_at > NOW() AND attempt_count < #{maxAttempts}")
    int markUsed(@Param("id") Long id, @Param("maxAttempts") int maxAttempts);
}
