-- Production-safe additive migration; does not rewrite legacy athletes or signups.
ALTER TABLE event ADD COLUMN registration_mode VARCHAR(24) NOT NULL DEFAULT 'STANDARD';
CREATE TABLE sports_meet (
 event_id BIGINT NOT NULL PRIMARY KEY,
 source_id VARCHAR(36) NOT NULL UNIQUE,
 revision BIGINT NOT NULL DEFAULT 0,
 roster_json LONGTEXT NOT NULL,
 athlete_count INT NOT NULL DEFAULT 0,
 unit_count INT NOT NULL DEFAULT 0,
 entry_count INT NOT NULL DEFAULT 0,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 CONSTRAINT fk_sports_meet_event FOREIGN KEY (event_id) REFERENCES event(id) ON DELETE CASCADE
);
CREATE TABLE sports_meet_audit (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 event_id BIGINT NOT NULL,
 revision BIGINT NOT NULL,
 operator_id BIGINT NOT NULL,
 reason VARCHAR(500) NOT NULL,
 roster_json LONGTEXT NOT NULL,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE KEY uk_meet_revision(event_id, revision),
 CONSTRAINT fk_sports_audit_event FOREIGN KEY (event_id) REFERENCES event(id) ON DELETE CASCADE
);
-- Relational projection for unit ownership/referential integrity and shared dashboard totals.
CREATE TABLE sports_meet_unit (
 event_id BIGINT NOT NULL,
 unit_id BIGINT NOT NULL,
 athlete_count INT NOT NULL DEFAULT 0,
 entry_count INT NOT NULL DEFAULT 0,
 first_registered_at DATETIME NULL,
 PRIMARY KEY(event_id,unit_id),
 CONSTRAINT fk_sports_unit_event FOREIGN KEY(event_id) REFERENCES event(id) ON DELETE CASCADE,
 CONSTRAINT fk_sports_unit_unit FOREIGN KEY(unit_id) REFERENCES unit(id) ON DELETE RESTRICT
);
