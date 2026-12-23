-- Integration is opt-in. Historical Excel imports are not bound automatically.
CREATE TABLE sports_meet_link (
    event_id BIGINT NOT NULL PRIMARY KEY,
    source_id VARCHAR(100) NOT NULL,
    track_owner_id BIGINT NOT NULL,
    track_game_id BIGINT NOT NULL,
    confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_sports_meet_link_event FOREIGN KEY (event_id) REFERENCES event(id),
    UNIQUE KEY uk_sports_meet_link_source (source_id),
    UNIQUE KEY uk_sports_meet_link_target (track_owner_id, track_game_id)
);
CREATE TABLE sports_meet_link_code (
    code_hash CHAR(64) NOT NULL PRIMARY KEY,
    event_id BIGINT NOT NULL,
    expires_at DATETIME NOT NULL,
    claimed_owner_id BIGINT NULL,
    claimed_game_id BIGINT NULL,
    claimed_at DATETIME NULL,
    created_by BIGINT NOT NULL,
    CONSTRAINT fk_sports_meet_code_event FOREIGN KEY (event_id) REFERENCES event(id) ON DELETE CASCADE,
    INDEX ix_sports_meet_code_event (event_id)
);
CREATE TABLE sports_meet_sync_preview (
    event_id BIGINT NOT NULL PRIMARY KEY,
    preview_id VARCHAR(36) NOT NULL,
    revision BIGINT NOT NULL,
    document_json LONGTEXT NOT NULL,
    mapping_json TEXT NOT NULL,
    remote_token VARCHAR(128) NOT NULL,
    created_by BIGINT NOT NULL,
    expires_at DATETIME NOT NULL,
    CONSTRAINT fk_sports_meet_preview_event FOREIGN KEY (event_id) REFERENCES event(id) ON DELETE CASCADE
);
