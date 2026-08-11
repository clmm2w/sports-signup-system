-- 账号实名身份变更审计（增量迁移，生产执行前须先备份 sport_event）。
-- 本脚本只新增审计表，不修改现有账号、运动员、报名或绑定数据。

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

-- 上线前只读检查：结果应为空。若有结果，先核验后再处理，切勿批量覆盖账号。
SELECT `id`, `username`, `id_card`, `identity_type`, `issuing_country`
FROM `user`
WHERE `username` REGEXP '^[0-9]{17}[0-9X]$'
  AND `id_card` IS NOT NULL
  AND `id_card` <> `username`;

-- 上线前只读检查：身份证样式用户名不得占用其他账号的实名证件号。
SELECT credential_user.`id` AS `username_owner_id`, credential_user.`username`,
       identity_user.`id` AS `identity_owner_id`, identity_user.`id_card`
FROM `user` credential_user
JOIN `user` identity_user
  ON identity_user.`id_card` = credential_user.`username`
 AND identity_user.`id` <> credential_user.`id`
WHERE credential_user.`username` REGEXP '^[0-9]{17}[0-9X]$';
