-- V064: 补齐三组管理端页面的菜单与角色绑定。
-- 背景：后端接口早已存在（协议版本、消费者隐私工单、接待治理），但前端一直未实现页面，
-- 因此 sys_menu 里也没有对应路由；页面缺失导致消费者端协议无版本可展示、隐私工单无人处理、
-- 接待质量与降级状态无处观测。
-- 本迁移只新增菜单行；权限点复用既有定义：
--   nail:agreement:* / nail:consumer-privacy:* 为本迁移新增；
--   接待治理页面的权限点（nail:feedback:list/record/review、nail:regression:manage、
--   nail:reception-mode:query/edit、nail:reception-run:query、nail:privacy:export/erase/audit）
--   已在 V019/V021/V022/V024/V025 定义于 0900 段（接待收件箱）之下，本迁移不重复创建。
--   授予本菜单时，需同时授予「接待收件箱」(2061000000000000900) 或其下的 F 权限行，
--   否则页面可见但按钮不可用。
-- 图标沿用仓库中已在使用、确认可渲染的 solar 名称，避免引入未验证的图标名。
-- 回滚：先解除角色关联，再删除 sys_menu 行；执行前备份。
SET NAMES utf8mb4;

-- 页面菜单（C）
INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001600,'协议版本管理',2061000000000000000,24,'agreements','nail/agreements/index','',1,1,'C','0','0','nail:agreement:list','solar:document-text-outline',NULL,1,NOW(),NULL,NULL,'服务条款/隐私政策/手部照片处理协议的版本发布与正文核验'),
(2061000000000001610,'隐私工单',2061000000000000000,25,'consumer-privacy','nail/consumer-privacy/index','',1,1,'C','0','0','nail:consumer-privacy:list','solar:users-group-rounded-outline',NULL,1,NOW(),NULL,NULL,'消费者数据导出与删除工单的核验与审批'),
(2061000000000001620,'接待治理',2061000000000000000,26,'reception-governance','nail/reception-governance/index','',1,1,'C','0','0','nail:feedback:list','solar:eye-scan-outline',NULL,1,NOW(),NULL,NULL,'运行质量、人工修正、回归评测、模式降级与隐私留存');

-- 权限点（F）
INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001601,'协议版本发布',2061000000000001600,1,'','','',1,1,'F','0','0','nail:agreement:publish','#',NULL,1,NOW(),NULL,NULL,'同一类型+版本号不可覆盖原文，需发布新版本'),
(2061000000000001611,'隐私工单核验',2061000000000001610,1,'','','',1,1,'F','0','0','nail:consumer-privacy:review','#',NULL,1,NOW(),NULL,NULL,'批准前必须核验用户请求；驳回需选择法定理由');

-- 角色绑定：沿用 V029/V063 的角色模板
--   店主 nail_owner：三组页面全部；
--   店长 nail_manager：三组页面全部（协议发布、隐私核验属门店合规职责）；
--   店员 nail_staff：不授予（协议、隐私与接待治理均非门店一线职责）。
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002001, m.menu_id
FROM `sys_menu` m
WHERE m.menu_id BETWEEN 2061000000000001600 AND 2061000000000001629;

INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002002, m.menu_id
FROM `sys_menu` m
WHERE m.menu_id BETWEEN 2061000000000001600 AND 2061000000000001629;

-- 回滚说明：
--   DELETE FROM sys_role_menu WHERE role_id IN (2061000000000002001,2061000000000002002)
--     AND menu_id BETWEEN 2061000000000001600 AND 2061000000000001629;
--   DELETE FROM sys_menu WHERE menu_id BETWEEN 2061000000000001600 AND 2061000000000001629;