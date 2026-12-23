ALTER TABLE signup
    ADD COLUMN revision BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN revision_required BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE signup_amendment_draft (
    signup_id BIGINT NOT NULL,
    base_revision BIGINT NOT NULL,
    draft_revision BIGINT NOT NULL,
    payload_json MEDIUMTEXT NOT NULL,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (signup_id, base_revision),
    CONSTRAINT fk_signup_amendment_signup FOREIGN KEY (signup_id) REFERENCES signup(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE signup_resubmission_receipt (
    signup_id BIGINT NOT NULL,
    request_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    base_revision BIGINT NOT NULL,
    payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (signup_id, request_id),
    CONSTRAINT fk_signup_resubmission_signup FOREIGN KEY (signup_id) REFERENCES signup(id) ON DELETE CASCADE
) ENGINE=InnoDB;
