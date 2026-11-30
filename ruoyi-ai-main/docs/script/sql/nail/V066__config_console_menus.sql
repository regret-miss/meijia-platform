-- V066: 三组"配置化/承诺来源"页面的菜单与角色绑定（只动 sys_menu / sys_role_menu）。
-- 背景：V065 已建好三张配置表与订单承诺列，但没有管理端入口，运营只能直接改库。
-- 权限点全部为本迁移新增：nail:notification-template:list/create/edit/remove、
--   nail:aftersale-rule:list/create/edit/remove、nail:fulfillment-sla:list/create/edit、
--   nail:order:promise-override（订单级人工覆盖）。
-- 图标沿用仓库中已在使用、确认可渲染的 solar 名称，避免引入未验证的图标名。
-- 回滚：先解除角色关联，再删除 sys_menu 行；执行前备份。

SET NAMES utf8mb4;

-- 页面菜单（C）
INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001630,'通知模板配置',2061000000000000000,27,'notification-templates','nail/notification-templates/index','',1,1,'C','0','0','nail:notification-template:list','solar:document-add-outline',NULL,1,NOW(),NULL,NULL,'租户级通知文案；停用即回退代码兜底文案'),
(2061000000000001640,'售后规则配置',2061000000000000000,28,'aftersale-rules','nail/aftersale-rules/index','',1,1,'C','0','0','nail:aftersale-rule:list','solar:shield-check-outline',NULL,1,NOW(),NULL,NULL,'售后申请窗口与退款比例上限；版本号冻结在售后单上'),
(2061000000000001650,'履约承诺配置',2061000000000000000,29,'fulfillment-sla','nail/fulfillment-sla/index','',1,1,'C','0','0','nail:fulfillment-sla:list','solar:calendar-mark-outline',NULL,1,NOW(),NULL,NULL,'承诺发货天数与订单级人工覆盖；准时发货率的口径来源');

-- 权限点（F）
INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001631,'通知模板新增',2061000000000001630,1,'','','',1,1,'F','0','0','nail:notification-template:create','#',NULL,1,NOW(),NULL,NULL,'同一租户 template_code 唯一'),
(2061000000000001632,'通知模板修改',2061000000000001630,2,'','','',1,1,'F','0','0','nail:notification-template:edit','#',NULL,1,NOW(),NULL,NULL,'修改会推进 version'),
(2061000000000001633,'通知模板删除',2061000000000001630,3,'','','',1,1,'F','0','0','nail:notification-template:remove','#',NULL,1,NOW(),NULL,NULL,'删除后该事件类型回退代码兜底文案'),
(2061000000000001641,'售后规则新增',2061000000000001640,1,'','','',1,1,'F','0','0','nail:aftersale-rule:create','#',NULL,1,NOW(),NULL,NULL,'版本号唯一'),
(2061000000000001642,'售后规则修改',2061000000000001640,2,'','','',1,1,'F','0','0','nail:aftersale-rule:edit','#',NULL,1,NOW(),NULL,NULL,'改后只影响新申请的售后单'),
(2061000000000001643,'售后规则删除',2061000000000001640,3,'','','',1,1,'F','0','0','nail:aftersale-rule:remove','#',NULL,1,NOW(),NULL,NULL,'已冻结在售后单上的版本不受影响'),
(2061000000000001651,'履约承诺新增',2061000000000001650,1,'','','',1,1,'F','0','0','nail:fulfillment-sla:create','#',NULL,1,NOW(),NULL,NULL,'生效时间唯一'),
(2061000000000001652,'履约承诺修改',2061000000000001650,2,'','','',1,1,'F','0','0','nail:fulfillment-sla:edit','#',NULL,1,NOW(),NULL,NULL,'只影响之后支付成功的订单'),
(2061000000000001653,'订单承诺覆盖',2061000000000001650,3,'','','',1,1,'F','0','0','nail:order:promise-override','#',NULL,1,NOW(),NULL,NULL,'人工覆盖必须带原因，原因写入订单操作审计');

-- 角色绑定（沿用 V029/V063/V064 的模板）
--   店主 nail_owner / 店长 nail_manager：三组配置页全部（文案、售后规则、履约承诺属门店经营职责）；
--   店员 nail_staff：不授予（模板与规则会改变对客话术与承诺，属店长以上）。
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002001, m.menu_id
FROM `sys_menu` m WHERE m.menu_id BETWEEN 2061000000000001630 AND 2061000000000001659;

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002002, m.menu_id
FROM `sys_menu` m WHERE m.menu_id BETWEEN 2061000000000001630 AND 2061000000000001659;

-- 回滚说明：
--   DELETE FROM sys_role_menu WHERE role_id IN (2061000000000002001,2061000000000002002)
--     AND menu_id BETWEEN 2061000000000001630 AND 2061000000000001659;
--   DELETE FROM sys_menu WHERE menu_id BETWEEN 2061000000000001630 AND 2061000000000001659;