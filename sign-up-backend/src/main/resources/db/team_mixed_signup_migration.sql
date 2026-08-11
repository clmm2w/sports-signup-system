-- Unified participant/team number model for individual, team and mixed signup.
-- For existing individual signups, this creates participant numbers directly from signup_detail.

CREATE TABLE IF NOT EXISTS `signup_participant` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `unit_id` bigint NOT NULL,
  `signup_id` bigint DEFAULT NULL,
  `delegation_no` int NOT NULL DEFAULT 1,
  `participant_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'individual',
  `name` varchar(120) COLLATE utf8mb4_unicode_ci NOT NULL,
  `roster_key` text COLLATE utf8mb4_unicode_ci NOT NULL,
  `roster_hash` char(64) COLLATE utf8mb4_unicode_ci GENERATED ALWAYS AS (sha2(`roster_key`, 256)) STORED,
  `participant_number` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_signup_participant_number` (`event_id`, `participant_number`) USING BTREE,
  UNIQUE KEY `uk_signup_participant_identity` (`event_id`, `unit_id`, `participant_type`, `name`, `roster_hash`) USING BTREE,
  KEY `idx_signup_participant_signup_id` (`signup_id`) USING BTREE,
  KEY `idx_signup_participant_delegation` (`signup_id`, `delegation_no`) USING BTREE,
  KEY `idx_signup_participant_unit_id` (`unit_id`) USING BTREE,
  CONSTRAINT `signup_participant_ibfk_1` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_participant_ibfk_2` FOREIGN KEY (`unit_id`) REFERENCES `unit` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `signup_participant_ibfk_3` FOREIGN KEY (`signup_id`) REFERENCES `signup` (`id`) ON DELETE SET NULL ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC;

ALTER TABLE `signup_participant` MODIFY COLUMN `roster_key` text COLLATE utf8mb4_unicode_ci NOT NULL;

CREATE TABLE IF NOT EXISTS `signup_participant_member` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `participant_id` bigint NOT NULL,
  `athlete_id` bigint NOT NULL,
  `member_order` int NOT NULL DEFAULT 1,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_signup_participant_member` (`participant_id`, `athlete_id`) USING BTREE,
  KEY `idx_signup_participant_member_athlete_id` (`athlete_id`) USING BTREE,
  CONSTRAINT `signup_participant_member_ibfk_1` FOREIGN KEY (`participant_id`) REFERENCES `signup_participant` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `signup_participant_member_ibfk_2` FOREIGN KEY (`athlete_id`) REFERENCES `athlete` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE IF NOT EXISTS `contest_group_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `contest_group_id` bigint NOT NULL,
  `signup_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'individual',
  `gender_scope` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'all',
  `item_name` varchar(100) COLLATE utf8mb4_unicode_ci NOT NULL,
  `min_members` int DEFAULT NULL,
  `max_members` int DEFAULT NULL,
  `min_male` int DEFAULT NULL,
  `max_male` int DEFAULT NULL,
  `min_female` int DEFAULT NULL,
  `max_female` int DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_contest_group_item` (`contest_group_id`, `signup_type`, `gender_scope`, `item_name`) USING BTREE,
  CONSTRAINT `contest_group_item_ibfk_1` FOREIGN KEY (`contest_group_id`) REFERENCES `contest_group` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC;

ALTER TABLE `signup_detail` MODIFY COLUMN `athlete_id` bigint NULL;

SET @has_participant_id := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'signup_detail' AND COLUMN_NAME = 'participant_id'
);
SET @sql := IF(@has_participant_id = 0,
  'ALTER TABLE `signup_detail` ADD COLUMN `participant_id` bigint NULL AFTER `athlete_id`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_signup_type := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'signup_detail' AND COLUMN_NAME = 'signup_type'
);
SET @sql := IF(@has_signup_type = 0,
  'ALTER TABLE `signup_detail` ADD COLUMN `signup_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT ''individual'' AFTER `participant_id`',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_idx_participant := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'signup_detail' AND INDEX_NAME = 'idx_signup_detail_participant_id'
);
SET @sql := IF(@has_idx_participant = 0,
  'ALTER TABLE `signup_detail` ADD INDEX `idx_signup_detail_participant_id` (`participant_id`) USING BTREE',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_idx_signup_type := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'signup_detail' AND INDEX_NAME = 'idx_signup_detail_signup_type'
);
SET @sql := IF(@has_idx_signup_type = 0,
  'ALTER TABLE `signup_detail` ADD INDEX `idx_signup_detail_signup_type` (`signup_type`) USING BTREE',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_fk_participant := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.REFERENTIAL_CONSTRAINTS
  WHERE CONSTRAINT_SCHEMA = DATABASE() AND CONSTRAINT_NAME = 'signup_detail_ibfk_4'
);
SET @sql := IF(@has_fk_participant = 0,
  'ALTER TABLE `signup_detail` ADD CONSTRAINT `signup_detail_ibfk_4` FOREIGN KEY (`participant_id`) REFERENCES `signup_participant` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT',
  'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

INSERT IGNORE INTO `signup_participant`
  (`event_id`, `unit_id`, `signup_id`, `participant_type`, `name`, `roster_key`, `participant_number`, `created_at`, `updated_at`)
SELECT
  legacy.event_id,
  legacy.unit_id,
  legacy.signup_id,
  'individual',
  legacy.athlete_name,
  CAST(legacy.athlete_id AS CHAR),
  LPAD(legacy.seq, 3, '0'),
  legacy.created_at,
  NOW()
FROM (
  SELECT
    s.event_id,
    s.unit_id,
    MIN(s.id) AS signup_id,
    sd.athlete_id,
    MAX(a.name) AS athlete_name,
    MIN(sd.created_at) AS created_at,
    ROW_NUMBER() OVER (PARTITION BY s.event_id ORDER BY MIN(sd.created_at), sd.athlete_id) AS seq
  FROM `signup_detail` sd
  INNER JOIN `signup` s ON s.id = sd.signup_id
  INNER JOIN `athlete` a ON a.id = sd.athlete_id
  WHERE sd.athlete_id IS NOT NULL
  GROUP BY s.event_id, s.unit_id, sd.athlete_id
) legacy;

INSERT IGNORE INTO `signup_participant_member`
  (`participant_id`, `athlete_id`, `member_order`, `created_at`, `updated_at`)
SELECT sp.id, CAST(sp.roster_key AS UNSIGNED), 1, NOW(), NOW()
FROM `signup_participant` sp
WHERE sp.participant_type = 'individual' AND sp.roster_key REGEXP '^[0-9]+$';

UPDATE `signup_detail` sd
INNER JOIN `signup` s ON s.id = sd.signup_id
INNER JOIN `signup_participant` sp
  ON sp.event_id = s.event_id
  AND sp.unit_id = s.unit_id
  AND sp.participant_type = CONVERT('individual' USING utf8mb4) COLLATE utf8mb4_unicode_ci
  AND sp.roster_key = CONVERT(CAST(sd.athlete_id AS CHAR) USING utf8mb4) COLLATE utf8mb4_unicode_ci
SET sd.participant_id = sp.id,
    sd.signup_type = 'individual'
WHERE sd.athlete_id IS NOT NULL AND sd.participant_id IS NULL;
