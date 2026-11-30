// 从分割 mask 提取甲片位姿（方案 §4 AR-2：伸展「mask 质心 + PCA 主轴替代纯关键点估计」）。
// 纯函数、不碰 DOM，可在 Node 里单测（见 test/maskPose.test.mjs）。
import type { CropRect } from './segmenter';

/** 甲片位姿；坐标归一化到整帧（x、y ∈ [0,1]），角度为图像坐标系（x 向右、y 向下，与关键点同口径）。 */
export interface MaskPose {
  /** 主轴方向（弧度） */
  angle: number;
  /** 前景占比（0~1），用于判断这一帧可信不可信 */
  coverage: number;
  /** 沿主轴跨度（归一化到帧宽） */
  length: number;
  pixels: number;
  /** 垂直主轴跨度（归一化到帧高） */
  width: number;
  /** 以质心为锚的完整视觉跨度；与 length 同分母，仅用于显示，不用于测量。 */
  renderLength?: number;
  /** 以质心为锚的完整视觉跨度；与 width 同分母，仅用于显示，不用于测量。 */
  renderWidth?: number;
  x: number;
  y: number;
}

/** 连通域最小像素数：低于此值当噪点丢弃（256×256 下 24px ≈ 万分之四）。 */
const MIN_COMPONENT_PIXELS = 24;

/**
 * 取「最靠近给定点」的连通域。
 * 训练口径下 mask 覆盖裁剪内**所有**指甲（见 F:\nail_project\scripts\unet\nail_crops.py），
 * 所以推理时要按连通域挑出目标甲；指尖裁剪场景用最近邻比用最大面积更稳。
 * 可选 reference 只供连续性候选评估：有重叠域按交并比排序，默认实时调用仍不传。
 */
export function nearestComponent(
  mask: Uint8Array,
  size: number,
  centerX: number,
  centerY: number,
  reference?: Uint8Array,
): Uint8Array {
  const labels = new Int32Array(size * size).fill(-1);
  const queue = new Int32Array(size * size);
  let bestLabel = -1;
  let bestDistance = Number.POSITIVE_INFINITY;
  let bestOverlap = 0;
  const referencePixels = reference?.reduce((sum, value) => sum + Number(Boolean(value)), 0) ?? 0;
  let label = 0;
  for (let start = 0; start < mask.length; start += 1) {
    if (!mask[start] || labels[start] !== -1) continue;
    let head = 0;
    let tail = 0;
    queue[tail] = start;
    tail += 1;
    labels[start] = label;
    let sumX = 0;
    let sumY = 0;
    let count = 0;
    let intersection = 0;
    while (head < tail) {
      const index = queue[head];
      head += 1;
      const x = index % size;
      const y = (index - x) / size;
      sumX += x;
      sumY += y;
      count += 1;
      if (reference?.[index]) intersection += 1;
      const neighbors = [index - 1, index + 1, index - size, index + size];
      for (const [order, neighbor] of neighbors.entries()) {
        if (neighbor < 0 || neighbor >= mask.length) continue;
        if (order === 0 && x === 0) continue;
        if (order === 1 && x === size - 1) continue;
        if (!mask[neighbor] || labels[neighbor] !== -1) continue;
        labels[neighbor] = label;
        queue[tail] = neighbor;
        tail += 1;
      }
    }
    if (count >= MIN_COMPONENT_PIXELS) {
      const distance = Math.hypot(sumX / count - centerX, sumY / count - centerY);
      // 有历史目标时只关联与传播轮廓有交集的域；交并比排序不引入新距离阈值。
      const overlap = intersection / (referencePixels + count - intersection);
      if (reference ? intersection > 0 && (overlap > bestOverlap || (overlap === bestOverlap && distance < bestDistance)) : distance < bestDistance) {
        bestDistance = distance;
        bestOverlap = overlap;
        bestLabel = label;
      }
    }
    label += 1;
  }
  const output = new Uint8Array(mask.length);
  if (bestLabel < 0) return output;
  for (let index = 0; index < mask.length; index += 1) {
    if (labels[index] === bestLabel) output[index] = 1;
  }
  return output;
}

export interface MaskReference {
  mask: Uint8Array;
  size: number;
  crop: CropRect;
  frame: { width: number; height: number };
  tip: { x: number; y: number };
  dip: { x: number; y: number };
}

