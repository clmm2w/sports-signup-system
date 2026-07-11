-- Allow athlete accounts created from unit roster entry/import to omit phone.
-- The existing UNIQUE index on `user`.`phone` is retained; MySQL permits multiple NULL values.
ALTER TABLE `user`
  MODIFY COLUMN `phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL;
