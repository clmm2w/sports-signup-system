-- 运动员跨单位档案与同赛事代表单位唯一约束迁移。
-- 生产执行前必须备份，并先运行文件末尾的冲突检查查询。

SET @has_global_athlete_id_card_index := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'athlete'
    AND INDEX_NAME = 'id_card'
    AND NON_UNIQUE = 0
);
SET @sql := IF(@has_global_athlete_id_card_index > 0,
  'ALTER TABLE `athlete` DROP INDEX `id_card`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_unit_identity_index := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'athlete'
    AND INDEX_NAME = 'uk_athlete_unit_id_card'
);
SET @sql := IF(@has_unit_identity_index = 0,
  'ALTER TABLE `athlete` ADD UNIQUE INDEX `uk_athlete_unit_id_card` (`unit_id`, `id_card`)',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_identity_lookup_index := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'athlete'
    AND INDEX_NAME = 'idx_athlete_id_card'
);
SET @sql := IF(@has_identity_lookup_index = 0,
  'ALTER TABLE `athlete` ADD INDEX `idx_athlete_id_card` (`id_card`)',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS `event_athlete_unit_claim` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `event_id` BIGINT NOT NULL,
  `identity_key` VARCHAR(80) NOT NULL,
  `unit_id` BIGINT NOT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_event_athlete_identity` (`event_id`, `identity_key`),
  KEY `idx_eauc_unit` (`unit_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 上线前冲突检查：结果必须为空。若有结果，请由管理员确定同一赛事中保留的代表单位。
SELECT s.`event_id`, a.`id_card`, COUNT(DISTINCT s.`unit_id`) AS `unit_count`,
       GROUP_CONCAT(DISTINCT s.`unit_id` ORDER BY s.`unit_id`) AS `unit_ids`
FROM `signup` s
JOIN (
  SELECT sd.`signup_id`, sd.`athlete_id`
  FROM `signup_detail` sd
  WHERE sd.`athlete_id` IS NOT NULL
  UNION ALL
  SELECT sd.`signup_id`, spm.`athlete_id`
  FROM `signup_detail` sd
  JOIN `signup_participant_member` spm ON spm.`participant_id` = sd.`participant_id`
) registered ON registered.`signup_id` = s.`id`
JOIN `athlete` a ON a.`id` = registered.`athlete_id`
WHERE s.`status` IN ('pending', 'approved')
GROUP BY s.`event_id`, a.`id_card`
HAVING COUNT(DISTINCT s.`unit_id`) > 1;
