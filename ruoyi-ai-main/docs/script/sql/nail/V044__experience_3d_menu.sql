INSERT IGNORE INTO sys_menu
(menu_id,menu_name,parent_id,order_num,path,component,query_param,is_frame,is_cache,menu_type,visible,status,perms,icon,create_dept,create_by,create_time,update_by,update_time,remark)
VALUES
(2061000000000001400,'立体体验',2061000000000000000,14,'experience-3d','nail/experience/index','',1,1,'C','0','0','nail:experience:list','lucide:box',NULL,1,NOW(),NULL,NULL,'混合3D任务与成本'),
(2061000000000001401,'创建立体体验',2061000000000001400,1,'','','',1,1,'F','0','0','nail:experience:create','#',NULL,1,NOW(),NULL,NULL,'生成、重试与顾客设计分配'),
(2061000000000001402,'立体资产审核',2061000000000001400,2,'','','',1,1,'F','0','0','nail:experience:review','#',NULL,1,NOW(),NULL,NULL,'内部预览、审核与发布');
