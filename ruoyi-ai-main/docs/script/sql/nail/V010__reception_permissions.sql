-- Register reception inbox and knowledge permissions. Pages remain hidden until the official UI exists.
SET NAMES utf8mb4;

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000900,'接待收件箱',2061000000000000000,9,'conversations','nail/conversations/index','',1,0,'C','1','0','nail:conversation:list','solar:inbox-line-outline',NULL,1,NOW(),NULL,NULL,'AI接待会话与人工接管'),
(2061000000000001000,'接待知识库',2061000000000000000,10,'knowledge','nail/knowledge/index','',1,0,'C','1','0','nail:knowledge:list','solar:notebook-bookmark-outline',NULL,1,NOW(),NULL,NULL,'租户私有接待知识');

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000901,'会话查询',2061000000000000900,1,'','','',1,0,'F','0','0','nail:conversation:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000902,'人工回复',2061000000000000900,2,'','','',1,0,'F','0','0','nail:conversation:reply','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000903,'接管列表',2061000000000000900,3,'','','',1,0,'F','0','0','nail:handoff:list','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000904,'接管查询',2061000000000000900,4,'','','',1,0,'F','0','0','nail:handoff:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000905,'接管分配',2061000000000000900,5,'','','',1,0,'F','0','0','nail:handoff:assign','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000906,'接管完成',2061000000000000900,6,'','','',1,0,'F','0','0','nail:handoff:resolve','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001001,'知识查询',2061000000000001000,1,'','','',1,0,'F','0','0','nail:knowledge:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001002,'知识新增',2061000000000001000,2,'','','',1,0,'F','0','0','nail:knowledge:add','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001003,'知识修改',2061000000000001000,3,'','','',1,0,'F','0','0','nail:knowledge:edit','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001004,'知识删除',2061000000000001000,4,'','','',1,0,'F','0','0','nail:knowledge:remove','#',NULL,1,NOW(),NULL,NULL,'');

