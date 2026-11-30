-- F05: append-only generation rounds inside one design session. Requires V048.
SET NAMES utf8mb4;
ALTER TABLE nail_consumer_design_session ADD COLUMN attempt_number INT NOT NULL DEFAULT 0 COMMENT 'Current generation round';

CREATE TABLE nail_design_attempt (
  task_id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, session_id BIGINT NOT NULL,
  attempt_number INT NOT NULL, site_key VARCHAR(64) NULL,
  hand_profile_version_id BIGINT NOT NULL, culture_element_version_id BIGINT NULL,
  input_snapshot JSON NOT NULL, input_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  reason VARCHAR(500) NOT NULL COMMENT 'Explicit revision request or initial submission',
  create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY(task_id), UNIQUE KEY uk_design_attempt_round(tenant_id,session_id,attempt_number),
  UNIQUE KEY uk_design_attempt_session_task(tenant_id,session_id,task_id),
  CONSTRAINT fk_design_attempt_session FOREIGN KEY(tenant_id,session_id) REFERENCES nail_consumer_design_session(tenant_id,id),
  CONSTRAINT fk_design_attempt_task FOREIGN KEY(tenant_id,task_id) REFERENCES nail_creation_task(tenant_id,id),
  CONSTRAINT fk_design_attempt_hand FOREIGN KEY(tenant_id,hand_profile_version_id) REFERENCES nail_hand_profile_version(tenant_id,id),
  CONSTRAINT fk_design_attempt_culture FOREIGN KEY(tenant_id,culture_element_version_id) REFERENCES nail_culture_element_version(tenant_id,id),
  CONSTRAINT ck_design_attempt_number CHECK(attempt_number > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Immutable generation inputs; task is owned through its attempt';

INSERT INTO nail_design_attempt(task_id,tenant_id,session_id,attempt_number,site_key,hand_profile_version_id,
  culture_element_version_id,input_snapshot,input_hash,reason,create_time)
SELECT task_id,tenant_id,id,1,site_key,hand_profile_version_id,culture_element_version_id,input_snapshot,input_hash,
  'Initial submission',create_time FROM nail_consumer_design_session WHERE task_id IS NOT NULL;
UPDATE nail_consumer_design_session SET attempt_number=1 WHERE task_id IS NOT NULL;
ALTER TABLE nail_design_version ADD CONSTRAINT fk_design_version_attempt
  FOREIGN KEY(tenant_id,session_id,task_id) REFERENCES nail_design_attempt(tenant_id,session_id,task_id);
