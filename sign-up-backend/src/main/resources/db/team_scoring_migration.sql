-- Apply once before deploying. NULL preserves historical ranking; new events explicitly store [].
ALTER TABLE event ADD COLUMN team_scoring JSON NULL;
