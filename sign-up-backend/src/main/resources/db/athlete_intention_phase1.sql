-- 运动员小程序报名意向与单位审核第一期迁移脚本
-- 本脚本仅用于本地库导入；生产库上线前需另行评审和备份。

ALTER TABLE `user`
  ADD COLUMN `user_type` VARCHAR(20) NULL DEFAULT NULL AFTER `role`;

UPDATE `user`
SET `user_type` = 'unit_admin'
WHERE `role` = 'user' AND `unit_id` IS NOT NULL;

UPDATE `user`
SET `user_type` = 'athlete'
WHERE `role` = 'user' AND `unit_id` IS NULL;

CREATE TABLE IF NOT EXISTS `user_unit_binding` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `unit_id` BIGINT NOT NULL,
  `athlete_id` BIGINT NULL,
  `status` VARCHAR(20) NOT NULL DEFAULT 'pending',
  `source_request_id` BIGINT NULL,
  `source_type` VARCHAR(40) NULL,
  `unbind_reason` VARCHAR(255) NULL,
  `rejected_reason` VARCHAR(255) NULL,
  `reviewer_id` BIGINT NULL,
  `reviewed_at` DATETIME NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_uub_user_status` (`user_id`, `status`),
  KEY `idx_uub_unit_status` (`unit_id`, `status`),
  KEY `idx_uub_athlete` (`athlete_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO `user_unit_binding` (`user_id`, `unit_id`, `status`, `source_type`, `created_at`, `updated_at`)
SELECT `id`, `unit_id`, 'active', 'migration', NOW(), NOW()
FROM `user`
WHERE `role` = 'user' AND `unit_id` IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `user_unit_binding` b
    WHERE b.`user_id` = `user`.`id`
      AND b.`unit_id` = `user`.`unit_id`
      AND b.`status` = 'active'
  );

CREATE TABLE IF NOT EXISTS `unit_join_request` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `unit_id` BIGINT NOT NULL,
  `applicant_name` VARCHAR(100) NOT NULL,
  `id_card` VARCHAR(40) NOT NULL,
  `phone` VARCHAR(30) NOT NULL,
  `gender` VARCHAR(10) NULL,
  `birthdate` DATE NULL,
  `status` VARCHAR(20) NOT NULL DEFAULT 'pending',
  `reject_reason` VARCHAR(255) NULL,
  `reviewer_id` BIGINT NULL,
  `reviewed_at` DATETIME NULL,
  `athlete_id` BIGINT NULL,
  `created_athlete_id` BIGINT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ujr_user_status` (`user_id`, `status`),
  KEY `idx_ujr_unit_status` (`unit_id`, `status`),
  KEY `idx_ujr_athlete` (`athlete_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `unit_create_request` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `name` VARCHAR(100) NOT NULL,
  `type` VARCHAR(50) NULL,
  `contact_person` VARCHAR(100) NULL,
  `contact_phone` VARCHAR(30) NULL,
  `area` VARCHAR(100) NULL,
  `address` VARCHAR(255) NULL,
  `status` VARCHAR(20) NOT NULL DEFAULT 'pending',
  `reject_reason` VARCHAR(255) NULL,
  `reviewer_id` BIGINT NULL,
  `reviewed_at` DATETIME NULL,
  `created_unit_id` BIGINT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ucr_user_status` (`user_id`, `status`),
  KEY `idx_ucr_status` (`status`),
  KEY `idx_ucr_created_unit` (`created_unit_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `signup_intention` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `unit_id` BIGINT NOT NULL,
  `athlete_id` BIGINT NOT NULL,
  `event_id` BIGINT NOT NULL,
  `contest_group_id` BIGINT NOT NULL,
  `item` VARCHAR(255) NOT NULL,
  `signup_type` VARCHAR(20) NOT NULL DEFAULT 'individual',
  `participant_name` VARCHAR(120) NULL,
  `status` VARCHAR(20) NOT NULL DEFAULT 'pending',
  `reject_reason` VARCHAR(255) NULL,
  `reviewer_id` BIGINT NULL,
  `reviewed_at` DATETIME NULL,
  `converted_signup_id` BIGINT NULL,
  `converted_at` DATETIME NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_si_user_status` (`user_id`, `status`),
  KEY `idx_si_unit_event_status` (`unit_id`, `event_id`, `status`),
  KEY `idx_si_athlete_event` (`athlete_id`, `event_id`),
  KEY `idx_si_converted_signup` (`converted_signup_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
