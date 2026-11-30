-- V068: 售后规则 evidence_required 列默认值归零（修正 V065 与服务层默认不一致）。
-- 背景：V065 建列时写成 NOT NULL DEFAULT 1，但服务层创建已改为默认关闭
--   （NailAfterSaleRuleService.create 中的 bool(command.evidenceRequired(), false)）。默认值 1 是旧默认
--   产物：该开关在机制上线前不参与任何校验，现存行里的 1 都不是运营显式开启的。
-- 本迁移把列默认值改成 0，并把现存 evidence_required = 1 的行归零——是否要求举证由运营在租户侧
--   重新显式开启；不做这一步，运营改窗口/比例时会静默把"默认要求举证"带到线上。
-- 幂等：ALTER ... SET DEFAULT 可重复执行；UPDATE 带 evidence_required = 1 条件，重跑为 no-op。
-- 回滚：ALTER TABLE nail_after_sale_rule ALTER COLUMN evidence_required SET DEFAULT 1；
--   UPDATE 归零无回滚语义（原值 1 是旧默认产物而非运营配置），执行前备份。

SET NAMES utf8mb4;

ALTER TABLE `nail_after_sale_rule`
    ALTER COLUMN `evidence_required` SET DEFAULT 0;

UPDATE `nail_after_sale_rule` SET `evidence_required` = 0
WHERE `evidence_required` = 1;