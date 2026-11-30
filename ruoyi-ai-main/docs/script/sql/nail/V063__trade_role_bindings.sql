-- V063: 交易管理端（V042/V060，1500 段）的角色绑定。
-- 背景：V060 有意不自动授权角色，但后续提交为 artisan/ordermessage/order/aftersale 控制器
-- 补齐了 @SaCheckPermission 注解，未绑定时非超管角色访问交易页面/操作一律 403。
-- 本迁移按 V029 既有惯例补齐绑定：
--   店主 nail_owner：交易管理端全部（含资金、照片、治理）；
--   店长 nail_manager：业务全流程，减资金敏感（退款/对账/渠道查单）、手部照片读取、事件重试；
--   店员 nail_staff：白名单（美甲师接单回复 + 订单/履约只读）。
SET NAMES utf8mb4;

-- 店主：1500 段全部
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002001, m.menu_id
FROM `sys_menu` m
WHERE m.menu_id BETWEEN 2061000000000001500 AND 2061000000000001599;

-- 店长：全部减去 退款/对账/渠道查单、手部照片读取、outbox 事件重试
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002002, m.menu_id
FROM `sys_menu` m
WHERE m.menu_id BETWEEN 2061000000000001500 AND 2061000000000001599
  AND m.menu_id NOT IN (
    2061000000000001511, -- nail:payment:refund
    2061000000000001512, -- nail:payment:reconcile
    2061000000000001513, -- nail:payment:query-provider
    2061000000000001563, -- nail:hand-profile:photo-read
    2061000000000001581  -- nail:outbox-event:retry
  );

-- 店员：订单/履约只读 + 接单回复（美甲师管理端受限角色的最小集）
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002003, m.menu_id
FROM `sys_menu` m
WHERE m.menu_id IN (
  2061000000000001500, -- nail:order:list
  2061000000000001501, -- nail:order:query
  2061000000000001543, -- nail:assignment:respond
  2061000000000001550  -- nail:fulfillment:list
);

-- 回滚说明：DELETE FROM sys_role_menu WHERE role_id IN
--   (2061000000000002001,2061000000000002002,2061000000000002003)
--   AND menu_id BETWEEN 2061000000000001500 AND 2061000000000001599;
-- （恢复到"交易菜单未授权任何角色"的 V060 原始状态；仅当业务决定改用管理端手工授权时执行）