-- =====================================================================
-- 美甲管理台「手部校准」演示数据 seed（dev-only，可重复执行）
-- 目标租户：tenant_id = '000000'
-- 用途：让管理端「手部校准」审核页能加载出真实手部照片（而非占位/空图）。
-- 照片二进制由 tools/upload-hand-photos.ps1 上传至 MinIO bucket `ruoyi` 的
--       nail/hand-photo/demo/<photoId>.jpg；本脚本写入对应的元数据。
-- 编号约定：
--   810000000000000305/306/307  新增手部档案（295/296 已存在，本脚本补齐 measurement_id）
--   810000000000000311/312/313  测量集（299/300 已存在）
--   812000000000000001..010     手部对象(=照片 id)，与上传脚本产出的清单一一对应
--   811600000000000001..005     同意事件序列；811700000000000001..005 同意记录
-- 幂等：全部 INSERT ... ON DUPLICATE KEY UPDATE，重复执行结果一致。
-- 依赖顺序：consent -> profile -> measurement -> measurement_size -> object -> photo。
-- 注意：nail_hand_photo.id 与 nail_hand_object.id 同值；photo 有 FK 指向 object 与 profile。
-- 前置（运行时必需，见文件末「OSS 访问策略」）：
--   OssHandProfileStorage.requirePrivate() 要求默认 OSS 配置 access_policy='0'(PRIVATE)，
--   否则 GET /nail/hand-profiles/photos/{id} 会抛 IllegalStateException。
-- =====================================================================
SET NAMES utf8mb4;

