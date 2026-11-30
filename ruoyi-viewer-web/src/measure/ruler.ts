/**
 * 刻度尺控件的刻度布局与取值换算（§5.4 的"现代刻度尺"口径）。
 *
 * <p>为什么不用数字框：指甲尺寸是 8~20mm 这种量级，0.1mm 的差就影响选码，
 * 而数字框既看不出"离常见值差多少"，也没法用拇指微调。这里把尺子本身画出来——
 * 主刻度带数字、细分到步进、AI 建议单独标一根记号，用户是"看着刻度对准"而不是"盲敲数字"。
 *
 * <p>全部是纯函数：刻度布局、拖拽换算、步进吸附都不碰 DOM，方便单测与在 AR 叠加层复用。
 */

/** 刻度尺可视窗口的宽度（mm）。够看清 0.1 细分，又不至于一屏挤满数字。 */
export const RULER_SPAN_MM = 14;
/** 细分刻度间距 = 步进，保证"每拖一格正好走一步"。 */
export const MINOR_TICK_MM = 0.1;
/** 中刻度（比细分长、不带数字）。 */
export const MEDIUM_TICK_MM = 0.5;
/** 主刻度（带数字）。 */
export const MAJOR_TICK_MM = 1;

export type TickKind = 'major' | 'medium' | 'minor';

export interface Tick {
  mm: number;
  kind: TickKind;
  /** 相对窗口左端的像素位置。 */
  x: number;
}

export interface RulerWindow {
  from: number;
  to: number;
}

/** 把毫米值夹进 [min, max]。 */
export function clampMm(value: number, min: number, max: number): number {
  if (!Number.isFinite(value)) return min;
  return Math.min(Math.max(value, min), max);
}

/**
 * 吸附到步进网格并消掉浮点噪声（12.300000000000001 → 12.3）。
 *
 * <p>那个 1e-9 不是可有可无的：十进制上正好在半个步进上的值（12.35）在二进制里是
 * 123.49999999999999，不加它就会被判成"不到一半"而向下取整，于是同一把尺子上
 * "12.35 往哪边靠"取决于二进制表示而不是十进制直觉。加上之后是稳定的四舍五入。
 */
export function snapToStep(value: number, step = MINOR_TICK_MM): number {
  if (!(step > 0)) return value;
  return Number((Math.round(value / step + 1e-9) * step).toFixed(2));
}

/**
 * 以 value 为中心的窗口，并整体夹进 [min, max]——尺子不该显示 0 以下或超上限的刻度。
 * 取值范围比窗口还窄时直接返回整个范围（否则会出现 from > to）。
 */
export function rulerWindow(
  value: number,
  min: number,
  max: number,
  span = RULER_SPAN_MM,
): RulerWindow {
  const safeSpan = Math.min(span, max - min);
  const half = safeSpan / 2;
  const from = Math.min(Math.max(value - half, min), max - safeSpan);
  return { from: Number(from.toFixed(2)), to: Number((from + safeSpan).toFixed(2)) };
}

/** 刻度类型按"十分之一毫米"的整数计数判定，避免浮点误差把 12.0 判成非整。 */
function kindOf(mm: number): TickKind {
  const tenths = Math.round(mm * 10);
  if (tenths % Math.round(MAJOR_TICK_MM * 10) === 0) return 'major';
  if (tenths % Math.round(MEDIUM_TICK_MM * 10) === 0) return 'medium';
  return 'minor';
}

/** 窗口内的全部刻度（含像素位置）。pxPerMm = 尺宽 / (to - from)。 */
export function rulerTicks(window: RulerWindow, pxPerMm: number): Tick[] {
  const ticks: Tick[] = [];
  // 用整数索引推进，避免 mm += 0.1 累积漂移（否则刻度会越走越偏）
  const first = Math.ceil(window.from / MINOR_TICK_MM - 1e-9);
  const last = Math.floor(window.to / MINOR_TICK_MM + 1e-9);
  for (let index = first; index <= last; index += 1) {
    const mm = Number((index * MINOR_TICK_MM).toFixed(2));
    // 位置取到 3 位小数：窗口左端常常不是整刻度，相减会留下 49.999999999998934 这种尾巴，
    // canvas 画不出这个精度，留着只会让断言与调试都变难
    const x = Number(((mm - window.from) * pxPerMm).toFixed(3));
    ticks.push({ mm, kind: kindOf(mm), x });
  }
  return ticks;
}

/**
 * 拖拽 → 新值。按像素位移换算成毫米，再吸附到步进并夹住范围。
 * 拖动方向按"滑块直觉"：往右拖 = 数值变大。
 */
export function valueFromDrag(
  startValue: number,
  dxPx: number,
  pxPerMm: number,
  min: number,
  max: number,
  step = MINOR_TICK_MM,
): number {
  if (!(pxPerMm > 0)) return clampMm(startValue, min, max);
  return clampMm(snapToStep(startValue + dxPx / pxPerMm, step), min, max);
}

/**
 * 读数格式：一位小数（步进就是 0.1），但整数不拖一个 ".0"——尺子上写 "12" 比 "12.0" 清爽。
 * 与 sizes.ts 的 formatMillimeters 分开：那个用于表单回显（最多两位小数），这个专供尺子读数。
 */
export function formatReading(mm: number): string {
  return Number(mm.toFixed(1)).toString();
}

/** 读数的整数与小数部分分开返回，便于把小数位做小一号（现代量测 UI 的常见排版）。 */
export function readingParts(mm: number): { integer: string; fraction: string } {
  const text = mm.toFixed(1);
  const [integer, fraction = '0'] = text.split('.');
  return { integer: integer ?? '0', fraction };
}

/** 与 AI 建议的差（mm）；没有建议时返回 null。用于在尺子上标"还差多少"。 */
export function deltaFromSuggestion(value: number, suggestion: number | null | undefined): number | null {
  if (suggestion === null || suggestion === undefined || !Number.isFinite(suggestion)) return null;
  return Number((value - suggestion).toFixed(2));
}

/**
 * AI 建议在尺子上的落点。
 *
 * <p>后端给的建议带两位小数（实测 6.85），而尺子的步进是 0.1mm——**尺上没有 6.85 这个刻度**。
 * 若"跳到建议"把值对到 6.9、差值却仍按未吸附的 6.85 算，用户会看到
 * "我明明点了跳到建议，怎么还显示差 +0.05"，像是没跳准。
 *
 * <p>所以记号位置、跳转目标、差值基准三者统一用**吸附后的值**，原始建议值另外带出来
 * 给按钮文案用（信息不丢：按钮上照样写"跳到 AI 6.85"）。
 */
export function suggestionTarget(
  aiValue: number | null | undefined,
  min: number,
  max: number,
  step = MINOR_TICK_MM,
): { raw: number; target: number } | null {
  if (aiValue === null || aiValue === undefined || !Number.isFinite(aiValue)) return null;
  const raw = clampMm(aiValue, min, max);
  return { raw, target: snapToStep(raw, step) };
}
