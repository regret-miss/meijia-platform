import type { NailId } from '../../../api/nail/model';

export function sameId(left: NailId | undefined, right: NailId | undefined) {
  return (
    left !== undefined && right !== undefined && String(left) === String(right)
  );
}

/** Validate the whole list: silently dropping a typo could remove technician restrictions. */
export function parseIdList(input: string): string[] {
  if (!input.trim()) return [];
  const ids = input.split(/[,，]/).map((value) => value.trim());
  if (
    ids.some(
      (id) => !/^[1-9]\d*$/.test(id) || BigInt(id) > 9_223_372_036_854_775_807n,
    )
  ) {
    throw new Error('请填写有效的技师 ID，多个 ID 用逗号分隔');
  }
  return [...new Set(ids)];
}
