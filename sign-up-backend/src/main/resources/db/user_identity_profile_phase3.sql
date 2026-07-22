-- 用户身份资料与导入运动员账号闭环迁移脚本
-- 本脚本仅用于本地库导入；生产库上线前需另行评审和备份。

ALTER TABLE `user`
  ADD COLUMN `real_name` VARCHAR(100) NULL AFTER `nickname`,
  ADD COLUMN `id_card` VARCHAR(50) NULL AFTER `phone`,
  ADD COLUMN `gender` VARCHAR(10) NULL AFTER `id_card`,
  ADD COLUMN `birthdate` DATE NULL AFTER `gender`;

ALTER TABLE `user`
  MODIFY COLUMN `phone` VARCHAR(20) NULL;

CREATE UNIQUE INDEX `uk_user_id_card` ON `user` (`id_card`);

UPDATE `user`
SET `real_name` = `nickname`
WHERE `real_name` IS NULL;
