-- Additive schema. Pause sports-meet writes while upgrading; legacy signups are unchanged.
ALTER TABLE sports_meet ADD COLUMN config_revision BIGINT NOT NULL DEFAULT 0;
CREATE TABLE sports_meet_submission (
 event_id BIGINT NOT NULL, unit_id BIGINT NOT NULL,
 revision BIGINT NOT NULL DEFAULT 0, status VARCHAR(16) NOT NULL DEFAULT 'draft',
 roster_json LONGTEXT NOT NULL, reason VARCHAR(500) NOT NULL DEFAULT '',
 submitted_by BIGINT NULL, submitted_at DATETIME NULL,
 audited_by BIGINT NULL, audited_at DATETIME NULL,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(event_id,unit_id),
 CONSTRAINT fk_meet_submission_event FOREIGN KEY(event_id) REFERENCES event(id) ON DELETE CASCADE,
 CONSTRAINT fk_meet_submission_unit FOREIGN KEY(unit_id) REFERENCES unit(id) ON DELETE RESTRICT
);
CREATE TABLE sports_meet_submission_audit (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 event_id BIGINT NOT NULL, unit_id BIGINT NOT NULL, revision BIGINT NOT NULL,
 action VARCHAR(32) NOT NULL, status VARCHAR(16) NOT NULL,
 operator_id BIGINT NULL, reason VARCHAR(500) NOT NULL, roster_json LONGTEXT NOT NULL,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE KEY uk_meet_submission_audit(event_id,unit_id,revision),
 CONSTRAINT fk_meet_submission_audit FOREIGN KEY(event_id,unit_id)
 REFERENCES sports_meet_submission(event_id,unit_id) ON DELETE CASCADE
);
ALTER TABLE sports_meet_unit ADD COLUMN submitted_count INT NOT NULL DEFAULT 0;
