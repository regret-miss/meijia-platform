/**
 * 标定线（§5.4 MANUAL 模式）：用户在照片上拖出已知长度的一段，后端据此算 pixelsPerMM。
 * 这里只做前端该做的两件事：把**显示坐标**换算成**原图像素坐标**（坐标契约），以及提供常用参照物。
 */

/** 常用参照物。取标准尺寸，避免"随手拿个东西"引入误差。 */
export const REFERENCE_PRESETS: Array<{ key: string; label: string; knownMm: number }> = [
  { key: 'card', label: '银行卡长边 85.6mm', knownMm: 85.6 },
  { key: 'card-short', label: '银行卡短边 53.98mm', knownMm: 53.98 },
  { key: 'coin-1', label: '1 元硬币直径 25mm', knownMm: 25 },
  { key: 'coin-5', label: '5 角硬币直径 20.5mm', knownMm: 20.5 },
];

export interface Point {
  x: number;
  y: number;
}

/** 画布显示 → 原图像素。scale 是"显示尺寸 / 原图尺寸"，offset 是画面在容器里的偏移。 */
export interface ViewTransform {
  scale: number;
  offsetX: number;
  offsetY: number;
}

export function toImagePoint(point: Point, transform: ViewTransform): Point {
  return {
    x: (point.x - transform.offsetX) / transform.scale,
    y: (point.y - transform.offsetY) / transform.scale,
  };
}

/** 原图像素 → 画布显示（放大镜与叠加层都要用同一套换算，避免两套坐标各自漂移）。 */
export function toDisplayPoint(point: Point, transform: ViewTransform): Point {
  return {
    x: point.x * transform.scale + transform.offsetX,
    y: point.y * transform.scale + transform.offsetY,
  };
}

/** 把点夹进原图范围，防止拖出画面后提交越界坐标。 */
export function clampToImage(point: Point, imageWidth: number, imageHeight: number): Point {
  return {
    x: Math.min(Math.max(point.x, 0), imageWidth),
    y: Math.min(Math.max(point.y, 0), imageHeight),
  };
}

/** 线段长度（原图像素）。 */
export function lineLength(from: Point, to: Point): number {
  return Math.hypot(to.x - from.x, to.y - from.y);
}

/** 把一个数值夹进 [min, max]（放大镜贴着画面边缘时要停在里面，不能溢出容器）。 */
export function clampScalar(value: number, min: number, max: number): number {
  if (max < min) return min;
  return Math.min(Math.max(value, min), max);
}

/**
 * 线段是否够长。太短的标定线会把 pixelsPerMM 放大到不可用（分母抖动被线性放大），
 * 所以要求至少 40px；这是工程下限，不是精度承诺。
 */
export const MIN_CALIBRATION_PX = 40;

export function calibrationWarnings(from: Point, to: Point, knownMm: number): string[] {
  const warnings: string[] = [];
  const length = lineLength(from, to);
  if (length < MIN_CALIBRATION_PX) warnings.push(`标定线太短（${length.toFixed(0)}px），请拉长一点`);
  if (knownMm < 1 || knownMm > 300) warnings.push('参照物长度需在 1~300mm 之间');
  return warnings;
}

/** 吸附容差（度）：用户沿卡边拖时手不会正好水平，这个范围内自动摆正。 */
export const SNAP_TOLERANCE_DEG = 5;

/**
 * 把线段吸附到水平或垂直（贴银行卡长边/短边时几乎总是要正对）。
 *
 * <p>只动 `moving` 那一端，另一端是用户的锚点；吸附后长度按投影重算——
 * 不是简单地把 y 抹平（那会悄悄改变线段长度，进而改变 pixelsPerMM）。
 */
export function snapToAxis(anchor: Point, moving: Point, toleranceDeg = SNAP_TOLERANCE_DEG): Point {
  const dx = moving.x - anchor.x;
  const dy = moving.y - anchor.y;
  if (Math.hypot(dx, dy) < 1e-6) return moving;
  const angle = (Math.atan2(dy, dx) * 180) / Math.PI;
  const nearHorizontal = Math.min(Math.abs(angle), Math.abs(Math.abs(angle) - 180)) <= toleranceDeg;
  const nearVertical = Math.abs(Math.abs(angle) - 90) <= toleranceDeg;
  // 摆正就是"把另一个方向的分量归零"：长度随之变成投影长度，这是刻意的（沿边拖本来就是取投影）
  if (nearHorizontal) return { x: moving.x, y: anchor.y };
  if (nearVertical) return { x: anchor.x, y: moving.y };
  return moving;
}

/** 点到线段的距离（原图像素）。拖整条线、以及端点命中判定都要用。 */
export function distanceToSegment(point: Point, from: Point, to: Point): number {
  const dx = to.x - from.x;
  const dy = to.y - from.y;
  const lengthSquared = dx * dx + dy * dy;
  if (lengthSquared < 1e-12) return lineLength(point, from);
  let t = ((point.x - from.x) * dx + (point.y - from.y) * dy) / lengthSquared;
  t = Math.min(1, Math.max(0, t));
  return Math.hypot(point.x - (from.x + t * dx), point.y - (from.y + t * dy));
}

/** 整体平移线段，并把两端一起夹回图内（拖到边界时整条线跟着停，而不是被拉变形）。 */
export function translateSegment(
  from: Point,
  to: Point,
  dx: number,
  dy: number,
  imageWidth: number,
  imageHeight: number,
): { from: Point; to: Point } {
  const minX = Math.min(from.x, to.x);
  const maxX = Math.max(from.x, to.x);
  const minY = Math.min(from.y, to.y);
  const maxY = Math.max(from.y, to.y);
  const clampedDx = Math.min(Math.max(dx, -minX), imageWidth - maxX);
  const clampedDy = Math.min(Math.max(dy, -minY), imageHeight - maxY);
  return {
    from: { x: from.x + clampedDx, y: from.y + clampedDy },
    to: { x: to.x + clampedDx, y: to.y + clampedDy },
  };
}