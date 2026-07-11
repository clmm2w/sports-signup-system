-- Add one optional event regulation PDF per event.
-- Apply to the local sport_event database only for this change.
ALTER TABLE `event`
  ADD COLUMN `regulation_object_key` varchar(500) NULL DEFAULT NULL AFTER `order_book_path`,
  ADD COLUMN `regulation_file_name` varchar(255) NULL DEFAULT NULL AFTER `regulation_object_key`,
  ADD COLUMN `regulation_file_size` bigint NULL DEFAULT NULL AFTER `regulation_file_name`,
  ADD COLUMN `regulation_uploaded_at` datetime NULL DEFAULT NULL AFTER `regulation_file_size`;
