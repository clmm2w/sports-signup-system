package com.example.signupbackend.mapper;

import com.example.signupbackend.entity.SignupAmendment.Receipt;
import com.example.signupbackend.entity.SignupAmendment.StoredDraft;
import com.example.signupbackend.entity.SignupAmendment.Summary;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface SignupAmendmentMapper {
    @Select("""
            SELECT base_revision, draft_revision, payload_json, updated_at
            FROM signup_amendment_draft
            WHERE signup_id = #{signupId}
            ORDER BY base_revision DESC
            LIMIT 1
            """)
    StoredDraft findLatestDraft(Long signupId);

    @Select("""
            SELECT base_revision, draft_revision, payload_json, updated_at
            FROM signup_amendment_draft
            WHERE signup_id = #{signupId} AND base_revision = #{baseRevision}
            """)
    StoredDraft findDraft(@Param("signupId") Long signupId, @Param("baseRevision") long baseRevision);

    @Insert("""
            INSERT INTO signup_amendment_draft (signup_id, base_revision, draft_revision, payload_json)
            VALUES (#{signupId}, #{baseRevision}, 1, #{payloadJson})
            """)
    void insertDraft(@Param("signupId") Long signupId, @Param("baseRevision") long baseRevision,
                     @Param("payloadJson") String payloadJson);

    @Update("""
            UPDATE signup_amendment_draft
            SET draft_revision = draft_revision + 1, payload_json = #{payloadJson}, updated_at = CURRENT_TIMESTAMP(6)
            WHERE signup_id = #{signupId} AND base_revision = #{baseRevision}
            """)
    void updateDraft(@Param("signupId") Long signupId, @Param("baseRevision") long baseRevision,
                     @Param("payloadJson") String payloadJson);

    @Delete("DELETE FROM signup_amendment_draft WHERE signup_id = #{signupId} AND base_revision = #{baseRevision}")
    void deleteDraft(@Param("signupId") Long signupId, @Param("baseRevision") long baseRevision);

    @Select("""
            SELECT base_revision, payload_hash FROM signup_resubmission_receipt
            WHERE signup_id = #{signupId} AND request_id = #{requestId}
            """)
    Receipt findReceipt(@Param("signupId") Long signupId, @Param("requestId") String requestId);

    @Insert("""
            INSERT INTO signup_resubmission_receipt (signup_id, request_id, base_revision, payload_hash)
            VALUES (#{signupId}, #{requestId}, #{baseRevision}, #{payloadHash})
            """)
    void insertReceipt(@Param("signupId") Long signupId, @Param("requestId") String requestId,
                       @Param("baseRevision") long baseRevision, @Param("payloadHash") String payloadHash);

    @Select("""
            <script>
            SELECT d.event_id, 'standard' AS kind,
                   (SELECT MAX(s.id) FROM signup s WHERE s.event_id = d.event_id AND s.unit_id = d.unit_id) AS signup_id,
                   NULL AS base_revision, d.updated_at, FALSE AS stale
            FROM signup_draft d
            WHERE d.unit_id = #{unitId}
            <if test="eventId != null">AND d.event_id = #{eventId}</if>
            UNION ALL
            SELECT s.event_id, 'amendment' AS kind, s.id, a.base_revision, a.updated_at,
                   (a.base_revision != s.revision OR s.status NOT IN ('pending', 'approved')) AS stale
            FROM signup s JOIN signup_amendment_draft a ON a.signup_id = s.id
            WHERE s.unit_id = #{unitId}
              AND s.id = (SELECT MAX(latest.id) FROM signup latest WHERE latest.event_id = s.event_id AND latest.unit_id = s.unit_id)
              AND a.base_revision = (SELECT MAX(latest.base_revision) FROM signup_amendment_draft latest WHERE latest.signup_id = s.id)
            <if test="eventId != null">AND s.event_id = #{eventId}</if>
            ORDER BY updated_at DESC
            </script>
            """)
    List<Summary> findSummaries(@Param("unitId") Long unitId, @Param("eventId") Long eventId);
}
