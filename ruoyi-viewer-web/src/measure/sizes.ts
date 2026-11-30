/** 测量值的解析与步进。口径与后端 HandProfileTypes.Size 的校验保持一致。 */

/** 后端 @DecimalMin/@DecimalMax：宽 1~50mm、长 1~100mm。 */
export const WIDTH_MAX_MM = 50;
export const LENGTH_MAX_MM = 100;
/** 后端 @Digits(fraction=2)：超过两位小数会被拒。 */
const MAX_DECIMALS = 2;
/** §5.4 的微调步进。 */
export const STEP_MM = 0.1;

const PATTERN = new RegExp(`^\\d{1,3}(\\.\\d{1,${MAX_DECIMALS}})?$`);

/** 文本 → 毫米值；越界或格式不合法返回 null。 */
export function toMillimeters(text: string, max: number): number | null {
  const trimmed = text.trim();
  if (!PATTERN.test(trimmed)) return null;
  const value = Number(trimmed);
  return value >= 1 && value <= max ? value : null;
}

/** 步进一次（±0.1mm），夹在 [1, max] 内并保留一位小数；空值视为从下限起步。 */
export function stepMillimeters(text: string, delta: number, max: number): string {
  const current = Number(text.trim());
  const base = Number.isFinite(current) ? current : 1;
  const next = Math.min(max, Math.max(1, Math.round((base + delta) * 10) / 10));
  return next.toFixed(1);
}

/** 展示用：去掉无意义的尾随 0（后端 BigDecimal 可能回 12.30）。 */
export function formatMillimeters(value: number): string {
  return Number(value.toFixed(2)).toString();
}