/** §4 AR-2：把上一成功 mask 经 DIP/TIP 像素基逆采样到本帧 ROI，只作目标关联。 */
export function propagateMask(
  reference: MaskReference,
  tip: { x: number; y: number },
  dip: { x: number; y: number },
  frame: { width: number; height: number },
  crop: CropRect,
  size: number,
): Uint8Array {
  const output = new Uint8Array(size * size);
  const oldX = (reference.tip.x - reference.dip.x) * reference.frame.width;
  const oldY = (reference.tip.y - reference.dip.y) * reference.frame.height;
  const dx = (tip.x - dip.x) * frame.width;
  const dy = (tip.y - dip.y) * frame.height;
  const denominator = dx * dx + dy * dy;
  // 退化关节不能当作无历史而重新抓邻甲，空投影会令本次关联失败。
  if (!(denominator > 0) || !(oldX * oldX + oldY * oldY > 0)) return output;
  const a = (oldX * dx + oldY * dy) / denominator;
  const b = (oldY * dx - oldX * dy) / denominator;
  for (let y = 0; y < size; y += 1) for (let x = 0; x < size; x += 1) {
    const px = crop.x + x / size * crop.width - tip.x * frame.width;
    const py = crop.y + y / size * crop.height - tip.y * frame.height;
    const sourceX = reference.tip.x * reference.frame.width + a * px - b * py;
    const sourceY = reference.tip.y * reference.frame.height + b * px + a * py;
    const mx = Math.round((sourceX - reference.crop.x) / reference.crop.width * reference.size);
    const my = Math.round((sourceY - reference.crop.y) / reference.crop.height * reference.size);
    if (mx >= 0 && mx < reference.size && my >= 0 && my < reference.size && reference.mask[my * reference.size + mx]) output[y * size + x] = 1;
  }
  return output;
}

/**
 * 由 mask 计算甲片位姿：质心定位置，二阶中心矩的 PCA 主轴定朝向，主轴/垂直轴跨度定长宽。
 * 用于位姿是合适的（方案 §4 AR-2 明确写的就是 PCA）；注意与测量线不同——那边测宽用
 * minAreaRect，因为 PCA 对轮廓离群点敏感（见项目记忆），这里只取方向与量级。
 */
export function maskPose(
  mask: Uint8Array,
  size: number,
  crop: CropRect,
  frameWidth: number,
  frameHeight: number,
): MaskPose | null {
  let count = 0;
  let sumX = 0;
  let sumY = 0;
  for (let y = 0; y < size; y += 1) {
    for (let x = 0; x < size; x += 1) {
      if (!mask[y * size + x]) continue;
      count += 1;
      sumX += x;
      sumY += y;
    }
  }
  if (count < MIN_COMPONENT_PIXELS) return null;

  const centerX = sumX / count;
  const centerY = sumY / count;
  const pixelPerMask = crop.width / size;
  const pixelPerMaskY = crop.height / size;
  let mu20 = 0;
  let mu02 = 0;
  let mu11 = 0;
  for (let y = 0; y < size; y += 1) {
    for (let x = 0; x < size; x += 1) {
      if (!mask[y * size + x]) continue;
      const dx = (x - centerX) * pixelPerMask;
      const dy = (y - centerY) * pixelPerMaskY;
      mu20 += dx * dx;
      mu02 += dy * dy;
      mu11 += dx * dy;
    }
  }
  const angle = 0.5 * Math.atan2(2 * mu11, mu20 - mu02);
  const cos = Math.cos(angle);
  const sin = Math.sin(angle);

  let minAlong = Number.POSITIVE_INFINITY;
  let maxAlong = Number.NEGATIVE_INFINITY;
  let minAcross = Number.POSITIVE_INFINITY;
  let maxAcross = Number.NEGATIVE_INFINITY;
  for (let y = 0; y < size; y += 1) {
    for (let x = 0; x < size; x += 1) {
      if (!mask[y * size + x]) continue;
      const dx = (x - centerX) * pixelPerMask;
      const dy = (y - centerY) * pixelPerMaskY;
      const along = dx * cos + dy * sin;
      const across = -dx * sin + dy * cos;
      minAlong = Math.min(minAlong, along);
      maxAlong = Math.max(maxAlong, along);
      minAcross = Math.min(minAcross, across);
      maxAcross = Math.max(maxAcross, across);
    }
  }

  // mask 像素 → 帧像素 → 归一化
  return {
    angle,
    coverage: count / (size * size),
    length: (maxAlong - minAlong) / frameWidth,
    pixels: count,
    width: (maxAcross - minAcross) / frameHeight,
    renderLength: 2 * Math.max(Math.abs(minAlong), Math.abs(maxAlong)) / frameWidth,
    renderWidth: 2 * Math.max(Math.abs(minAcross), Math.abs(maxAcross)) / frameHeight,
    x: (crop.x + centerX * pixelPerMask) / frameWidth,
    y: (crop.y + centerY * pixelPerMaskY) / frameHeight,
  };
}

