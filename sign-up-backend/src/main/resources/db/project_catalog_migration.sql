CREATE TABLE IF NOT EXISTS `project_catalog` (
  `code` int NOT NULL,
  `name` varchar(100) COLLATE utf8mb4_unicode_ci NOT NULL,
  `signup_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'individual',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`code`) USING BTREE,
  UNIQUE KEY `uk_project_catalog_name` (`name`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO `project_catalog` (`code`, `name`, `signup_type`) VALUES
  (0, '跆拳道品势(PK)', 'individual'),
  (1, '跆拳道竞技(个人)', 'individual'),
  (2, '中国跤', 'individual'),
  (3, '国际跤', 'individual'),
  (4, '拳击', 'individual'),
  (5, '柔道', 'individual'),
  (6, '柔术', 'individual'),
  (7, '空手道', 'individual'),
  (8, '跆拳道品势(个人)', 'individual'),
  (9, '跆拳道竞技(团体)', 'team'),
  (10, '混双', 'mixed'),
  (11, '跆拳道品势(团体)', 'team'),
  (12, '跆拳道击破', 'individual'),
  (13, '跆拳道幼儿体适能', 'individual'),
  (14, '跆拳道舞', 'team'),
  (15, '电子竞速', 'individual');
