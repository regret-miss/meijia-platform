-- V030: 接管 SLA 升级对象支持按租户配置
-- 背景：此前升级对象来自全局配置 nail.reception.handoff-escalation-assignee-id，
-- 多租户下 A 店超时任务会升级给 B 店负责人。本迁移为每个租户提供独立升级对象；
-- 未配置的租户继续回退到全局配置。
SET NAMES utf8mb4;

ALTER TABLE `nail_reception_tenant_mode`
    ADD COLUMN `escalation_assignee_id` bigint NULL
        COMMENT '接管首响超时升级对象（租户维度员工ID）；NULL 时回退全局配置' AFTER `quality_window_start`;
