SET @has_project_code := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'contest'
    AND COLUMN_NAME = 'project_code'
);
SET @sql := IF(@has_project_code = 0,
  'ALTER TABLE `contest` ADD COLUMN `project_code` int NULL AFTER `event_id`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_project_code_index := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'contest'
    AND INDEX_NAME = 'uk_contest_event_project_code'
);
SET @sql := IF(@has_project_code_index = 0,
  'ALTER TABLE `contest` ADD UNIQUE KEY `uk_contest_event_project_code` (`event_id`, `project_code`) USING BTREE',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
