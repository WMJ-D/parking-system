USE parking_system;

-- 操作日志补充请求审计字段（已存在的列会报 1060，可忽略）
ALTER TABLE logs
  ADD COLUMN method VARCHAR(10) NOT NULL DEFAULT '' COMMENT 'HTTP 方法' AFTER detail,
  ADD COLUMN path VARCHAR(300) NOT NULL DEFAULT '' COMMENT '接口路径' AFTER method,
  ADD COLUMN query_string VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '查询参数' AFTER path,
  ADD COLUMN request_body MEDIUMTEXT NULL COMMENT '请求体(已脱敏)' AFTER query_string,
  ADD COLUMN response_code INT NULL COMMENT 'HTTP 状态码' AFTER request_body,
  ADD COLUMN response_body MEDIUMTEXT NULL COMMENT '响应体(已脱敏)' AFTER response_code,
  ADD COLUMN ip VARCHAR(64) NOT NULL DEFAULT '' AFTER response_body,
  ADD COLUMN user_agent VARCHAR(400) NOT NULL DEFAULT '' AFTER ip,
  ADD COLUMN duration_ms INT NULL COMMENT '耗时毫秒' AFTER user_agent,
  ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT '' COMMENT 'success/fail' AFTER duration_ms;

ALTER TABLE login_logs
  ADD COLUMN method VARCHAR(10) NOT NULL DEFAULT '' AFTER detail,
  ADD COLUMN path VARCHAR(300) NOT NULL DEFAULT '' AFTER method,
  ADD COLUMN query_string VARCHAR(1000) NOT NULL DEFAULT '' AFTER path,
  ADD COLUMN request_body TEXT NULL AFTER query_string,
  ADD COLUMN response_code INT NULL AFTER request_body,
  ADD COLUMN response_body TEXT NULL AFTER response_code,
  ADD COLUMN duration_ms INT NULL AFTER response_body;
