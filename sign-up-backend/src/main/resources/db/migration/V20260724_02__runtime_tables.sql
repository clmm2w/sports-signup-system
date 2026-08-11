-- Reconcile every runtime table that was formerly maintained by ad-hoc local SQL scripts.
-- CREATE IF NOT EXISTS is intentionally non-destructive for explicitly baselined databases.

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

CREATE TABLE IF NOT EXISTS `event_unit_participation` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `event_id` BIGINT NOT NULL,
  `unit_id` BIGINT NOT NULL,
  `status` VARCHAR(20) NOT NULL DEFAULT 'confirmed',
  `confirmed_by` BIGINT NULL,
  `confirmed_at` DATETIME NULL,
  `cancelled_by` BIGINT NULL,
  `cancelled_at` DATETIME NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_eup_event_unit` (`event_id`, `unit_id`),
  KEY `idx_eup_event_status` (`event_id`, `status`),
  KEY `idx_eup_unit_status` (`unit_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `project_catalog` (
  `code` int NOT NULL,
  `name` varchar(100) COLLATE utf8mb4_unicode_ci NOT NULL,
  `signup_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'individual',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`code`) USING BTREE,
  UNIQUE KEY `uk_project_catalog_name` (`name`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `badge_export_task` (
  `id` char(36) NOT NULL,
  `event_id` bigint NOT NULL,
  `creator_user_id` bigint NOT NULL,
  `request_json` text NOT NULL,
  `snapshot_json` mediumtext NOT NULL,
  `content_hash` char(64) NOT NULL,
  `active_key` char(64) DEFAULT NULL,
  `status` varchar(20) NOT NULL,
  `stage` varchar(40) NOT NULL,
  `progress` int NOT NULL DEFAULT 0,
  `total_badges` int NOT NULL DEFAULT 0,
  `completed_badges` int NOT NULL DEFAULT 0,
  `skipped_photo_count` int NOT NULL DEFAULT 0,
  `object_key` varchar(500) DEFAULT NULL,
  `file_name` varchar(255) DEFAULT NULL,
  `file_size` bigint DEFAULT NULL,
  `error_message` varchar(500) DEFAULT NULL,
  `expires_at` datetime DEFAULT NULL,
  `started_at` datetime DEFAULT NULL,
  `completed_at` datetime DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_badge_export_active_key` (`active_key`),
  KEY `idx_badge_export_creator_event_created` (`creator_user_id`, `event_id`, `created_at`),
  KEY `idx_badge_export_status_created` (`status`, `created_at`),
  KEY `idx_badge_export_expires_at` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `user_identity_change_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `old_identity_type` VARCHAR(32) NULL,
  `old_issuing_country` CHAR(2) NULL,
  `old_id_card` VARCHAR(50) NULL,
  `new_identity_type` VARCHAR(32) NULL,
  `new_issuing_country` CHAR(2) NULL,
  `new_id_card` VARCHAR(50) NULL,
  `released_binding_count` INT NOT NULL DEFAULT 0,
  `reason` VARCHAR(255) NOT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_uicl_user_created` (`user_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
