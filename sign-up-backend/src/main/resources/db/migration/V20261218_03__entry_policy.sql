-- Additive. Existing events/contests keep their previous admission rules.
-- Deploy all registration writers together before enabling these optional limits.
ALTER TABLE event
    ADD COLUMN max_athletes_per_unit INT NULL,
    ADD COLUMN max_delegations INT NULL,
    ADD COLUMN require_previous_full TINYINT(1) NOT NULL DEFAULT 0;

ALTER TABLE contest
    ADD COLUMN max_athletes_per_delegation INT NULL,
    ADD COLUMN exclusive_group VARCHAR(30) NULL;
