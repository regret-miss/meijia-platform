-- 交易主线管理端菜单与权限点（订单/支付/售后/美甲师/派单/履约/手部校准/设计审核/事件队列）。
-- 页面随本次发布上线，菜单直接可见；角色授权仍由管理员按职责分配，不自动授予。
-- 回滚：按 menu_id 删除 sys_menu 对应行（先解除角色关联与租户套餐关联）；先备份。
SET NAMES utf8mb4;

INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001500,'订单管理',2061000000000000000,15,'orders','nail/orders/index','',1,1,'C','0','0','nail:order:list','solar:document-text-outline',NULL,1,NOW(),NULL,NULL,'订单快照、状态时间线与订单消息'),
(2061000000000001510,'支付与对账',2061000000000000000,16,'payments','nail/payments/index','',1,1,'C','0','0','nail:payment:list','solar:wallet-money-outline',NULL,1,NOW(),NULL,NULL,'退款、人工对账与渠道主动查单'),
(2061000000000001520,'售后管理',2061000000000000000,17,'aftersales','nail/aftersales/index','',1,1,'C','0','0','nail:aftersale:list','solar:undo-left-round-outline',NULL,1,NOW(),NULL,NULL,'售后审核与办结'),
(2061000000000001530,'美甲师管理',2061000000000000000,18,'artisans','nail/artisans/index','',1,1,'C','0','0','nail:artisan:list','solar:brush-outline',NULL,1,NOW(),NULL,NULL,'美甲师档案、产能与启停'),
(2061000000000001540,'派单中心',2061000000000000000,19,'assignments','nail/assignments/index','',1,1,'C','0','0','nail:assignment:list','solar:transfer-horizontal-outline',NULL,1,NOW(),NULL,NULL,'订单指派与改派'),
(2061000000000001550,'履约管理',2061000000000000000,20,'fulfillment','nail/fulfillment/index','',1,1,'C','0','0','nail:fulfillment:list','solar:box-minimalistic-outline',NULL,1,NOW(),NULL,NULL,'生产进度、质检与发货'),
(2061000000000001560,'手部校准',2061000000000000000,21,'hand-profiles','nail/hand-profiles/index','',1,1,'C','0','0','nail:hand-profile:list','solar:hand-stars-outline',NULL,1,NOW(),NULL,NULL,'尺寸校准判定：通过/重拍/重测'),
(2061000000000001570,'设计审核',2061000000000000000,22,'design-reviews','nail/design-reviews/index','',1,1,'C','0','0','nail:design-review:list','solar:eye-scan-outline',NULL,1,NOW(),NULL,NULL,'文化/工艺双线审核与人工移交'),
(2061000000000001580,'事件队列',2061000000000000000,23,'outbox-events','nail/outbox-events/index','',1,1,'C','0','0','nail:outbox-event:list','solar:danger-triangle-outline',NULL,1,NOW(),NULL,NULL,'Outbox 异常事件监控与重试');

INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,
 menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001501,'订单查询',2061000000000001500,1,'','','',1,1,'F','0','0','nail:order:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001502,'订单消息',2061000000000001500,2,'','','',1,1,'F','0','0','nail:order:message','#',NULL,1,NOW(),NULL,NULL,'运营侧发送与关闭会话'),
(2061000000000001511,'发起退款',2061000000000001510,1,'','','',1,1,'F','0','0','nail:payment:refund','#',NULL,1,NOW(),NULL,NULL,'需人工确认金额与原因'),
(2061000000000001512,'人工对账',2061000000000001510,2,'','','',1,1,'F','0','0','nail:payment:reconcile','#',NULL,1,NOW(),NULL,NULL,'登记渠道实际金额，差异人工介入'),
(2061000000000001513,'渠道查单',2061000000000001510,3,'','','',1,1,'F','0','0','nail:payment:query-provider','#',NULL,1,NOW(),NULL,NULL,'回调丢失时按渠道结果落账'),
(2061000000000001521,'售后审核',2061000000000001520,1,'','','',1,1,'F','0','0','nail:aftersale:review','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001522,'售后办结',2061000000000001520,2,'','','',1,1,'F','0','0','nail:aftersale:resolve','#',NULL,1,NOW(),NULL,NULL,'退款走支付域统一路径'),
(2061000000000001531,'美甲师建档',2061000000000001530,1,'','','',1,1,'F','0','0','nail:artisan:create','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001532,'美甲师编辑',2061000000000001530,2,'','','',1,1,'F','0','0','nail:artisan:edit','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001533,'美甲师启停',2061000000000001530,3,'','','',1,1,'F','0','0','nail:artisan:status','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001541,'订单指派',2061000000000001540,1,'','','',1,1,'F','0','0','nail:assignment:assign','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001542,'订单改派',2061000000000001540,2,'','','',1,1,'F','0','0','nail:assignment:reassign','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001543,'接单回复',2061000000000001540,3,'','','',1,1,'F','0','0','nail:assignment:respond','#',NULL,1,NOW(),NULL,NULL,'美甲师接单/拒单与待办列表'),
(2061000000000001551,'生产登记',2061000000000001550,1,'','','',1,1,'F','0','0','nail:fulfillment:produce','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001552,'质检判定',2061000000000001550,2,'','','',1,1,'F','0','0','nail:fulfillment:inspect','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001553,'发货登记',2061000000000001550,3,'','','',1,1,'F','0','0','nail:fulfillment:ship','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001561,'校准判定',2061000000000001560,1,'','','',1,1,'F','0','0','nail:hand-profile:review','#',NULL,1,NOW(),NULL,NULL,'通过/重拍/重测与详情读取'),
(2061000000000001562,'补录测量',2061000000000001560,2,'','','',1,1,'F','0','0','nail:hand-profile:measure','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001563,'照片读取',2061000000000001560,3,'','','',1,1,'F','0','0','nail:hand-profile:photo-read','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001571,'文化线审核',2061000000000001570,1,'','','',1,1,'F','0','0','nail:design-review:culture','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001572,'工艺线审核',2061000000000001570,2,'','','',1,1,'F','0','0','nail:design-review:craft','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001573,'移交列表',2061000000000001570,3,'','','',1,1,'F','0','0','nail:design-handoff:list','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001574,'移交认领',2061000000000001570,4,'','','',1,1,'F','0','0','nail:design-handoff:claim','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001581,'事件重试',2061000000000001580,1,'','','',1,1,'F','0','0','nail:outbox-event:retry','#',NULL,1,NOW(),NULL,NULL,'仅 DEAD 状态事件可重试');
