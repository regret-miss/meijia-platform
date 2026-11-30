-- V060 shipped with INSERT IGNORE semantics. Rows 2061000000000001561/1571/1572 were later
-- rewritten with renamed perms values to align with the @SaCheckPermission annotations already
-- shipped in the controllers, but INSERT IGNORE will not update rows that already exist in
-- migrated environments. The renames therefore ship as explicit idempotent UPDATEs; fresh
-- environments running V060 directly get the final values and these UPDATEs no-op.
UPDATE sys_menu
SET perms = 'nail:hand-profile:review', remark = '通过/重拍/重测与详情读取', update_time = NOW()
WHERE menu_id = 2061000000000001561 AND perms = 'nail:hand-profile:calibrate';

UPDATE sys_menu
SET perms = 'nail:design-review:culture', remark = '文化线独立判定', update_time = NOW()
WHERE menu_id = 2061000000000001571 AND perms = 'nail:design-review:review';

UPDATE sys_menu
SET perms = 'nail:design-review:craft', remark = '工艺线独立判定', update_time = NOW()
WHERE menu_id = 2061000000000001572 AND perms = 'nail:design-review:handoff';

-- Rollback note: restoring requires setting the perms values back to
-- nail:hand-profile:calibrate / nail:design-review:review / nail:design-review:handoff
-- respectively, which only makes sense alongside reverting the controller annotations.
