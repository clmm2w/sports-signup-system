-- Additive production migration. NULL preserves historical ranking behavior.
ALTER TABLE event ADD COLUMN team_scoring JSON NULL;
