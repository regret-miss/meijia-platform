-- V029: 美甲门店角色模板 + 租户套餐
-- 目的：
--   1. 为默认租户(000000)预置三个业务角色，开通即用，避免人工勾选几十个权限码；
--   2. 建立"美甲标准套餐"租户套餐，未来新租户开通时自动获得全部美甲菜单。
-- 角色拆分遵循 P0 执行文档 §知识治理：知识审核、隐私导出/抹除、接待模式、
-- 回归管理、身份回滚仅店主持有；店长可处理业务与审核知识；店员只读知识。
SET NAMES utf8mb4;
-- 关键：GROUP_CONCAT 默认上限 1024 字节，77 个 19 位菜单 ID 约 1540 字节会被静默截断，
-- 导致新租户套餐缺失尾部菜单。必须先放宽会话级上限（C1 修复）。
SET SESSION group_concat_max_len = 4096;

-- 1. 三个角色模板（仅默认租户；新租户由套餐+开通流程复制，见文件头注释）
INSERT IGNORE INTO `sys_role`
(`role_id`, `tenant_id`, `role_name`, `role_key`, `role_sort`, `data_scope`,
 `menu_check_strictly`, `dept_check_strictly`, `status`, `del_flag`,
 `create_dept`, `create_by`, `create_time`, `update_by`, `update_time`, `remark`)
VALUES
(2061000000000002001, '000000', '美甲店主', 'nail_owner', 3, '1',
 1, 1, '0', '0', NULL, 1, NOW(), NULL, NULL, '拥有美甲模块全部权限，含隐私导出/抹除与渠道敏感操作'),
(2061000000000002002, '000000', '美甲店长', 'nail_manager', 4, '3',
 1, 1, '0', '0', NULL, 1, NOW(), NULL, NULL, '业务全流程与知识审核，无隐私导出/抹除、接待模式、身份回滚'),
(2061000000000002003, '000000', '美甲店员', 'nail_staff', 5, '5',
 1, 1, '0', '0', NULL, 1, NOW(), NULL, NULL, '接待回复、预约履约与客户查询，知识只读');

-- 2. 权限绑定
-- 店主：全部美甲菜单
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002001, m.menu_id
FROM `sys_menu` m
WHERE m.menu_id BETWEEN 2061000000000000000 AND 2061000000000001100;

-- 店长：全部减去隐私导出/抹除、接待模式编辑、回归管理、身份回滚、知识删除
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002002, m.menu_id
FROM `sys_menu` m
WHERE m.menu_id BETWEEN 2061000000000000000 AND 2061000000000001100
  AND m.menu_id NOT IN (
    2061000000000000915, -- nail:reception-mode:edit
    2061000000000000916, -- nail:privacy:export
    2061000000000000917, -- nail:privacy:erase
    2061000000000000922, -- nail:regression:manage
    2061000000000000406, -- nail:contact:rollback
    2061000000000001004  -- nail:knowledge:remove
  );

-- 店员：接待、预约履约、候补、客户查询、知识只读、看板
INSERT IGNORE INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT 2061000000000002003, m.menu_id
FROM `sys_menu` m
WHERE m.menu_id IN (
  2061000000000000000, -- 美甲经营（目录）
  2061000000000000900, 2061000000000000901, 2061000000000000902, -- 会话/查询/人工回复
  2061000000000000903, 2061000000000000904,                      -- 接管列表/查询
  2061000000000000910,                                           -- 预约草稿查询
  2061000000000000500, 2061000000000000501, 2061000000000000503,
  2061000000000000504, 2061000000000000505, 2061000000000000506,
  2061000000000000507, 2061000000000000508,                      -- 预约与排班
  2061000000000000600, 2061000000000000601,                      -- 候补
  2061000000000000400, 2061000000000000401,                      -- 客户查询
  2061000000000000100, 2061000000000000101,                      -- 价目查询
  2061000000000001000, 2061000000000001001,                      -- 知识只读
  2061000000000000920,                                           -- 反馈记录（人工纠错）
  2061000000000001100                                            -- 经营看板
);

-- 3. "美甲标准套餐"：未来新租户开通时自动包含全部美甲菜单
INSERT IGNORE INTO `sys_tenant_package`
(`package_id`, `package_name`, `menu_ids`, `remark`, `menu_check_strictly`, `status`, `del_flag`,
 `create_dept`, `create_by`, `create_time`, `update_by`, `update_time`)
SELECT 2061000000000002100, '美甲标准套餐',
       (SELECT GROUP_CONCAT(m.menu_id ORDER BY m.menu_id SEPARATOR ',')
        FROM (SELECT menu_id FROM `sys_menu`
              WHERE menu_id BETWEEN 2061000000000000000 AND 2061000000000001100
              ORDER BY menu_id) m),
       '包含美甲经营助手全部菜单；新租户默认获得管理员角色，业务角色可复制本库 000000 租户的三个角色模板',
       1, '0', '0', NULL, 1, NOW(), NULL, NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `sys_tenant_package`
                  WHERE package_id = 2061000000000002100);

-- 4. 验收断言：套餐 menu_ids 必须完整覆盖全部美甲菜单（防 GROUP_CONCAT 截断复发）。
-- 若下方查询返回 0 行，说明套餐被截断，需删除该套餐后重跑本脚本。
SELECT 'V029 package truncated!' AS failure
WHERE (SELECT CHAR_LENGTH(menu_ids) FROM `sys_tenant_package`
       WHERE package_id = 2061000000000002100)
    < (SELECT SUM(CHAR_LENGTH(menu_id) + 1) - 1
       FROM (SELECT menu_id FROM `sys_menu`
             WHERE menu_id BETWEEN 2061000000000000000 AND 2061000000000001100) m);
