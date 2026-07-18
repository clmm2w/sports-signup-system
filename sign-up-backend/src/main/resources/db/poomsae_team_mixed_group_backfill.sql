INSERT INTO contest_group_item (contest_group_id, signup_type, gender_scope, item_name, min_members, max_members, created_at, updated_at)
SELECT DISTINCT
  male.contest_group_id,
  'team',
  'all',
  male.item_name,
  3,
  3,
  NOW(),
  NOW()
FROM contest_group_item male
INNER JOIN contest_group_item female
  ON female.contest_group_id = male.contest_group_id
  AND female.signup_type = 'team'
  AND female.gender_scope = 'female'
  AND female.item_name = male.item_name
INNER JOIN contest_group cg
  ON cg.id = male.contest_group_id
INNER JOIN contest c
  ON c.id = cg.contest_id
LEFT JOIN contest_group_item existing
  ON existing.contest_group_id = male.contest_group_id
  AND existing.signup_type = 'team'
  AND existing.gender_scope = 'all'
  AND existing.item_name = male.item_name
WHERE c.project_code = 11
  AND male.signup_type = 'team'
  AND male.gender_scope = 'male'
  AND existing.id IS NULL;
