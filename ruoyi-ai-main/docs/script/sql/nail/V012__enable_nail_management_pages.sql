-- The official management frontend now implements every nail operation page.
SET NAMES utf8mb4;

UPDATE `sys_menu`
SET `visible` = '0',
    `update_by` = 1,
    `update_time` = NOW()
WHERE `menu_id` BETWEEN 2061000000000000000 AND 2061000000000001100;
