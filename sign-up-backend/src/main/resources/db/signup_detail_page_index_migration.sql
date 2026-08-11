-- Production-safe incremental index for the paged signup-detail query.
-- Safe to rerun after a partial deployment.
SET @signup_detail_page_index_exists = (
  SELECT COUNT(*)
  FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'signup'
    AND index_name = 'idx_signup_event_status_id'
);
SET @signup_detail_page_index_sql = IF(
  @signup_detail_page_index_exists = 0,
  'CREATE INDEX idx_signup_event_status_id ON signup (event_id, status, id)',
  'SELECT 1'
);
PREPARE signup_detail_page_index_stmt FROM @signup_detail_page_index_sql;
EXECUTE signup_detail_page_index_stmt;
DEALLOCATE PREPARE signup_detail_page_index_stmt;
