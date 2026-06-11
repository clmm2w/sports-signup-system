-- 报名意向改造与单位确认参赛迁移脚本
-- 本脚本仅用于本地库导入；生产库上线前需另行评审和备份。

ALTER TABLE `signup_intention`
  MODIFY COLUMN `contest_group_id` BIGINT NULL,
  MODIFY COLUMN `item` VARCHAR(255) NULL;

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
