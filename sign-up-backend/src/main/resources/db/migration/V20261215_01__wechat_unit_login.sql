-- Production migration. Apply before enabling WeChat login.
CREATE TABLE IF NOT EXISTS user_wechat_binding (
  appid VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  openid VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  user_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (appid, openid),
  UNIQUE KEY uk_app_user (appid, user_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS wechat_login_ticket (
  digest BINARY(32) PRIMARY KEY,
  appid VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  openid VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  phone VARCHAR(20),
  expires_at DATETIME NOT NULL,
  KEY idx_ticket_expiry (expires_at)
) ENGINE=InnoDB;
