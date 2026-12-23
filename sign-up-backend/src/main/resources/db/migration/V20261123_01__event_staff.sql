CREATE TABLE event_staff_role (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    name VARCHAR(20) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_event_staff_role_name (event_id, name),
    UNIQUE KEY uk_event_staff_role_identity (event_id, id),
    CONSTRAINT fk_event_staff_role_event FOREIGN KEY (event_id) REFERENCES event(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE event_staff_member (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    name VARCHAR(50) NOT NULL,
    photo_url VARCHAR(500),
    PRIMARY KEY (id),
    KEY idx_event_staff_member_role (event_id, role_id),
    CONSTRAINT fk_event_staff_member_role FOREIGN KEY (event_id, role_id)
        REFERENCES event_staff_role(event_id, id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
