-- Business integrity constraints. This migration deliberately fails on conflicting legacy data.
-- Back up first, resolve conflicts manually, then rerun; no records are merged or deleted here.

ALTER TABLE `event`
  ADD COLUMN `reject_reason` VARCHAR(500) NULL AFTER `audit_status`,
  ADD COLUMN `audited_by` BIGINT NULL AFTER `reject_reason`,
  ADD COLUMN `audited_at` DATETIME NULL AFTER `audited_by`;

ALTER TABLE `signup`
  ADD COLUMN `reject_reason` VARCHAR(500) NULL AFTER `status`,
  ADD COLUMN `audited_by` BIGINT NULL AFTER `reject_reason`,
  ADD COLUMN `audited_at` DATETIME NULL AFTER `audited_by`,
  ADD UNIQUE INDEX `uk_signup_event_unit` (`event_id`, `unit_id`);

ALTER TABLE `event_unit_participation`
  ADD COLUMN `cancel_reason` VARCHAR(500) NULL AFTER `cancelled_at`;

ALTER TABLE `unit`
  ADD UNIQUE INDEX `uk_unit_name` (`name`);

ALTER TABLE `signup_intention`
  ADD COLUMN `active_guard` TINYINT
    GENERATED ALWAYS AS (
      CASE WHEN `status` IN ('pending', 'approved') THEN 1 ELSE NULL END
    ) STORED,
  ADD UNIQUE INDEX `uk_si_active`
    (`athlete_id`, `event_id`, `unit_id`, `active_guard`);

SET @has_athlete_status := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'athlete' AND COLUMN_NAME = 'status'
);
SET @sql := IF(@has_athlete_status = 0,
  'ALTER TABLE `athlete` ADD COLUMN `status` VARCHAR(20) NOT NULL DEFAULT ''active'' AFTER `photo_url`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_coach_photo := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'coach' AND COLUMN_NAME = 'photo_url'
);
SET @sql := IF(@has_coach_photo = 0,
  'ALTER TABLE `coach` ADD COLUMN `photo_url` VARCHAR(500) NULL AFTER `role`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_unit_logo := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'unit' AND COLUMN_NAME = 'logo_url'
);
SET @sql := IF(@has_unit_logo = 0,
  'ALTER TABLE `unit` ADD COLUMN `logo_url` VARCHAR(500) NULL AFTER `address`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_event_cover := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'event' AND COLUMN_NAME = 'cover_url'
);
SET @sql := IF(@has_event_cover = 0,
  'ALTER TABLE `event` ADD COLUMN `cover_url` VARCHAR(500) NULL AFTER `contact`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_event_organizer_id := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'event' AND COLUMN_NAME = 'organizer_id'
);
SET @sql := IF(@has_event_organizer_id = 0,
  'ALTER TABLE `event` ADD COLUMN `organizer_id` BIGINT NULL AFTER `host`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_event_order_book := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'event' AND COLUMN_NAME = 'order_book_path'
);
SET @sql := IF(@has_event_order_book = 0,
  'ALTER TABLE `event` ADD COLUMN `order_book_path` VARCHAR(500) NULL AFTER `audit_status`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_athlete_removed_at := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'athlete' AND COLUMN_NAME = 'removed_at'
);
SET @sql := IF(@has_athlete_removed_at = 0,
  'ALTER TABLE `athlete` ADD COLUMN `removed_at` DATETIME NULL AFTER `status`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_athlete_removed_reason := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'athlete' AND COLUMN_NAME = 'removed_reason'
);
SET @sql := IF(@has_athlete_removed_reason = 0,
  'ALTER TABLE `athlete` ADD COLUMN `removed_reason` VARCHAR(255) NULL AFTER `removed_at`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_age_policy := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'contest' AND COLUMN_NAME = 'age_policy'
);
SET @sql := IF(@has_age_policy = 0,
  'ALTER TABLE `contest` ADD COLUMN `age_policy` VARCHAR(40) NOT NULL DEFAULT ''strict'' AFTER `name`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
