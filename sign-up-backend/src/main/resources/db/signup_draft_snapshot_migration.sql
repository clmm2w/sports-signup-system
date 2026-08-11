-- Production-safe migration: store autosaved signup drafts without rewriting normalized signup rows.
CREATE TABLE IF NOT EXISTS `signup_draft` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `unit_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `payload_json` mediumtext NOT NULL,
  `content_hash` char(64) NOT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_signup_draft_event_unit` (`event_id`, `unit_id`),
  KEY `idx_signup_draft_user_updated` (`user_id`, `updated_at`),
  CONSTRAINT `fk_signup_draft_event` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_signup_draft_unit` FOREIGN KEY (`unit_id`) REFERENCES `unit` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_signup_draft_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
