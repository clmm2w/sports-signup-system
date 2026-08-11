-- 运动员单位档案保留策略（增量迁移）。
-- 生产执行前必须先备份 sport_event；本脚本不删除、不覆盖既有业务数据。

SET @has_athlete_status := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'athlete' AND COLUMN_NAME = 'status'
);
SET @sql := IF(@has_athlete_status = 0,
  'ALTER TABLE `athlete` ADD COLUMN `status` VARCHAR(20) NOT NULL DEFAULT ''active'' AFTER `photo_url`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_athlete_removed_at := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'athlete' AND COLUMN_NAME = 'removed_at'
);
SET @sql := IF(@has_athlete_removed_at = 0,
  'ALTER TABLE `athlete` ADD COLUMN `removed_at` DATETIME NULL AFTER `status`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_athlete_removed_reason := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'athlete' AND COLUMN_NAME = 'removed_reason'
);
SET @sql := IF(@has_athlete_removed_reason = 0,
  'ALTER TABLE `athlete` ADD COLUMN `removed_reason` VARCHAR(255) NULL AFTER `removed_at`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE `athlete`
SET `status` = 'active'
WHERE `status` IS NULL OR `status` = '';

SET @has_athlete_unit_status_index := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'athlete' AND INDEX_NAME = 'idx_athlete_unit_status'
);
SET @sql := IF(@has_athlete_unit_status_index = 0,
  'ALTER TABLE `athlete` ADD INDEX `idx_athlete_unit_status` (`unit_id`, `status`)',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 上线前只读检查：若有结果，说明旧数据中的已移出档案仍留有有效绑定，需先人工核验。
SELECT a.`id`, a.`unit_id`, a.`name`, a.`id_card`, b.`id` AS `active_binding_id`, b.`user_id`
FROM `athlete` a
JOIN `user_unit_binding` b ON b.`athlete_id` = a.`id` AND b.`status` = 'active'
WHERE a.`status` = 'removed';
