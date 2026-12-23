-- Production migration. Existing contests retain single-item registration and no project cap.
ALTER TABLE contest
    ADD COLUMN max_athletes_per_unit INT NULL,
    ADD COLUMN allow_multiple_items TINYINT(1) NOT NULL DEFAULT 0;
