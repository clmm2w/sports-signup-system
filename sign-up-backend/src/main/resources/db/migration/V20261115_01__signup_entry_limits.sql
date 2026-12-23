-- Optional limits. Existing competition groups and levels remain unrestricted.
ALTER TABLE contest_group
    ADD COLUMN max_male_teams_per_unit INT NULL,
    ADD COLUMN max_female_teams_per_unit INT NULL;

ALTER TABLE contest_group_item
    ADD COLUMN max_athletes_per_unit INT NULL;
