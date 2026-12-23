-- Additive schema. Builder uploads stay on this database, never in the public OSS bucket.
CREATE TABLE ai_event_draft (
    id CHAR(36) PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    revision INT NOT NULL DEFAULT 1,
    title VARCHAR(200) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    source_file MEDIUMBLOB NULL,
    state_json MEDIUMTEXT NOT NULL,
    event_id BIGINT NULL,
    committed_key CHAR(64) NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_builder_event (event_id),
    UNIQUE KEY uk_builder_commit (committed_key),
    KEY idx_builder_owner (owner_id, updated_at),
    CONSTRAINT fk_builder_draft_event FOREIGN KEY (event_id) REFERENCES event(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE ai_event_regulation (
    event_id BIGINT PRIMARY KEY,
    object_key VARCHAR(255) NOT NULL UNIQUE,
    contents MEDIUMBLOB NOT NULL,
    CONSTRAINT fk_builder_regulation_event FOREIGN KEY (event_id) REFERENCES event(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