/** 位姿缩放与 Alpha 采样共用；旧位姿缺字段时兼容，非法或偏小视觉跨度不能截断甲面。 */
export function maskRenderSpans(pose: Pick<MaskPose, 'length' | 'width' | 'renderLength' | 'renderWidth'>): { length: number; width: number } {
  const length = pose.renderLength;
  const width = pose.renderWidth;
  return {
    length: Number.isFinite(length) && length! > 0 ? Math.max(pose.length, length!) : pose.length,
    width: Number.isFinite(width) && width! > 0 ? Math.max(pose.width, width!) : pose.width,
  };
}

/** 指尖裁剪框：以 mcp→tip 定方向，中心略超过指尖，边长取指节长度（五指通用，不再写死食指）。 */
export function fingerCrop(
  mcp: { x: number; y: number },
  tip: { x: number; y: number },
  frameWidth: number,
  frameHeight: number,
  overshoot = 0.15,
  distal?: { x: number; y: number },
): CropRect {
  const mcpX = mcp.x * frameWidth;
  const mcpY = mcp.y * frameHeight;
  const tipX = tip.x * frameWidth;
  const tipY = tip.y * frameHeight;
  const dx = tipX - mcpX;
  const dy = tipY - mcpY;
  const finger = Math.hypot(dx, dy) || 1;
  // 弯指时MCP和TIP在投影中可重合，不能据此裁一个只剩半甲的小框。
  // DIP→TIP是甲床附近的基准；0.35复用既有U-Net训练裁剪margin。
  const distalX = distal ? distal.x * frameWidth : tipX;
  const distalY = distal ? distal.y * frameHeight : tipY;
  const side = Math.max(32, distal ? Math.hypot(tipX - distalX, tipY - distalY) * (1 + 2 * 0.35) : finger);
  const centerX = distal ? (tipX + distalX) / 2 : tipX + (dx / finger) * finger * overshoot;
  const centerY = distal ? (tipY + distalY) / 2 : tipY + (dy / finger) * finger * overshoot;
  const half = side / 2;
  const x = Math.min(Math.max(centerX - half, 0), Math.max(0, frameWidth - side));
  const y = Math.min(Math.max(centerY - half, 0), Math.max(0, frameHeight - side));
  return {
    height: Math.round(Math.min(side, frameHeight - y)),
    width: Math.round(Math.min(side, frameWidth - x)),
    x: Math.round(x),
    y: Math.round(y),
  };
}

/** 质心相对指尖的偏移，换到手指局部坐标（along = 沿 mcp→tip，perp = 垂直）。 */
export interface MaskOffset {
  along: number;
  perp: number;
  /** 有视频帧时，偏移用像素记录，基准跨度用于中间帧的尺度传播。 */
  referenceSpan?: number;
  referenceAngle?: number;
}

export function localOffset(
  pose: { x: number; y: number },
  tip: { x: number; y: number },
  mcp: { x: number; y: number },
  frame?: { width: number; height: number },
): MaskOffset {
  const w = frame?.width ?? 1;
  const h = frame?.height ?? 1;
  const dx = (tip.x - mcp.x) * w;
  const dy = (tip.y - mcp.y) * h;
  const finger = Math.hypot(dx, dy) || 1;
  const ux = dx / finger;
  const uy = dy / finger;
  const ox = (pose.x - tip.x) * w;
  const oy = (pose.y - tip.y) * h;
  const offset = { along: ox * ux + oy * uy, perp: -ox * uy + oy * ux };
  return frame ? { ...offset, referenceSpan: finger, referenceAngle: Math.atan2(dy, dx) } : offset;
}

