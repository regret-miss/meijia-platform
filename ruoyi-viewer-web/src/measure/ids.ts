/**
 * 后端所有 Long ID 都以字符串下发（RuoYi 把 Long 序列化成字符串，正是为了避开 JS 精度）。
 * 雪花 ID 有 19 位：`Number('2101967856067846145')` → 2101967856067846100（被就近取整），
 * 传上去后端只会说"照片不存在"。所以这里只校验数字形状，**绝不转 Number**。
 *
 * 放在 measure/ 下而不是 api/ 下，是为了能被 node --test 直接 import：
 * api/ 里的模块用无扩展名相对导入（Vite 能解析、Node ESM 不能）。
 */
export function requireNumericId(value: string, label: string): string {
  const trimmed = (value ?? '').trim();
  if (!/^[1-9][0-9]{0,18}$/.test(trimmed)) {
    throw new Error(`${label}标识异常，请刷新页面后重试`);
  }
  return trimmed;
}