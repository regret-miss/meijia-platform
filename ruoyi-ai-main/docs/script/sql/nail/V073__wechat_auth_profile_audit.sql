-- V073: 微信小程序授权登录档案与后台记录扩展字段
-- 说明：在 nail_consumer_profile_ext 中补充微信授权状态、渠道、授权时间、最近登录时间、
-- 累计登录次数、脱敏 OpenID、协议版本与设备信息，配合既有 nail_consumer_identity 及
-- nail_consumer_login_log 为系统后台提供完整的微信授权用户管理与登录审计记录。
SET NAMES utf8mb4;

ALTER TABLE nail_consumer_profile_ext
  ADD COLUMN auth_status VARCHAR(24) NOT NULL DEFAULT 'GUEST' COMMENT '授权状态：WECHAT_AUTHORIZED/PHONE_AUTHORIZED/GUEST' AFTER skin_tone,
  ADD COLUMN auth_channel VARCHAR(32) NOT NULL DEFAULT '' COMMENT '授权渠道：WECHAT_MINI/WECHAT_MINI_DEV/SMS' AFTER auth_status,
  ADD COLUMN openid_masked VARCHAR(64) NOT NULL DEFAULT '' COMMENT '脱敏微信OpenID标识，不存明文' AFTER auth_channel,
  ADD COLUMN authorized_at DATETIME(3) NULL COMMENT '最近一次微信授权确认时间' AFTER openid_masked,
  ADD COLUMN last_login_at DATETIME(3) NULL COMMENT '最近一次登录时间' AFTER authorized_at,
  ADD COLUMN login_count INT NOT NULL DEFAULT 0 COMMENT '累计授权/登录次数' AFTER last_login_at,
  ADD COLUMN last_login_ip VARCHAR(64) NOT NULL DEFAULT '' COMMENT '脱敏来源IP或网络标识' AFTER login_count,
  ADD COLUMN device_info VARCHAR(128) NOT NULL DEFAULT '' COMMENT '客户端设备与系统信息' AFTER last_login_ip,
  ADD COLUMN agreed_terms_version VARCHAR(32) NOT NULL DEFAULT '' COMMENT '已同意的服务协议与隐私政策版本' AFTER device_info,
  ADD INDEX idx_profile_ext_auth_status (tenant_id, auth_status, last_login_at);
