-- Keep database-backed AI answers aligned with the approved signup re-edit workflow.
-- Preserve any administrator-customized answer by only replacing the original seeded text.

UPDATE `ai_knowledge`
SET `content` =
    '草稿、待审核、被驳回、已撤回和审核通过的报名都可以进入修改；已通过报名重新提交后会回到待审核状态。是否还能提交以赛事报名时间为准。',
    `updated_at` = NOW()
WHERE `source_key` = 'signup-edit'
  AND `content` =
      '草稿可以继续填写；待审核、被驳回或已撤回的报名可以进入修改后重新提交；审核通过的报名不能修改。是否还能提交还要以赛事报名时间为准。';
