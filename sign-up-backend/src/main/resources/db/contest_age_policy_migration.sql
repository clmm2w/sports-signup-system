SET @has_age_policy := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'contest'
    AND COLUMN_NAME = 'age_policy'
);
SET @sql := IF(@has_age_policy = 0,
  'ALTER TABLE `contest` ADD COLUMN `age_policy` varchar(40) NOT NULL DEFAULT ''strict'' AFTER `name`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE `contest`
SET `age_policy` = 'strict'
WHERE `age_policy` IS NULL OR `age_policy` = '';

UPDATE `contest` c
JOIN `event` e ON e.`id` = c.`event_id`
SET c.`age_policy` = 'allow_younger_with_anchor'
WHERE e.`name` = '2026年浙江省第十九届大众跆拳道公开赛（杭州站）暨杭州市第九届大众跆拳道锦标赛'
  AND c.`project_code` IN (10, 11);
