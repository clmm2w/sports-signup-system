-- Production-safe incremental index for the paged signup-detail query.
-- Before execution: back up sport_event and confirm the index does not already exist with SHOW INDEX.
CREATE INDEX idx_signup_event_status_id ON signup (event_id, status, id);