-- ---------- 0) 消费者照片授权同意（HAND_PHOTO + ACCEPT） ----------
-- 必须与「当前生效协议」一致：agreement_type='HAND_PHOTO' 的最新协议 id = 8300000000000000003，
-- 且 decision 取值 ACCEPT（ConsumerConsentService.state 判定），否则 requirePhotoConsent 抛错。
INSERT INTO nail_consumer_consent
 (id, event_sequence, consumer_id, tenant_id, agreement_type, agreement_id, decision, request_id,
  request_hash, channel, network_cipher, user_agent, create_time) VALUES
 (811700000000000001, 811600000000000001, 9900003, '000000', 'HAND_PHOTO', 8300000000000000003, 'ACCEPT', 'demo-consent-0001', REPEAT('c',64), 'WECOM',       'AES1:ZGVtby1uZXR3b3JrLWNpcGhlci0wMDE=', 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148', NOW() - INTERVAL 9 DAY),
 (811700000000000002, 811600000000000002, 9900004, '000000', 'HAND_PHOTO', 8300000000000000003, 'ACCEPT', 'demo-consent-0002', REPEAT('c',64), 'DOUYIN',      'AES1:ZGVtby1uZXR3b3JrLWNpcGhlci0wMDI=', 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148', NOW() - INTERVAL 8 DAY),
 (811700000000000003, 811600000000000003, 9900007, '000000', 'HAND_PHOTO', 8300000000000000003, 'ACCEPT', 'demo-consent-0003', REPEAT('c',64), 'WECOM',       'AES1:ZGVtby1uZXR3b3JrLWNpcGhlci0wMDM=', 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36', NOW() - INTERVAL 6 DAY),
 (811700000000000004, 811600000000000004, 9900008, '000000', 'HAND_PHOTO', 8300000000000000003, 'ACCEPT', 'demo-consent-0004', REPEAT('c',64), 'DOUYIN',      'AES1:ZGVtby1uZXR3b3JrLWNpcGhlci0wMDQ=', 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148', NOW() - INTERVAL 4 DAY),
 (811700000000000005, 811600000000000005, 9900009, '000000', 'HAND_PHOTO', 8300000000000000003, 'ACCEPT', 'demo-consent-0005', REPEAT('c',64), 'MEITUAN',     'AES1:ZGVtby1uZXR3b3JrLWNpcGhlci0wMDU=', 'Mozilla/5.0 (Linux; Android 13; SM-S9110) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0 Mobile Safari/537.36', NOW() - INTERVAL 2 DAY)
ON DUPLICATE KEY UPDATE decision = VALUES(decision), agreement_id = VALUES(agreement_id), create_time = VALUES(create_time);

-- ---------- 1) 手部档案（status=SUBMITTED 才会出现在审核队列；consumer 必须 ACTIVE） ----------
-- 295/296 由 seed-demo-data.sql 创建（consumers 9900003/9900004），此处补齐 measurement_id。
INSERT INTO nail_hand_profile
 (id, tenant_id, consumer_id, status, version, measurement_id, candidate_version_id, confirmed_version_id, create_time) VALUES
 (810000000000000305, '000000', 9900007, 'SUBMITTED', 1, 810000000000000311, NULL, NULL, NOW() - INTERVAL 6 DAY),
 (810000000000000306, '000000', 9900008, 'SUBMITTED', 1, 810000000000000312, NULL, NULL, NOW() - INTERVAL 4 DAY),
 (810000000000000307, '000000', 9900009, 'SUBMITTED', 1, 810000000000000313, NULL, NULL, NOW() - INTERVAL 2 DAY)
ON DUPLICATE KEY UPDATE status = VALUES(status), measurement_id = VALUES(measurement_id);

-- ---------- 2) 测量集（source 仅 KIT/STORE；recorded_by=1 表示门店操作员录入） ----------
INSERT INTO nail_hand_measurement
 (id, tenant_id, profile_id, source, recorded_by) VALUES
 (810000000000000299, '000000', 810000000000000295, 'STORE', 1),
 (810000000000000300, '000000', 810000000000000296, 'KIT',   1),
 (810000000000000311, '000000', 810000000000000305, 'STORE', 1),
 (810000000000000312, '000000', 810000000000000306, 'KIT',   1),
 (810000000000000313, '000000', 810000000000000307, 'STORE', 1)
ON DUPLICATE KEY UPDATE source = VALUES(source);

UPDATE nail_hand_profile SET measurement_id = 810000000000000299 WHERE tenant_id = '000000' AND id = 810000000000000295;
UPDATE nail_hand_profile SET measurement_id = 810000000000000300 WHERE tenant_id = '000000' AND id = 810000000000000296;

-- ---------- 3) 十指尺寸（拇指宽 16~20mm、小指宽 8~11mm、长 25~45mm，保留 1 位小数） ----------
INSERT INTO nail_hand_measurement_size (measurement_id, finger, width_mm, length_mm) VALUES
 -- 299 · 张嘉琳
 (810000000000000299, 'LEFT_THUMB',   18.4, 32.5), (810000000000000299, 'LEFT_INDEX',   13.2, 38.6),
 (810000000000000299, 'LEFT_MIDDLE',  12.8, 41.2), (810000000000000299, 'LEFT_RING',    12.1, 38.9),
 (810000000000000299, 'LEFT_LITTLE',   9.3, 30.4), (810000000000000299, 'RIGHT_THUMB',  18.6, 33.1),
 (810000000000000299, 'RIGHT_INDEX',  13.4, 39.0), (810000000000000299, 'RIGHT_MIDDLE', 13.0, 41.6),
 (810000000000000299, 'RIGHT_RING',   12.3, 39.2), (810000000000000299, 'RIGHT_LITTLE',  9.5, 30.8),
 -- 300 · 周雨桐
 (810000000000000300, 'LEFT_THUMB',   17.9, 31.8), (810000000000000300, 'LEFT_INDEX',   12.9, 37.4),
 (810000000000000300, 'LEFT_MIDDLE',  12.5, 40.1), (810000000000000300, 'LEFT_RING',    11.8, 37.7),
 (810000000000000300, 'LEFT_LITTLE',   9.0, 29.6), (810000000000000300, 'RIGHT_THUMB',  18.1, 32.2),
 (810000000000000300, 'RIGHT_INDEX',  13.1, 37.9), (810000000000000300, 'RIGHT_MIDDLE', 12.7, 40.5),
 (810000000000000300, 'RIGHT_RING',   12.0, 38.1), (810000000000000300, 'RIGHT_LITTLE',  9.2, 30.0),
 -- 311 · 林知夏（手型偏小）
 (810000000000000311, 'LEFT_THUMB',   16.8, 30.2), (810000000000000311, 'LEFT_INDEX',   11.9, 35.4),
 (810000000000000311, 'LEFT_MIDDLE',  11.6, 38.0), (810000000000000311, 'LEFT_RING',    10.9, 35.6),
 (810000000000000311, 'LEFT_LITTLE',   8.4, 27.8), (810000000000000311, 'RIGHT_THUMB',  17.0, 30.6),
 (810000000000000311, 'RIGHT_INDEX',  12.1, 35.9), (810000000000000311, 'RIGHT_MIDDLE', 11.8, 38.4),
 (810000000000000311, 'RIGHT_RING',   11.1, 36.0), (810000000000000311, 'RIGHT_LITTLE',  8.6, 28.2),
 -- 312 · 许静怡
 (810000000000000312, 'LEFT_THUMB',   19.2, 34.0), (810000000000000312, 'LEFT_INDEX',   13.8, 40.2),
 (810000000000000312, 'LEFT_MIDDLE',  13.4, 42.8), (810000000000000312, 'LEFT_RING',    12.6, 40.3),
 (810000000000000312, 'LEFT_LITTLE',   9.8, 31.6), (810000000000000312, 'RIGHT_THUMB',  19.4, 34.4),
 (810000000000000312, 'RIGHT_INDEX',  14.0, 40.6), (810000000000000312, 'RIGHT_MIDDLE', 13.6, 43.1),
 (810000000000000312, 'RIGHT_RING',   12.8, 40.7), (810000000000000312, 'RIGHT_LITTLE', 10.0, 32.0),
 -- 313 · 何若薇
 (810000000000000313, 'LEFT_THUMB',   18.8, 33.3), (810000000000000313, 'LEFT_INDEX',   13.5, 39.4),
 (810000000000000313, 'LEFT_MIDDLE',  13.1, 41.9), (810000000000000313, 'LEFT_RING',    12.4, 39.5),
 (810000000000000313, 'LEFT_LITTLE',   9.6, 31.0), (810000000000000313, 'RIGHT_THUMB',  19.0, 33.7),
 (810000000000000313, 'RIGHT_INDEX',  13.7, 39.8), (810000000000000313, 'RIGHT_MIDDLE', 13.3, 42.3),
 (810000000000000313, 'RIGHT_RING',   12.6, 39.9), (810000000000000313, 'RIGHT_LITTLE',  9.8, 31.4)
ON DUPLICATE KEY UPDATE width_mm = VALUES(width_mm), length_mm = VALUES(length_mm);

-- ---------- 4) 手部对象（ACTIVE 且未过期；expires_at 与 Java support.now()=UTC 对齐） ----------
INSERT INTO nail_hand_object
 (id, tenant_id, consumer_id, object_key, status, expires_at, deleted_time) VALUES
 (812000000000000001, '000000', 9900003, 'nail/hand-photo/demo/812000000000000001.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL),
 (812000000000000002, '000000', 9900003, 'nail/hand-photo/demo/812000000000000002.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL),
 (812000000000000003, '000000', 9900004, 'nail/hand-photo/demo/812000000000000003.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL),
 (812000000000000004, '000000', 9900004, 'nail/hand-photo/demo/812000000000000004.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL),
 (812000000000000005, '000000', 9900007, 'nail/hand-photo/demo/812000000000000005.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL),
 (812000000000000006, '000000', 9900007, 'nail/hand-photo/demo/812000000000000006.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL),
 (812000000000000007, '000000', 9900008, 'nail/hand-photo/demo/812000000000000007.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL),
 (812000000000000008, '000000', 9900008, 'nail/hand-photo/demo/812000000000000008.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL),
 (812000000000000009, '000000', 9900009, 'nail/hand-photo/demo/812000000000000009.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL),
 (812000000000000010, '000000', 9900009, 'nail/hand-photo/demo/812000000000000010.jpg', 'ACTIVE', UTC_TIMESTAMP(3) + INTERVAL 30 DAY, NULL)
ON DUPLICATE KEY UPDATE object_key = VALUES(object_key), status = 'ACTIVE', expires_at = VALUES(expires_at), deleted_time = NULL;

-- ---------- 5) 手部照片元数据（sha256/尺寸/字节数与 MinIO 对象一致，由上传脚本实测产出） ----------
INSERT INTO nail_hand_photo
 (id, tenant_id, profile_id, hand_side, active, sha256, byte_size, width, height, quality_hint) VALUES
 (812000000000000001, '000000', 810000000000000295, 'LEFT',  1, '069a97980da8a836c9a76fa256e1dd12bfc35b84c09a466da0c4cd42dd7a3dc6', 114173, 900, 1066, '光线均匀、指甲完整清晰，无 EXIF'),
 (812000000000000002, '000000', 810000000000000295, 'RIGHT', 1, '93b5ed4c38e35f0733031b745a9784aa3ee68fdcdae03e3b0171c75b1ee2e23d',  54888, 900,  675, '背景干净、五指并拢，建议补充侧面角度'),
 (812000000000000003, '000000', 810000000000000296, 'LEFT',  1, 'df163c8ba98398e0f9755688cd3a2949dd38fbb7a789bd573af6b189f4f4516b',  55865, 900,  600, '光线均匀、指甲完整清晰，无 EXIF'),
 (812000000000000004, '000000', 810000000000000296, 'RIGHT', 1, 'e0ae91dfd6444c2122a4e419094b93faf367a810f51100c2d203700edb0fdf08', 102069, 900, 1601, '竖构图，甲面带反光，测量时可忽略高光'),
 (812000000000000005, '000000', 810000000000000305, 'LEFT',  1, '96218c4ea3bdcc8476eddcb4ee66948eae21b1fd6af08bf13fdc9f3828a55c2d',  36757, 900,  675, '手型偏小，宽度测量以甲根为准'),
 (812000000000000006, '000000', 810000000000000305, 'RIGHT', 1, '80a43bab071a9fc7ab3d18696c37163c29599018e573fe1d9c8f3776e889faaf', 100165, 900,  900, '背景干净、五指并拢，无 EXIF'),
 (812000000000000007, '000000', 810000000000000306, 'LEFT',  1, '98be3094762939f49b66a6da1127fcea45b0a3afcfdd723bce8661c1f63a6228',  48137, 900,  675, '光线均匀、指甲完整清晰，无 EXIF'),
 (812000000000000008, '000000', 810000000000000306, 'RIGHT', 1, '52a9477623ddb9e62965b9e5b5c131523e32f33069e3a22956a14d8db24d46bc', 100414, 900, 1553, '竖构图，甲面带反光，测量时可忽略高光'),
 (812000000000000009, '000000', 810000000000000307, 'LEFT',  1, '454ec3610818feb824ea8c14d3bc249715c4cc7f9942bc18c18a93a4ce1b0c9f', 109597, 900, 1347, '光线均匀、指甲完整清晰，无 EXIF'),
 (812000000000000010, '000000', 810000000000000307, 'RIGHT', 1, '6ffddba4fdbec31f5816aed301ac9ad03b4599c246d56fd76ae26bb06e658a78',  84791, 900, 1203, '背景干净、五指并拢，建议补充侧面角度')
ON DUPLICATE KEY UPDATE profile_id = VALUES(profile_id), hand_side = VALUES(hand_side), active = 1,
  sha256 = VALUES(sha256), byte_size = VALUES(byte_size), width = VALUES(width), height = VALUES(height),
  quality_hint = VALUES(quality_hint);

-- =====================================================================
-- 6) OSS 访问策略（运行时前置，不是演示数据）
--    HandProfileStorage.requirePrivate() 要求默认配置为 PRIVATE，否则照片接口 500。
--    下面把默认配置（config_key='minio'）切到 PRIVATE，并清掉 Redis 缓存以避免旧值生效：
--      docker exec ruoyi-ai-redis redis-cli DEL 'global:sys_oss_config'
--      docker exec ruoyi-ai-redis redis-cli DEL 'global:sys_oss:default_config'
--    执行本段后需重新登录/刷新，OssFactory 会重新读取配置（PUBLIC 时照片接口会抛
--    IllegalStateException: Hand photos require private object storage）。
-- =====================================================================
UPDATE sys_oss_config SET access_policy = '0' WHERE config_key = 'minio' AND access_policy <> '0';