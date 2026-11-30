-- P0 菜单/权限（未发布，随各页面逐步补齐）。依赖 V006/V029/V031/V032。
-- 不自动向业务角色授予文化授权或身份合并核验权限；管理员按职责分配。
-- 回滚：移除以下精确 menu_id 的角色关联、租户套餐关联，再移除对应 sys_menu 行；先备份。
SET NAMES utf8mb4;

INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001200,'文化 IP 与授权',2061000000000000000,12,'culture','nail/culture/index','',1,1,'C','0','0','nail:culture:list','solar:library-outline',NULL,1,NOW(),NULL,NULL,'文化IP、不可变授权版本、到期预警与使用证据'),
(2061000000000001201,'文化 IP 登记',2061000000000001200,1,'','','',1,1,'F','0','0','nail:culture:edit','#',NULL,1,NOW(),NULL,NULL,'登记IP不等于取得商用授权'),
(2061000000000001202,'授权登记与撤销',2061000000000001200,2,'','','',1,1,'F','0','0','nail:culture:license','#',NULL,1,NOW(),NULL,NULL,'追加不可变授权条款或撤销后续使用'),
(2061000000000001203,'授权使用查询',2061000000000001200,3,'','','',1,1,'F','0','0','nail:culture:usage','#',NULL,1,NOW(),NULL,NULL,'按业务ID追溯历史授权证据'),
(2061000000000001204,'文化素材上传',2061000000000001200,4,'','','',1,1,'F','0','0','nail:culture:asset-upload','#',NULL,1,NOW(),NULL,NULL,'私有素材上传'),
(2061000000000001205,'文化素材审核',2061000000000001200,5,'','','',1,1,'F','0','0','nail:culture:asset-review','#',NULL,1,NOW(),NULL,NULL,'独立素材审核'),
(2061000000000001206,'文化内容发布',2061000000000001200,6,'','','',1,1,'F','0','0','nail:culture:publish','#',NULL,1,NOW(),NULL,NULL,'独立发布与下架'),
(2061000000000001207,'文化原件读取',2061000000000001200,7,'','','',1,1,'F','0','0','nail:culture:original-read','#',NULL,1,NOW(),NULL,NULL,'受控读取私有授权原件');

INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001300,'身份合并申请',2061000000000000000,13,'consumer-merges','nail/consumer-merges/index','',1,1,'C','0','0','nail:consumer-merge:list','solar:users-group-rounded-outline',NULL,1,NOW(),NULL,NULL,'双身份验证工单查询'),
(2061000000000001301,'身份合并工单核验',2061000000000001300,1,'','','',1,1,'F','0','0','nail:consumer-merge:review','#',NULL,1,NOW(),NULL,NULL,'核验与驳回；不自动授予门店角色'),
(2061000000000001302,'执行身份合并',2061000000000001300,2,'','','',1,1,'F','0','0','nail:consumer-merge:execute','#',NULL,1,NOW(),NULL,NULL,'审核摘要复核后执行，不自动授权'),
(2061000000000001303,'回滚身份合并',2061000000000001300,3,'','','',1,1,'F','0','0','nail:consumer-merge:rollback','#',NULL,1,NOW(),NULL,NULL,'活动版本未变化时回滚，不自动授权');
