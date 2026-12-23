-- Additive production migration. Deploy with all application instances stopped:
-- old MAX(number)+1 allocators must not run alongside the new sequence allocator.
-- Does not modify existing registrations or participant numbers.
CREATE TABLE signup_unit_lock (
    event_id BIGINT NOT NULL,
    unit_id BIGINT NOT NULL,
    PRIMARY KEY (event_id, unit_id)
) ENGINE=InnoDB;

-- Intentionally no parent FKs: REQUIRES_NEW allocations must not wait for locks
-- held by the suspended registration transaction on event/signup records.
CREATE TABLE signup_participant_sequence (
    event_id BIGINT NOT NULL PRIMARY KEY,
    last_number BIGINT NOT NULL
) ENGINE=InnoDB;

INSERT INTO signup_participant_sequence (event_id, last_number)
SELECT event_id, COALESCE(MAX(CAST(participant_number AS UNSIGNED)), 0)
FROM signup_participant
GROUP BY event_id;
