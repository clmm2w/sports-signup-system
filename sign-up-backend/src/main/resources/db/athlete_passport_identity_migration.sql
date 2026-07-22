-- 单个新增/编辑运动员护照身份扩展（第一阶段兼容迁移）。
--
-- 生产执行顺序：
-- 1. 备份数据库；
-- 2. 执行本迁移；
-- 3. 部署写入新字段的后端；
-- 4. 稳定运行并确认无空值后，再单独收紧 athlete 字段的 NOT NULL 约束。
--
-- 第一阶段保持新字段可空，使旧后端在回滚时仍可新增运动员。
-- 所有 ADD COLUMN 都通过 INFORMATION_SCHEMA 判断，可在部分执行后安全重跑。

SET @has_athlete_identity_type := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'athlete'
    AND COLUMN_NAME = 'identity_type'
);
SET @sql := IF(@has_athlete_identity_type = 0,
  'ALTER TABLE `athlete` ADD COLUMN `identity_type` VARCHAR(32) NULL AFTER `name`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_athlete_issuing_country := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'athlete'
    AND COLUMN_NAME = 'issuing_country'
);
SET @sql := IF(@has_athlete_issuing_country = 0,
  'ALTER TABLE `athlete` ADD COLUMN `issuing_country` CHAR(2) NULL AFTER `identity_type`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE `athlete`
  MODIFY COLUMN `id_card` VARCHAR(50) NOT NULL;

UPDATE `athlete`
SET `identity_type` = CASE
      WHEN UPPER(`id_card`) REGEXP '^[0-9]{15}$|^[0-9]{17}[0-9X]$' THEN 'MAINLAND_ID_CARD'
      WHEN UPPER(`id_card`) REGEXP '^[A-Z]{1,2}[0-9]{6}[0-9A]$' THEN 'HONG_KONG_ID_CARD'
      WHEN UPPER(`id_card`) REGEXP '^[157][0-9]{7}$' THEN 'MACAU_ID_CARD'
      WHEN UPPER(`id_card`) REGEXP '^[HM][0-9]{8}$' THEN 'HOME_RETURN_PERMIT'
      ELSE 'LEGACY_UNKNOWN'
    END,
    `issuing_country` = CASE
      WHEN UPPER(`id_card`) REGEXP '^[A-Z]{1,2}[0-9]{6}[0-9A]$' THEN 'HK'
      WHEN UPPER(`id_card`) REGEXP '^[157][0-9]{7}$' THEN 'MO'
      ELSE 'CN'
    END
WHERE `identity_type` IS NULL OR `identity_type` = ''
   OR `issuing_country` IS NULL OR `issuing_country` = '';

SET @has_user_identity_type := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'user'
    AND COLUMN_NAME = 'identity_type'
);
SET @sql := IF(@has_user_identity_type = 0,
  'ALTER TABLE `user` ADD COLUMN `identity_type` VARCHAR(32) NULL AFTER `phone`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_user_issuing_country := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'user'
    AND COLUMN_NAME = 'issuing_country'
);
SET @sql := IF(@has_user_issuing_country = 0,
  'ALTER TABLE `user` ADD COLUMN `issuing_country` CHAR(2) NULL AFTER `identity_type`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE `user`
  MODIFY COLUMN `id_card` VARCHAR(50) NULL;

UPDATE `user`
SET `identity_type` = CASE
      WHEN UPPER(`id_card`) REGEXP '^[0-9]{15}$|^[0-9]{17}[0-9X]$' THEN 'MAINLAND_ID_CARD'
      WHEN UPPER(`id_card`) REGEXP '^[A-Z]{1,2}[0-9]{6}[0-9A]$' THEN 'HONG_KONG_ID_CARD'
      WHEN UPPER(`id_card`) REGEXP '^[157][0-9]{7}$' THEN 'MACAU_ID_CARD'
      WHEN UPPER(`id_card`) REGEXP '^[HM][0-9]{8}$' THEN 'HOME_RETURN_PERMIT'
      ELSE 'LEGACY_UNKNOWN'
    END,
    `issuing_country` = CASE
      WHEN UPPER(`id_card`) REGEXP '^[A-Z]{1,2}[0-9]{6}[0-9A]$' THEN 'HK'
      WHEN UPPER(`id_card`) REGEXP '^[157][0-9]{7}$' THEN 'MO'
      ELSE 'CN'
    END
WHERE `id_card` IS NOT NULL
  AND (`identity_type` IS NULL OR `identity_type` = ''
    OR `issuing_country` IS NULL OR `issuing_country` = '');
