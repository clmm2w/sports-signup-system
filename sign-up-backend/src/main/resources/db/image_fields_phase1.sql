-- 图片字段一期：赛事封面图、单位Logo。
-- 可重复执行；只在字段不存在时追加。

SET @sql := (
  SELECT IF(
    COUNT(*) = 0,
    'ALTER TABLE `event` ADD COLUMN `cover_url` varchar(500) NULL DEFAULT NULL AFTER `contact`',
    'SELECT 1'
  )
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'event'
    AND COLUMN_NAME = 'cover_url'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := (
  SELECT IF(
    COUNT(*) = 0,
    'ALTER TABLE `unit` ADD COLUMN `logo_url` varchar(500) NULL DEFAULT NULL AFTER `address`',
    'SELECT 1'
  )
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'unit'
    AND COLUMN_NAME = 'logo_url'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
