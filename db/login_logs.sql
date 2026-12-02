USE parking_system;

CREATE TABLE IF NOT EXISTS login_logs (
  id INT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(50) NOT NULL DEFAULT '' COMMENT '登录账号',
  user_id INT NULL COMMENT '匹配到的用户ID',
  action VARCHAR(20) NOT NULL COMMENT 'login/logout/fail',
  status VARCHAR(20) NOT NULL COMMENT 'success/fail',
  ip VARCHAR(64) DEFAULT '',
  user_agent VARCHAR(400) DEFAULT '',
  detail VARCHAR(200) DEFAULT '',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_login_logs_time (created_at),
  INDEX idx_login_logs_user (username)
) COMMENT '登录日志';

-- 把历史上混在操作日志里的「登录系统」迁到登录日志，再从操作日志删除（幂等）
INSERT INTO login_logs (username, user_id, action, status, ip, user_agent, detail, created_at)
SELECT l.username, u.id, 'login', 'success', '', '', '由操作日志迁移', l.created_at
FROM logs l
LEFT JOIN users u ON u.username = l.username
WHERE l.action = '登录系统'
  AND NOT EXISTS (
    SELECT 1 FROM login_logs x
    WHERE x.username = l.username
      AND x.created_at = l.created_at
      AND x.action = 'login'
      AND x.detail = '由操作日志迁移'
  );

DELETE FROM logs WHERE action = '登录系统';
