-- Register RuoYi permissions for the nail modular monolith and seed tenant feature flags.
-- Page menus stay hidden until the matching official RuoYi management frontend is installed.
-- Role grants are intentionally not seeded: administrators must assign the least privileges required.

SET NAMES utf8mb4;

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000000,'美甲经营',0,20,'nail','','',1,0,'M','1','0','','solar:hand-stars-outline',NULL,1,NOW(),NULL,NULL,'美甲经营助手目录，安装官方管理端页面后改为显示'),
(2061000000000000100,'服务价目',2061000000000000000,1,'services','nail/services/index','',1,0,'C','1','0','nail:service:list','solar:bill-list-outline',NULL,1,NOW(),NULL,NULL,'美甲服务与变体'),
(2061000000000000200,'零售商品',2061000000000000000,2,'products','nail/products/index','',1,0,'C','1','0','nail:product:list','solar:box-outline',NULL,1,NOW(),NULL,NULL,'穿戴甲与零售商品'),
(2061000000000000300,'款式资产',2061000000000000000,3,'style-assets','nail/style-assets/index','',1,0,'C','1','0','nail:style-asset:list','solar:gallery-outline',NULL,1,NOW(),NULL,NULL,'租户私有款式库'),
(2061000000000000400,'客户档案',2061000000000000000,4,'customers','nail/customers/index','',1,0,'C','1','0','nail:customer:list','solar:users-group-rounded-outline',NULL,1,NOW(),NULL,NULL,'客户经营档案'),
(2061000000000000500,'预约排班',2061000000000000000,5,'appointments','nail/appointments/index','',1,0,'C','1','0','nail:appointment:list','solar:calendar-outline',NULL,1,NOW(),NULL,NULL,'排班、预约与核销'),
(2061000000000000600,'候补队列',2061000000000000000,6,'waitlist','nail/waitlist/index','',1,0,'C','1','0','nail:waitlist:list','solar:list-check-outline',NULL,1,NOW(),NULL,NULL,'预约候补'),
(2061000000000000700,'AI创作',2061000000000000000,7,'creation','nail/creation/index','',1,0,'C','1','0','nail:creation:list','solar:magic-stick-3-outline',NULL,1,NOW(),NULL,NULL,'美甲款式AI创作'),
(2061000000000000800,'客户触达',2061000000000000000,8,'touch-tasks','nail/touch-tasks/index','',1,0,'C','1','0','nail:touch-task:list','solar:bell-outline',NULL,1,NOW(),NULL,NULL,'预约和补甲提醒');

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000101,'服务查询',2061000000000000100,1,'','','',1,0,'F','0','0','nail:service:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000102,'服务新增',2061000000000000100,2,'','','',1,0,'F','0','0','nail:service:create','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000103,'服务修改',2061000000000000100,3,'','','',1,0,'F','0','0','nail:service:edit','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000104,'服务删除',2061000000000000100,4,'','','',1,0,'F','0','0','nail:service:remove','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000201,'商品查询',2061000000000000200,1,'','','',1,0,'F','0','0','nail:product:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000202,'商品新增',2061000000000000200,2,'','','',1,0,'F','0','0','nail:product:create','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000203,'商品修改',2061000000000000200,3,'','','',1,0,'F','0','0','nail:product:edit','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000204,'商品删除',2061000000000000200,4,'','','',1,0,'F','0','0','nail:product:remove','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000301,'款式查询',2061000000000000300,1,'','','',1,0,'F','0','0','nail:style-asset:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000302,'款式上传',2061000000000000300,2,'','','',1,0,'F','0','0','nail:style-asset:create','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000303,'款式修改',2061000000000000300,3,'','','',1,0,'F','0','0','nail:style-asset:edit','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000304,'款式删除',2061000000000000300,4,'','','',1,0,'F','0','0','nail:style-asset:remove','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000401,'客户查询',2061000000000000400,1,'','','',1,0,'F','0','0','nail:customer:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000402,'客户建档',2061000000000000400,2,'','','',1,0,'F','0','0','nail:customer:create','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000501,'排班查询',2061000000000000500,1,'','','',1,0,'F','0','0','nail:schedule:list','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000502,'排班新增',2061000000000000500,2,'','','',1,0,'F','0','0','nail:schedule:create','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000503,'预约查询',2061000000000000500,3,'','','',1,0,'F','0','0','nail:appointment:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000504,'预约新增',2061000000000000500,4,'','','',1,0,'F','0','0','nail:appointment:create','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000505,'预约确认',2061000000000000500,5,'','','',1,0,'F','0','0','nail:appointment:confirm','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000506,'预约取消',2061000000000000500,6,'','','',1,0,'F','0','0','nail:appointment:cancel','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000507,'预约核销',2061000000000000500,7,'','','',1,0,'F','0','0','nail:appointment:checkin','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000508,'标记爽约',2061000000000000500,8,'','','',1,0,'F','0','0','nail:appointment:no-show','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000601,'候补新增',2061000000000000600,1,'','','',1,0,'F','0','0','nail:waitlist:create','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000701,'创作查询',2061000000000000700,1,'','','',1,0,'F','0','0','nail:creation:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000702,'创作任务新增',2061000000000000700,2,'','','',1,0,'F','0','0','nail:creation:create','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000703,'创作结果审阅',2061000000000000700,3,'','','',1,0,'F','0','0','nail:creation:review','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000704,'创作结果采纳',2061000000000000700,4,'','','',1,0,'F','0','0','nail:creation:adopt','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000801,'触达查询',2061000000000000800,1,'','','',1,0,'F','0','0','nail:touch-task:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000802,'触达重试',2061000000000000800,2,'','','',1,0,'F','0','0','nail:touch-task:retry','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000803,'触达取消',2061000000000000800,3,'','','',1,0,'F','0','0','nail:touch-task:cancel','#',NULL,1,NOW(),NULL,NULL,'');

-- Deterministic IDs make this seed rerunnable without a database-specific sequence.
INSERT IGNORE INTO `nail_tenant_feature`
(`id`,`tenant_id`,`feature_code`,`enabled`,`effective_from`,`effective_to`,`remark`,`create_by`,`create_time`,`update_by`,`update_time`)
SELECT 2100000000000000000 + CRC32(CONCAT(t.tenant_id, ':', f.feature_code)),
       t.tenant_id, f.feature_code, f.enabled, NULL, NULL, f.remark, 1, NOW(), NULL, NULL
FROM `sys_tenant` t
CROSS JOIN (
    SELECT 'nail.catalog' feature_code, 1 enabled, '基础经营功能默认启用' remark
    UNION ALL SELECT 'nail.booking', 1, '预约闭环默认启用'
    UNION ALL SELECT 'nail.reception', 0, '配置渠道与RAG后灰度启用'
    UNION ALL SELECT 'nail.touch', 0, '配置真实发送渠道后灰度启用'
    UNION ALL SELECT 'nail.creation', 0, '配置模型与对象存储后灰度启用'
    UNION ALL SELECT 'nail.dashboard', 0, '完成指标口径验收后灰度启用'
) f
WHERE t.tenant_id IS NOT NULL AND t.tenant_id <> '';