/**
 * 中间帧的偏移传播（方案 §4 AR-2 Step 6「关键点仿射变换传播」的最小实现）：
 * 用当前帧的 mcp/tip 把局部偏移还原成整帧坐标，手指转向时甲片跟着转，不必每帧跑分割。
 */
export function propagateOffset(
  offset: MaskOffset,
  tip: { x: number; y: number },
  mcp: { x: number; y: number },
  frame?: { width: number; height: number },
): { x: number; y: number } {
  const w = frame?.width ?? 1;
  const h = frame?.height ?? 1;
  const dx = (tip.x - mcp.x) * w;
  const dy = (tip.y - mcp.y) * h;
  const finger = Math.hypot(dx, dy) || 1;
  const ux = dx / finger;
  const uy = dy / finger;
  const scale = offset.referenceSpan ? finger / offset.referenceSpan : 1;
  return {
    x: tip.x + scale * (offset.along * ux - offset.perp * uy) / w,
    y: tip.y + scale * (offset.along * uy + offset.perp * ux) / h,
  };
}

/** §4 AR-2 局部关节包围盒：弯指或粗定位不准时扩到整根手指，保留训练既有 margin。 */
export function fingerRecoveryCrop(points: readonly { x: number; y: number }[], frameWidth: number, frameHeight: number): CropRect {
  const valid = points.filter(point => Number.isFinite(point?.x) && Number.isFinite(point?.y));
  if (!valid.length) throw new Error('未取得完整手指位置');
  const xs = valid.map(point => point.x * frameWidth), ys = valid.map(point => point.y * frameHeight);
  const minX = Math.min(...xs), maxX = Math.max(...xs), minY = Math.min(...ys), maxY = Math.max(...ys);
  const side = Math.min(Math.min(frameWidth, frameHeight), Math.max(32, Math.max(maxX - minX, maxY - minY) * (1 + 2 * .35)));
  return {
    x: Math.round(Math.max(0, Math.min(frameWidth - side, (minX + maxX - side) / 2))),
    y: Math.round(Math.max(0, Math.min(frameHeight - side, (minY + maxY - side) / 2))),
    width: Math.round(side), height: Math.round(side),
  };
}

/** 与裁框边缘相连的 mask 可能被截断，不能当成完整甲片。无额外置信度阈值。 */
export function maskTouchesBorder(mask: Uint8Array, size: number): boolean {
  for (let i = 0; i < size; i++) {
    if (mask[i] || mask[(size - 1) * size + i] || mask[i * size] || mask[i * size + size - 1]) return true;
  }
  return false;
}

/** 恢复框内的完整目标已能装进指尖框时，下次回到指尖框，避免永久放大 ROI。 */
export function maskFitsCrop(mask: Uint8Array, size: number, source: CropRect, target: CropRect): boolean {
  let found = false;
  for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) {
    if (!mask[y * size + x]) continue;
    found = true;
    const left = source.x + x / size * source.width;
    const top = source.y + y / size * source.height;
    const right = source.x + (x + 1) / size * source.width;
    const bottom = source.y + (y + 1) / size * source.height;
    if (left <= target.x || top <= target.y || right >= target.x + target.width || bottom >= target.y + target.height) return false;
  }
  return found;
}

/** 分割间隔帧的视觉位姿；不用于毫米测量。方向、跨度与质心共享同一像素基准。 */
export function propagateMaskPose(
  pose: MaskPose,
  offset: MaskOffset,
  tip: { x: number; y: number },
  mcp: { x: number; y: number },
  frame: { width: number; height: number },
): MaskPose {
  const center = propagateOffset(offset, tip, mcp, frame);
  const dx = (tip.x - mcp.x) * frame.width;
  const dy = (tip.y - mcp.y) * frame.height;
  const span = Math.hypot(dx, dy);
  if (!(span > 0) || !offset.referenceSpan || offset.referenceAngle === undefined) return { ...pose, ...center };
  const delta = Math.atan2(dy, dx) - offset.referenceAngle;
  const scale = span / offset.referenceSpan;
  return {
    ...pose, ...center, angle: pose.angle + delta,
    length: pose.length * scale, width: pose.width * scale,
    ...(pose.renderLength === undefined ? {} : { renderLength: pose.renderLength * scale }),
    ...(pose.renderWidth === undefined ? {} : { renderWidth: pose.renderWidth * scale }),
  };
}
