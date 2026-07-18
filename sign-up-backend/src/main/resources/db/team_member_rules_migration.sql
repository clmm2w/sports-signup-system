-- Local/idempotent migration for team member count rules.

SET @has_min_members := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'contest_group_item' AND COLUMN_NAME = 'min_members'
);
SET @sql := IF(@has_min_members = 0,
  'ALTER TABLE `contest_group_item` ADD COLUMN `min_members` int DEFAULT NULL AFTER `item_name`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_max_members := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'contest_group_item' AND COLUMN_NAME = 'max_members'
);
SET @sql := IF(@has_max_members = 0,
  'ALTER TABLE `contest_group_item` ADD COLUMN `max_members` int DEFAULT NULL AFTER `min_members`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_min_male := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'contest_group_item' AND COLUMN_NAME = 'min_male'
);
SET @sql := IF(@has_min_male = 0,
  'ALTER TABLE `contest_group_item` ADD COLUMN `min_male` int DEFAULT NULL AFTER `max_members`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_max_male := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'contest_group_item' AND COLUMN_NAME = 'max_male'
);
SET @sql := IF(@has_max_male = 0,
  'ALTER TABLE `contest_group_item` ADD COLUMN `max_male` int DEFAULT NULL AFTER `min_male`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_min_female := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'contest_group_item' AND COLUMN_NAME = 'min_female'
);
SET @sql := IF(@has_min_female = 0,
  'ALTER TABLE `contest_group_item` ADD COLUMN `min_female` int DEFAULT NULL AFTER `max_male`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_max_female := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'contest_group_item' AND COLUMN_NAME = 'max_female'
);
SET @sql := IF(@has_max_female = 0,
  'ALTER TABLE `contest_group_item` ADD COLUMN `max_female` int DEFAULT NULL AFTER `min_female`',
  'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Taekwondo team combat: mixed team, 2 male and 1-2 female, total 3-4.
UPDATE contest_group_item cgi
INNER JOIN contest_group cg ON cg.id = cgi.contest_group_id
INNER JOIN contest c ON c.id = cg.contest_id
SET
  cgi.min_members = COALESCE(cgi.min_members, 3),
  cgi.max_members = COALESCE(cgi.max_members, 4),
  cgi.min_male = COALESCE(cgi.min_male, 2),
  cgi.max_male = COALESCE(cgi.max_male, 2),
  cgi.min_female = COALESCE(cgi.min_female, 1),
  cgi.max_female = COALESCE(cgi.max_female, 2)
WHERE c.project_code = 9
  AND cgi.signup_type = 'team'
  AND cgi.gender_scope = 'all'
  AND (
    cgi.item_name LIKE '%混合团体竞技%'
    OR (cgi.item_name LIKE '%2名男子%' AND cgi.item_name LIKE '%女子仅报一人%')
  );

-- Taekwondo poomsae team: same-gender teams are exactly 3 members.
UPDATE contest_group_item cgi
INNER JOIN contest_group cg ON cg.id = cgi.contest_group_id
INNER JOIN contest c ON c.id = cg.contest_id
SET
  cgi.min_members = COALESCE(cgi.min_members, 3),
  cgi.max_members = COALESCE(cgi.max_members, 3),
  cgi.min_male = COALESCE(cgi.min_male, 3),
  cgi.max_male = COALESCE(cgi.max_male, 3),
  cgi.min_female = COALESCE(cgi.min_female, 0),
  cgi.max_female = COALESCE(cgi.max_female, 0)
WHERE c.project_code = 11
  AND cgi.signup_type = 'team'
  AND cgi.gender_scope = 'male';

UPDATE contest_group_item cgi
INNER JOIN contest_group cg ON cg.id = cgi.contest_group_id
INNER JOIN contest c ON c.id = cg.contest_id
SET
  cgi.min_members = COALESCE(cgi.min_members, 3),
  cgi.max_members = COALESCE(cgi.max_members, 3),
  cgi.min_male = COALESCE(cgi.min_male, 0),
  cgi.max_male = COALESCE(cgi.max_male, 0),
  cgi.min_female = COALESCE(cgi.min_female, 3),
  cgi.max_female = COALESCE(cgi.max_female, 3)
WHERE c.project_code = 11
  AND cgi.signup_type = 'team'
  AND cgi.gender_scope = 'female';

-- Existing poomsae mixed-team items are kept, but only constrained to 3 total members.
UPDATE contest_group_item cgi
INNER JOIN contest_group cg ON cg.id = cgi.contest_group_id
INNER JOIN contest c ON c.id = cg.contest_id
SET
  cgi.min_members = COALESCE(cgi.min_members, 3),
  cgi.max_members = COALESCE(cgi.max_members, 3)
WHERE c.project_code = 11
  AND cgi.signup_type = 'team'
  AND cgi.gender_scope = 'all';
