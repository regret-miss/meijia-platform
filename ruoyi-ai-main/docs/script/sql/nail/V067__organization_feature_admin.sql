-- V067: 租户功能开关的管理端菜单与权限点（只动 sys_menu / sys_role_menu）。
-- 背景：organization 域此前只有 TenantFeatureService.isEnabled（只读），开关只能直接改
--   nail_tenant_feature；本迁移为 /nail/organization/features 注册配置台入口。
-- 权限点全部为本迁移新增：nail:tenant-feature:list / nail:tenant-feature:edit。
-- 功能键白名单不在本脚本里：管理端可维护的键以 NailConstants 常量为唯一来源，
--   本迁移不落任何开关数据，也不为既有租户回填 nail_tenant_feature 行（无行 = 未开通）。
-- 图标沿用仓库中已在使用、确认可渲染的 solar 名称，避免引入未验证的图标名。
-- 回滚：先解除角色关联，再删除 sys_menu 行；执行前备份。

SET NAMES utf8mb4;

-- 页面菜单（C）
INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001660,'功能开关配置',2061000000000000000,30,'tenant-features','nail/tenant-features/index','',1,1,'C','0','0','nail:tenant-feature:list','solar:shield-check-outline',NULL,1,NOW(),NULL,NULL,'租户级功能键启停；可维护范围以代码白名单为准，启停不越过生效窗口');

-- 权限点（F）
INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001661,'功能开关启停',2061000000000001660,1,'','','',1,1,'F','0','0','nail:tenant-feature:edit','#',NULL,1,NOW(),NULL,NULL,'只允许会话租户启停自己的开关，跨租户请求不落库');

-- 角色绑定（沿用 V029/V063/V064/V066 的模板）
--   店主 nail_owner / 店长 nail_manager：开关决定全店可用能力，属门店经营职责；
--   店员 nail_staff：不授予（开关会改变全店能力集合，非一线操作）。
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002001, m.menu_id
FROM `sys_menu` m WHERE m.menu_id BETWEEN 2061000000000001660 AND 2061000000000001669;

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002002, m.menu_id
FROM `sys_menu` m WHERE m.menu_id BETWEEN 2061000000000001660 AND 2061000000000001669;

-- 回滚说明：
--   DELETE FROM sys_role_menu WHERE role_id IN (2061000000000002001,2061000000000002002)
--     AND menu_id BETWEEN 2061000000000001660 AND 2061000000000001669;
--   DELETE FROM sys_menu WHERE menu_id BETWEEN 2061000000000001660 AND 2061000000000001669;