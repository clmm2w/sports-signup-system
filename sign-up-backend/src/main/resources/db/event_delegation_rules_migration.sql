-- Event-level delegation rules and participant delegation assignment.
-- Existing participants remain in delegation 1.

CREATE TABLE IF NOT EXISTS `event_delegation_rule` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `delegation_no` int NOT NULL,
  `max_athletes` int DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_event_delegation_rule` (`event_id`, `delegation_no`),
  CONSTRAINT `event_delegation_rule_ibfk_1`
    FOREIGN KEY (`event_id`) REFERENCES `event` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET @has_delegation_no := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'signup_participant'
    AND COLUMN_NAME = 'delegation_no'
);
SET @add_delegation_no_sql := IF(
  @has_delegation_no = 0,
  'ALTER TABLE `signup_participant` ADD COLUMN `delegation_no` int NOT NULL DEFAULT 1 AFTER `signup_id`',
  'SELECT 1'
);
PREPARE add_delegation_no_stmt FROM @add_delegation_no_sql;
EXECUTE add_delegation_no_stmt;
DEALLOCATE PREPARE add_delegation_no_stmt;

SET @has_delegation_index := (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'signup_participant'
    AND INDEX_NAME = 'idx_signup_participant_delegation'
);
SET @add_delegation_index_sql := IF(
  @has_delegation_index = 0,
  'ALTER TABLE `signup_participant` ADD INDEX `idx_signup_participant_delegation` (`signup_id`, `delegation_no`)',
  'SELECT 1'
);
PREPARE add_delegation_index_stmt FROM @add_delegation_index_sql;
EXECUTE add_delegation_index_stmt;
DEALLOCATE PREPARE add_delegation_index_stmt;
