package com.example.signupbackend.sportsmeet;

import lombok.Data;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface MeetStore {
    @Data class Snapshot {
        private Long eventId;
        private String sourceId;
        private long revision;
        private long configRevision;
        private String rosterJson;
    }
    @Select("SELECT event_id, source_id, revision, config_revision, roster_json FROM sports_meet WHERE event_id=#{id}")
    Snapshot find(Long id);
    @Insert("INSERT INTO sports_meet(event_id,source_id,roster_json) VALUES(#{id},#{source},#{json})")
    void create(@Param("id") Long id, @Param("source") String source, @Param("json") String json);
    @Update("UPDATE sports_meet SET roster_json=#{json},revision=revision+1,athlete_count=#{athletes},unit_count=#{units},entry_count=#{entries},updated_at=NOW() WHERE event_id=#{id} AND revision=#{revision}")
    int save(@Param("id") Long id, @Param("revision") long revision, @Param("json") String json, @Param("athletes") int athletes, @Param("units") int units, @Param("entries") int entries);
    @Insert("INSERT INTO sports_meet_audit(event_id,revision,operator_id,reason,roster_json) VALUES(#{id},#{revision},#{operator},#{reason},#{json})")
    void audit(@Param("id") Long id, @Param("revision") long revision, @Param("operator") Long operator, @Param("reason") String reason, @Param("json") String json);
    @Select("SELECT unit_id FROM sports_meet_unit WHERE event_id=#{id}")
    List<Long> unitIds(Long id);
    @Delete("DELETE FROM sports_meet_unit WHERE event_id=#{id} AND unit_id=#{unitId}")
    void removeUnit(@Param("id")Long id,@Param("unitId")Long unitId);
    @Insert("INSERT INTO sports_meet_unit(event_id,unit_id,athlete_count,entry_count,first_registered_at) VALUES(#{id},#{unitId},#{athletes},#{entries},IF(#{athletes}>0,NOW(),NULL)) ON DUPLICATE KEY UPDATE athlete_count=#{athletes},entry_count=#{entries},first_registered_at=IF(#{athletes}>0,COALESCE(first_registered_at,NOW()),first_registered_at)")
    void projectUnit(@Param("id")Long id,@Param("unitId")Long unitId,@Param("athletes")int athletes,@Param("entries")int entries);
    @Select("SELECT COUNT(*) FROM signup WHERE event_id=#{id}")
    int legacySignups(Long id);
    @Select("SELECT COUNT(*) FROM contest WHERE event_id=#{id}")
    int legacyProjects(Long id);

    @Data class Submission {
        private Long eventId; private Long unitId; private long revision;
        private String status; private String rosterJson; private String reason;
        private Long submittedBy; private java.time.LocalDateTime submittedAt;
        private Long auditedBy; private java.time.LocalDateTime auditedAt;
    }
    @Data class Audit {
        private long revision; private String action; private String status;
        private Long operatorId; private String reason; private java.time.LocalDateTime createdAt;
    }
    @Select("SELECT * FROM sports_meet_submission WHERE event_id=#{id} ORDER BY unit_id")
    List<Submission> submissions(Long id);
    @Select("SELECT * FROM sports_meet_submission WHERE event_id=#{id} AND unit_id=#{unit}")
    Submission submission(@Param("id")Long id,@Param("unit")Long unit);
    @Insert("INSERT INTO sports_meet_submission(event_id,unit_id,roster_json) VALUES(#{id},#{unit},#{json})")
    void createSubmission(@Param("id")Long id,@Param("unit")Long unit,@Param("json")String json);
    @Update("UPDATE sports_meet_submission SET revision=revision+1,status=#{status},roster_json=#{rosterJson},reason=#{reason},submitted_by=#{submittedBy},submitted_at=#{submittedAt},audited_by=#{auditedBy},audited_at=#{auditedAt},updated_at=NOW() WHERE event_id=#{eventId} AND unit_id=#{unitId} AND revision=#{revision}")
    int updateSubmission(Submission submission);
    @Insert("INSERT INTO sports_meet_submission_audit(event_id,unit_id,revision,action,status,operator_id,reason,roster_json) VALUES(#{s.eventId},#{s.unitId},#{s.revision},#{action},#{s.status},#{operator},#{s.reason},#{s.rosterJson})")
    void auditSubmission(@Param("s")Submission s,@Param("action")String action,@Param("operator")Long operator);
    @Select("SELECT revision,action,status,operator_id,reason,created_at FROM sports_meet_submission_audit WHERE event_id=#{id} AND unit_id=#{unit} ORDER BY revision DESC")
    List<Audit> history(@Param("id")Long id,@Param("unit")Long unit);
    @Update("UPDATE sports_meet SET config_revision=config_revision+1 WHERE event_id=#{id}")
    void bumpConfig(Long id);
    @Update("UPDATE sports_meet_unit SET submitted_count=#{count} WHERE event_id=#{id} AND unit_id=#{unit}")
    void submittedCount(@Param("id")Long id,@Param("unit")Long unit,@Param("count")int count);
    @Select("""
            SELECT e.id AS eventId, e.name AS eventName, e.signup_start AS signupStart, e.signup_end AS signupEnd,
                   m.source_id AS sourceId, m.config_revision AS configRevision,
                   COALESCE(s.revision,0) AS unitRevision, COALESCE(s.status,'draft') AS status,
                   COALESCE(s.reason,'') AS reason
            FROM sports_meet_unit u JOIN event e ON e.id=u.event_id
            JOIN sports_meet m ON m.event_id=u.event_id
            LEFT JOIN sports_meet_submission s ON s.event_id=u.event_id AND s.unit_id=u.unit_id
            WHERE u.unit_id=#{unit} AND e.registration_mode='SPORTS_MEET' AND e.audit_status='approved'
            ORDER BY e.id DESC
            """)
    List<java.util.Map<String,Object>> unitEvents(Long unit);
}
