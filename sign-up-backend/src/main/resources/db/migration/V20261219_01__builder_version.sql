-- Additive. Existing drafts and inserts by older servers remain on V1.
ALTER TABLE ai_event_draft
    ADD COLUMN builder_version TINYINT NOT NULL DEFAULT 1,
    ADD INDEX idx_builder_version_owner (owner_id, builder_version, updated_at);
