-- V031 消费者平台身份、协议、独立同意、加密地址和隐私工单（未发布）。
-- 全局身份表不使用租户过滤；门店关系必须显式校验 tenant_id。
-- 升级：V030 后执行。无生产账号或合规协议种子数据。
-- 回滚：停用消费者入口和任务，备份后先按 merge_execution、merge_membership_item、merge_identity_item、merge_identity_batch、
-- merge_address_item、merge_address_batch、merge_action、merge_request、merge_proof_identity、merge_proof，
-- 再按 privacy_action、data_request、data_access、address、mutation、
-- consent、agreement、login_log、tenant、identity、consumer 顺序回退（均为 nail_consumer_ 前缀，agreement 除外）；
-- 身份表存在业务数据时禁止直接 DROP，应恢复发布前备份。sys_tenant 不修改。
SET NAMES utf8mb4;

CREATE TABLE nail_consumer (
    id BIGINT NOT NULL COMMENT '平台消费者ID，不使用后台用户ID',
    display_name VARCHAR(80) NOT NULL COMMENT '昵称',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED/MERGED/DELETED',
    version INT NOT NULL DEFAULT 0 COMMENT '并发版本',
    session_epoch BIGINT NOT NULL DEFAULT 0 COMMENT '持久化会话代数，撤销和恢复时只增不减',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id), KEY idx_consumer_status (status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='跨入口的消费者账户，平台级表';

CREATE TABLE nail_consumer_identity (
    id BIGINT NOT NULL COMMENT '身份ID',
    consumer_id BIGINT NULL COMMENT '所属消费者，仅在创建身份的事务内允许为空',
    identity_type VARCHAR(24) NOT NULL COMMENT 'PHONE/WECHAT_OPENID/WECHAT_UNIONID',
    app_id VARCHAR(80) NOT NULL COMMENT '已验证应用或微信开放平台命名空间',
    external_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '类型+应用+外部标识的HMAC唯一索引',
    external_cipher VARCHAR(1024) NOT NULL COMMENT '外部标识AES-GCM密文，不返回前端',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '绑定时间',
    PRIMARY KEY (id), UNIQUE KEY uk_identity_external (external_hash),
    KEY idx_identity_consumer (consumer_id, identity_type),
    CONSTRAINT fk_identity_consumer FOREIGN KEY (consumer_id) REFERENCES nail_consumer (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='经服务端验证的登录身份，平台级表';

CREATE TABLE nail_consumer_tenant (
    consumer_id BIGINT NOT NULL COMMENT '消费者ID',
    tenant_id VARCHAR(20) NOT NULL COMMENT '门店租户ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '加入时间',
    PRIMARY KEY (consumer_id, tenant_id), KEY idx_consumer_tenant (tenant_id, consumer_id),
    CONSTRAINT fk_consumer_tenant_owner FOREIGN KEY (consumer_id) REFERENCES nail_consumer (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消费者与门店的关系，无重复注册账户';

CREATE TABLE nail_consumer_login_log (
    id BIGINT NOT NULL COMMENT '审计ID',
    consumer_id BIGINT NULL COMMENT '操作消费者；未验证身份时为空',
    tenant_id VARCHAR(20) NULL COMMENT '访问租户；无效入口时为空',
    action VARCHAR(24) NOT NULL COMMENT 'LOGIN/BIND/LOGOUT/REFRESH',
    identity_type VARCHAR(24) NOT NULL COMMENT '经验证的身份类型',
    outcome_code VARCHAR(80) NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS或服务端错误码；不保存异常文本',
    request_id VARCHAR(64) NOT NULL COMMENT '请求追踪标识，不保存验证码',
    network_hash CHAR(64) NOT NULL COMMENT '来源地址HMAC，不保存明文IP',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发生时间',
    PRIMARY KEY (id), KEY idx_consumer_login (consumer_id, create_time, id),
    KEY idx_tenant_login (tenant_id, create_time, id), KEY idx_login_request (request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消费者身份审计，平台级按租户查询';

CREATE TABLE nail_agreement (
    id BIGINT NOT NULL COMMENT '不可变协议版本ID',
    publication_sequence BIGINT NOT NULL AUTO_INCREMENT COMMENT '数据库发布顺序，不依赖应用节点时钟',
    agreement_type VARCHAR(24) NOT NULL COMMENT 'TERMS/PRIVACY/HAND_PHOTO/MARKETING',
    version VARCHAR(40) NOT NULL COMMENT '面向用户的协议版本',
    title VARCHAR(160) NOT NULL COMMENT '协议标题',
    content MEDIUMTEXT NOT NULL COMMENT '协议纯文本，展示时不得作为HTML执行',
    content_hash CHAR(64) NOT NULL COMMENT '正文SHA256摘要',
    effective_from DATETIME(3) NOT NULL COMMENT 'UTC生效时间，由数据库写入',
    published_by BIGINT NOT NULL COMMENT '发布后台用户ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id), UNIQUE KEY uk_agreement_version (agreement_type, version),
    UNIQUE KEY uk_agreement_sequence (publication_sequence),
    KEY idx_agreement_current (agreement_type, publication_sequence)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='平台协议不可变版本，不允许覆盖已发布原文';

CREATE TABLE nail_consumer_consent (
    id BIGINT NOT NULL COMMENT '同意事件ID',
    event_sequence BIGINT NOT NULL AUTO_INCREMENT COMMENT '同一消费者经行锁串行写入后的事件顺序',
    consumer_id BIGINT NOT NULL COMMENT '同意消费者ID',
    tenant_id VARCHAR(20) NOT NULL COMMENT '操作时入口所属租户',
    agreement_type VARCHAR(24) NOT NULL COMMENT '独立同意类型',
    agreement_id BIGINT NULL COMMENT '同意时协议版本ID，撤回可为空',
    decision VARCHAR(12) NOT NULL COMMENT 'ACCEPT/WITHDRAW，历史事件仅追加',
    request_id VARCHAR(64) NOT NULL COMMENT '消费者作用域幂等请求号',
    request_hash CHAR(64) NOT NULL COMMENT '操作参数HMAC，检测幂等号被用于其他参数',
    channel VARCHAR(64) NOT NULL COMMENT '服务端解析的入口标识',
    network_cipher VARCHAR(512) NOT NULL COMMENT '来源地址AES-GCM密文',
    user_agent VARCHAR(512) NOT NULL COMMENT '客户端User-Agent留痕，不作为身份依据',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '操作时间',
    PRIMARY KEY (id), UNIQUE KEY uk_consent_sequence (event_sequence),
    UNIQUE KEY uk_consent_request (consumer_id, request_id),
    KEY idx_consent_current (consumer_id, agreement_type, event_sequence),
    KEY idx_consent_tenant (tenant_id, create_time, id),
    CONSTRAINT fk_consent_owner FOREIGN KEY (consumer_id) REFERENCES nail_consumer (id),
    CONSTRAINT fk_consent_agreement FOREIGN KEY (agreement_id) REFERENCES nail_agreement (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='协议及照片处理同意、撤回的不可变事件记录';

CREATE TABLE nail_consumer_mutation (
    consumer_id BIGINT NOT NULL COMMENT '消费者ID',
    request_id VARCHAR(64) NOT NULL COMMENT '同一消费者的写入请求唯一标识',
    operation VARCHAR(64) NOT NULL COMMENT '明确业务操作名称',
    request_hash CHAR(64) NOT NULL COMMENT '请求参数HMAC，不存业务明文',
    resource_id VARCHAR(32) NOT NULL COMMENT '已提交结果资源ID',
    result_version INT NOT NULL COMMENT '已提交结果版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '提交时间',
    PRIMARY KEY (consumer_id, request_id), KEY idx_mutation_resource (operation, resource_id),
    CONSTRAINT fk_mutation_consumer FOREIGN KEY (consumer_id) REFERENCES nail_consumer (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消费者操作幂等回执，不承载领域业务数据';

CREATE TABLE nail_consumer_address (
    id BIGINT NOT NULL COMMENT '地址ID',
    consumer_id BIGINT NOT NULL COMMENT '平台所有者ID',
    tenant_id VARCHAR(20) NOT NULL COMMENT '创建入口所属租户',
    payload_cipher TEXT NOT NULL COMMENT '收件人、电话、区域、详细地址和邮编的AES-GCM密文',
    is_default TINYINT NOT NULL DEFAULT 0 COMMENT '是否默认地址',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '已删除时清空密文',
    version INT NOT NULL DEFAULT 0 COMMENT '并发修改版本',
    default_owner BIGINT GENERATED ALWAYS AS (IF(is_default = 1 AND deleted = 0, consumer_id, NULL)) STORED COMMENT '每个消费者仅一条有效默认地址',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id), UNIQUE KEY uk_consumer_default_address (default_owner),
    KEY idx_address_owner (consumer_id, deleted, id), KEY idx_address_tenant (tenant_id, id),
    CONSTRAINT fk_address_consumer FOREIGN KEY (consumer_id) REFERENCES nail_consumer (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='加密的消费者地址簿，跨入口共用';

CREATE TABLE nail_consumer_data_access (
    id BIGINT NOT NULL COMMENT '敏感信息访问审计ID',
    consumer_id BIGINT NOT NULL COMMENT '资料所有者ID',
    tenant_id VARCHAR(20) NOT NULL COMMENT '操作入口租户',
    actor_type VARCHAR(20) NOT NULL COMMENT 'CONSUMER/STAFF/WORKER',
    actor_id BIGINT NOT NULL COMMENT '访问者或后台任务ID',
    resource_type VARCHAR(40) NOT NULL COMMENT '访问资源类型',
    resource_id BIGINT NOT NULL COMMENT '访问资源ID',
    purpose VARCHAR(64) NOT NULL COMMENT '受控访问用途，禁止填写原始隐私信息',
    request_id VARCHAR(64) NOT NULL COMMENT '请求追踪标识',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '访问时间',
    PRIMARY KEY (id), KEY idx_data_access_owner (consumer_id, create_time, id),
    KEY idx_data_access_actor (tenant_id, actor_type, actor_id, create_time),
    KEY idx_data_access_resource (resource_type, resource_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消费者敏感信息访问审计，与渠道用户审计独立';

CREATE TABLE nail_consumer_data_request (
    id BIGINT NOT NULL COMMENT '消费者隐私工单ID，与渠道主体工单分离',
    consumer_id BIGINT NOT NULL COMMENT '数据主体ID',
    tenant_id VARCHAR(20) NOT NULL COMMENT '申请入口的租户',
    request_type VARCHAR(12) NOT NULL COMMENT 'EXPORT/DELETE',
    status VARCHAR(20) NOT NULL COMMENT 'APPLIED/QUEUED/BLOCKED/COMPLETED/REJECTED/FAILED/EXPIRED',
    reason_cipher TEXT NOT NULL COMMENT '申请原因AES-GCM密文',
    receipt_hash CHAR(64) NOT NULL COMMENT '仅查询处理状态的回执令牌HMAC',
    receipt_cipher VARCHAR(256) NULL COMMENT '7天内向本人重放的回执令牌密文',
    receipt_expires DATETIME(3) NOT NULL COMMENT '回执UTC过期时间',
    result_cipher MEDIUMTEXT NULL COMMENT '限时导出文件的加密内容，不保存公开下载URL',
    result_hash CHAR(64) NULL COMMENT '导出或擦除前证据HMAC，仅保留摘要',
    result_expires DATETIME(3) NULL COMMENT '导出UTC过期时间',
    outcome VARCHAR(2000) NOT NULL DEFAULT '' COMMENT '受控结果代码或不可识别资源计数',
    attempts INT NOT NULL DEFAULT 0 COMMENT '失败重试次数',
    version INT NOT NULL DEFAULT 0 COMMENT '工单并发版本',
    next_attempt DATETIME(3) NOT NULL COMMENT 'UTC下次处理时间',
    create_time DATETIME(3) NOT NULL COMMENT 'UTC申请时间',
    completed_time DATETIME(3) NULL COMMENT 'UTC完成时间',
    active_key VARCHAR(80) GENERATED ALWAYS AS (IF(status IN ('APPLIED','QUEUED','BLOCKED'), CONCAT(consumer_id, ':', request_type), NULL)) STORED COMMENT '每人每类最多一个在途工单',
    PRIMARY KEY (id), UNIQUE KEY uk_privacy_active_request (active_key),
    KEY idx_consumer_privacy_owner (consumer_id, create_time, id),
    KEY idx_consumer_privacy_worker (status, next_attempt, id), KEY idx_consumer_privacy_review (tenant_id, status, id),
    CONSTRAINT fk_privacy_consumer FOREIGN KEY (consumer_id) REFERENCES nail_consumer (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消费者异步导出与审批删除工单';

CREATE TABLE nail_consumer_privacy_action (
    id BIGINT NOT NULL COMMENT '工单操作事件ID',
    data_request_id BIGINT NOT NULL COMMENT '隐私工单ID',
    actor_type VARCHAR(20) NOT NULL COMMENT 'CONSUMER/STAFF/WORKER',
    actor_id BIGINT NOT NULL COMMENT '消费者、员工或任务ID',
    action VARCHAR(40) NOT NULL COMMENT '提交、审批、处理和失败事件',
    reason_code VARCHAR(80) NOT NULL COMMENT '不包含隐私信息的受控原因代码',
    request_id VARCHAR(64) NOT NULL COMMENT '工单内操作幂等号',
    command_hash CHAR(64) NOT NULL COMMENT '操作参数摘要',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '操作时间',
    PRIMARY KEY (id), UNIQUE KEY uk_privacy_action_request (data_request_id, request_id),
    KEY idx_privacy_action_actor (actor_type, actor_id, create_time),
    CONSTRAINT fk_privacy_action_request FOREIGN KEY (data_request_id) REFERENCES nail_consumer_data_request (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消费者隐私申请的审批和执行轨迹';

CREATE TABLE nail_consumer_merge_proof (
    id BIGINT NOT NULL COMMENT '短期双身份验证凭证ID',
    requester_id BIGINT NOT NULL COMMENT '发起验证的当前消费者',
    verified_consumer_id BIGINT NOT NULL COMMENT '由服务端验证身份解析的账号',
    requester_epoch BIGINT NOT NULL COMMENT '请求人验证时会话代数',
    verified_epoch BIGINT NOT NULL COMMENT '被验证账号代数；合并或恢复后证明失效',
    tenant_id VARCHAR(20) NOT NULL COMMENT '发起入口租户',
    site_key VARCHAR(64) NOT NULL COMMENT '绑定入口',
    proof_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '随机凭证HMAC索引',
    token_cipher VARCHAR(512) NULL COMMENT '仅用于同请求重试，过期后清理',
    method VARCHAR(16) NOT NULL COMMENT 'PHONE/WECHAT',
    expires_at DATETIME(3) NOT NULL COMMENT '凭证失效时间UTC',
    consumed_by BIGINT NULL COMMENT '消费此凭证的合并工单ID',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '验证时间',
    PRIMARY KEY (id), UNIQUE KEY uk_merge_proof_hash (proof_hash),
    KEY idx_merge_proof_requester (requester_id, expires_at),
    KEY idx_merge_proof_verified (verified_consumer_id, id),
    CONSTRAINT fk_merge_proof_requester FOREIGN KEY (requester_id) REFERENCES nail_consumer (id),
    CONSTRAINT fk_merge_proof_verified FOREIGN KEY (verified_consumer_id) REFERENCES nail_consumer (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='新鲜验证凭证，不存验证码、OpenID或SessionKey';

CREATE TABLE nail_consumer_merge_proof_identity (
    proof_id BIGINT NOT NULL COMMENT '验证凭证ID',
    identity_id BIGINT NOT NULL COMMENT '验证时登录身份ID，不外键以允许隐私清理',
    external_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '身份HMAC快照，提交时重新核验归属',
    PRIMARY KEY (proof_id, identity_id),
    CONSTRAINT fk_merge_proof_identity FOREIGN KEY (proof_id) REFERENCES nail_consumer_merge_proof (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='微信OpenID与UnionID等验证证明集合';

CREATE TABLE nail_consumer_merge_request (
    id BIGINT NOT NULL COMMENT '合并工单ID',
    tenant_id VARCHAR(20) NOT NULL COMMENT '工单发起租户，后台显式隔离',
    site_key VARCHAR(64) NOT NULL COMMENT '发起入口',
    target_consumer_id BIGINT NOT NULL COMMENT '双证明核验后保留的账号',
    source_consumer_id BIGINT NOT NULL COMMENT '双证明核验后待并入的账号',
    target_proof_id BIGINT NOT NULL COMMENT '当前账号新鲜证明',
    source_proof_id BIGINT NOT NULL COMMENT '另一账号新鲜证明',
    target_epoch BIGINT NOT NULL COMMENT '提交时目标账号代数，执行前必须一致',
    source_epoch BIGINT NOT NULL COMMENT '提交时源账号代数，执行前必须一致',
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING_REVIEW' COMMENT 'PENDING_REVIEW/CANCELLED/REJECTED/EXPIRED/EXECUTED/ROLLED_BACK',
    review_reason VARCHAR(64) NULL COMMENT '受控人工处理原因',
    reviewed_by BIGINT NULL COMMENT '审核员工ID',
    expires_at DATETIME(3) NOT NULL COMMENT '工单验证授权失效时间UTC',
    version INT NOT NULL DEFAULT 0 COMMENT '状态乐观版本',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '申请时间',
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '状态更新时间',
    PRIMARY KEY (id), UNIQUE KEY uk_merge_target_proof (target_proof_id), UNIQUE KEY uk_merge_source_proof (source_proof_id),
    KEY idx_merge_request_review (tenant_id, status, id),
    KEY idx_merge_request_target (target_consumer_id, status, id), KEY idx_merge_request_source (source_consumer_id, status, id),
    KEY idx_merge_request_expiry (status, expires_at, id),
    CONSTRAINT fk_merge_request_target FOREIGN KEY (target_consumer_id) REFERENCES nail_consumer (id),
    CONSTRAINT fk_merge_request_source FOREIGN KEY (source_consumer_id) REFERENCES nail_consumer (id),
    CONSTRAINT ck_merge_different_consumers CHECK (target_consumer_id <> source_consumer_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='双身份验证后进入人工处理的合并申请，不直接迁移业务数据';

CREATE TABLE nail_consumer_merge_action (
    id BIGINT NOT NULL COMMENT '命令审计ID',
    actor_type VARCHAR(16) NOT NULL COMMENT 'CONSUMER/STAFF/WORKER',
    actor_id BIGINT NOT NULL COMMENT '经过认证的操作者',
    tenant_id VARCHAR(20) NOT NULL COMMENT '操作租户',
    request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '操作者作用域幂等号',
    operation VARCHAR(32) NOT NULL COMMENT 'ISSUE_PROOF/OPEN_REQUEST/CANCEL/REJECT/EXPIRE',
    payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '命令参数HMAC，无原始证明',
    resource_id BIGINT NULL COMMENT '同事务写入的结果资源ID',
    reason_code VARCHAR(64) NULL COMMENT '受控原因代码',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发生时间',
    PRIMARY KEY (id), UNIQUE KEY uk_merge_command (actor_type, actor_id, request_id),
    KEY idx_merge_action_resource (tenant_id, resource_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='身份合并专用命令回执及审计，不保存通用业务JSON';

CREATE TABLE nail_consumer_merge_address_batch (
    request_id BIGINT NOT NULL COMMENT '合并工单ID，地址迁移每工单最多一次',
    target_consumer_id BIGINT NOT NULL COMMENT '保留账号',
    source_consumer_id BIGINT NOT NULL COMMENT '并入账号',
    status VARCHAR(16) NOT NULL COMMENT 'APPLIED/ROLLED_BACK',
    moved_count INT NOT NULL COMMENT '实际迁移有效地址数',
    create_time DATETIME(3) NOT NULL COMMENT 'UTC迁移时间',
    rollback_time DATETIME(3) NULL COMMENT 'UTC回滚时间',
    PRIMARY KEY (request_id),
    KEY idx_merge_address_target (target_consumer_id, status),
    KEY idx_merge_address_source (source_consumer_id, status),
    CONSTRAINT fk_merge_address_request FOREIGN KEY (request_id) REFERENCES nail_consumer_merge_request (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='身份合并地址迁移结果，随主合并事务提交';

CREATE TABLE nail_consumer_merge_address_item (
    request_id BIGINT NOT NULL COMMENT '地址迁移批次和合并工单ID',
    address_id BIGINT NOT NULL COMMENT '地址ID，不加外键以支持隐私清理',
    original_owner BIGINT NOT NULL COMMENT '迁移前所属账号',
    original_default TINYINT NOT NULL COMMENT '迁移前默认地址标志',
    applied_version INT NOT NULL COMMENT '迁移后版本，回滚前必须一致',
    applied_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '迁移后所有者、密文、默认标志、租户及版本HMAC',
    PRIMARY KEY (request_id, address_id),
    CONSTRAINT fk_merge_address_item_batch FOREIGN KEY (request_id) REFERENCES nail_consumer_merge_address_batch (request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='地址迁移和保留条目的回滚证据，不存明文或额外密文副本';

CREATE TABLE nail_consumer_merge_identity_batch (
    request_id BIGINT NOT NULL COMMENT '合并工单ID，每工单最多一次身份迁移',
    target_consumer_id BIGINT NOT NULL COMMENT '保留账号',
    source_consumer_id BIGINT NOT NULL COMMENT '并入账号',
    status VARCHAR(16) NOT NULL COMMENT 'APPLIED/ROLLED_BACK',
    identity_count INT NOT NULL COMMENT '迁移的登录身份数',
    membership_count INT NOT NULL COMMENT '原始源账号门店关系数，含重叠关系',
    create_time DATETIME(3) NOT NULL COMMENT 'UTC迁移时间',
    rollback_time DATETIME(3) NULL COMMENT 'UTC回滚时间',
    PRIMARY KEY (request_id),
    KEY idx_merge_identity_target (target_consumer_id, status),
    KEY idx_merge_identity_source (source_consumer_id, status),
    CONSTRAINT fk_merge_identity_request FOREIGN KEY (request_id) REFERENCES nail_consumer_merge_request (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='身份与门店关系迁移结果，平台级随主事务提交';

CREATE TABLE nail_consumer_merge_identity_item (
    request_id BIGINT NOT NULL COMMENT '迁移工单和批次ID',
    identity_id BIGINT NOT NULL COMMENT '登录身份ID，不加外键以支持隐私清理',
    original_owner BIGINT NOT NULL COMMENT '原所有者',
    applied_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '迁移后身份全部字段的HMAC，不复制外部标识',
    PRIMARY KEY (request_id, identity_id),
    CONSTRAINT fk_merge_identity_item_batch FOREIGN KEY (request_id) REFERENCES nail_consumer_merge_identity_batch (request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录身份归属回滚证据，不保存OpenID或手机号副本';

CREATE TABLE nail_consumer_merge_membership_item (
    request_id BIGINT NOT NULL COMMENT '迁移工单和批次ID',
    original_owner BIGINT NOT NULL COMMENT '原所有者，区分两方重叠门店关系',
    tenant_id VARCHAR(20) NOT NULL COMMENT '关系所属租户，显式读取不受后台租户拦截',
    original_time DATETIME(3) NOT NULL COMMENT '原始UTC加入时间',
    PRIMARY KEY (request_id, original_owner, tenant_id),
    CONSTRAINT fk_merge_membership_item_batch FOREIGN KEY (request_id) REFERENCES nail_consumer_merge_identity_batch (request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门店关系归并与回滚明细，保留原始加入时间';

CREATE TABLE nail_consumer_merge_execution (
    request_id BIGINT NOT NULL COMMENT '合并工单ID，每工单执行一次',
    target_consumer_id BIGINT NOT NULL COMMENT '保留账号',
    source_consumer_id BIGINT NOT NULL COMMENT '并入账号',
    status VARCHAR(16) NOT NULL COMMENT 'APPLIED/ROLLED_BACK',
    target_version INT NOT NULL COMMENT '执行后目标活动版本，回滚前必须匹配',
    source_version INT NOT NULL COMMENT '执行后源账号活动版本，回滚前必须匹配',
    target_epoch BIGINT NOT NULL COMMENT '执行后目标会话代数，回滚只递增不恢复',
    source_epoch BIGINT NOT NULL COMMENT '执行后源账号会话代数，回滚只递增不恢复',
    assessment_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '执行时复核通过的审核摘要',
    create_time DATETIME(3) NOT NULL COMMENT 'UTC执行时间',
    rollback_time DATETIME(3) NULL COMMENT 'UTC回滚时间',
    PRIMARY KEY (request_id),
    KEY idx_merge_execution_target (target_consumer_id, status),
    KEY idx_merge_execution_source (source_consumer_id, status),
    CONSTRAINT fk_merge_execution_request FOREIGN KEY (request_id) REFERENCES nail_consumer_merge_request (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账号合并事务回执与安全回滚活动版本';
