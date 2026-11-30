-- F05: estimated call budget, durable per-model invocation evidence and human handoff queue.
-- Requires V049. UTC calendar days; integer cents are conservative estimates, not settled provider charges.
CREATE TABLE nail_design_ai_budget (
 tenant_id VARCHAR(20) NOT NULL, budget_day DATE NOT NULL,
 estimated_cost_cent BIGINT NOT NULL DEFAULT 0, invocation_count INT NOT NULL DEFAULT 0,
 PRIMARY KEY(tenant_id,budget_day),
 CONSTRAINT ck_design_budget_amount CHECK(estimated_cost_cent>=0 AND invocation_count>=0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE nail_design_ai_call (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, session_id BIGINT NOT NULL, task_id BIGINT NOT NULL,
 output_index INT NOT NULL, recovery_number INT NOT NULL, provider_code VARCHAR(64) NOT NULL, model_code VARCHAR(128) NOT NULL,
 budget_day DATE NOT NULL, estimated_cost_cent INT NOT NULL, daily_limit_cent BIGINT NOT NULL,
 state VARCHAR(16) NOT NULL DEFAULT 'IN_FLIGHT', duration_ms BIGINT NULL,
 start_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), finish_time DATETIME(3) NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_design_ai_call(tenant_id,task_id,output_index,recovery_number,provider_code,model_code),
 KEY idx_design_ai_call_task(tenant_id,task_id,state),
 CONSTRAINT fk_design_ai_call_attempt FOREIGN KEY(tenant_id,session_id,task_id) REFERENCES nail_design_attempt(tenant_id,session_id,task_id),
 CONSTRAINT ck_design_ai_call_state CHECK(state IN ('IN_FLIGHT','SUCCEEDED','FAILED')),
 CONSTRAINT ck_design_ai_call_amount CHECK(estimated_cost_cent>=0 AND output_index>=0 AND recovery_number>=0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Reserved before model call; ambiguous failures retain estimated spend';

CREATE TABLE nail_design_handoff (
 task_id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, session_id BIGINT NOT NULL,
 reason VARCHAR(32) NOT NULL, state VARCHAR(16) NOT NULL DEFAULT 'OPEN',
 operator_id BIGINT NULL, version INT NOT NULL DEFAULT 0, claim_request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), claimed_time DATETIME(3) NULL,
 PRIMARY KEY(task_id), KEY idx_design_handoff_queue(tenant_id,state,task_id),
 CONSTRAINT fk_design_handoff_attempt FOREIGN KEY(tenant_id,session_id,task_id) REFERENCES nail_design_attempt(tenant_id,session_id,task_id),
 CONSTRAINT ck_design_handoff_state CHECK(state IN ('OPEN','CLAIMED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Persistent human-design work queue; claims do not approve a design';
