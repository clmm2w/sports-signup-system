-- Production-safe index for the high-frequency event/unit signup lookup.
SET @signup_lookup_index_exists = (
  SELECT COUNT(*)
  FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'signup'
    AND index_name = 'idx_signup_event_unit_id'
);
SET @signup_lookup_index_sql = IF(
  @signup_lookup_index_exists = 0,
  'CREATE INDEX idx_signup_event_unit_id ON signup (event_id, unit_id, id)',
  'SELECT 1'
);
PREPARE signup_lookup_index_stmt FROM @signup_lookup_index_sql;
EXECUTE signup_lookup_index_stmt;
DEALLOCATE PREPARE signup_lookup_index_stmt;
