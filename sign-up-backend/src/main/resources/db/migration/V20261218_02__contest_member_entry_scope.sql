-- Additive migration. Existing contests keep roster-based duplicate detection.
ALTER TABLE contest ADD COLUMN deduplicate_by_member TINYINT(1) NOT NULL DEFAULT 0;
