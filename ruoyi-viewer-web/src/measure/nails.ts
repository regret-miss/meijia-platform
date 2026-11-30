import type { Finger, Side } from '../api/handProfile';
import type { NailView } from '../api/measure';

/**
 * 检出结果的纯逻辑：位图解码 + 「哪枚甲对应哪根手指」的默认分配。
 * 分配永远只是**建议**——用户看一眼就能改，因为它依赖拍照方向（§5.4 的铁律是"不从零开始量"，
 * 但最终尺寸以用户确认为准）。
 */

/** 甲面顺序（拇指→小指），左右手各一套，与后端 HandProfileTypes.Finger 同名。 */
export const FINGER_ORDER: Record<Side, Finger[]> = {
  LEFT: ['LEFT_THUMB', 'LEFT_INDEX', 'LEFT_MIDDLE', 'LEFT_RING', 'LEFT_LITTLE'],
  RIGHT: ['RIGHT_THUMB', 'RIGHT_INDEX', 'RIGHT_MIDDLE', 'RIGHT_RING', 'RIGHT_LITTLE'],
};

export const FINGER_LABELS: Record<Side, string[]> = {
  LEFT: ['左拇指', '左食指', '左中指', '左无名指', '左小指'],
  RIGHT: ['右拇指', '右食指', '右中指', '右无名指', '右小指'],
};

/**
 * 手部照片的默认朝向：手背朝上平放时，
 * 左手拇指在画面右侧（按 x 升序依次是小指→拇指），右手拇指在画面左侧（拇指→小指）。
 * 因此左手要按轴递减取，右手按轴递增取。
 *
 * 「轴」不写死成 x：固定按 x 排序只在"五指横向平铺"的照片上成立，竖构图或斜着摆手的照片会
 * 整体错位（实测左手把最小的小指那枚分给了食指）。这里用 5 枚检出框在 x / y 上的极差比大小，
 * 取更大的一轴——那就是手指实际展开的方向；两轴相当（平手）时仍取 x，保证行为可预期。
 * 拇指在哪一侧仍是用户的判断，反转开关照旧。
 */
export function sortedByFingerOrder(nails: NailView[], side: Side, reversed = false): NailView[] {
  const ascending = side === 'RIGHT';
  const horizontal = spreadOf(nails, 0) >= spreadOf(nails, 1);
  const sorted = [...nails].sort((a, b) => {
    const delta = horizontal ? a.box[0] - b.box[0] : a.box[1] - b.box[1];
    return ascending ? delta : -delta;
  });
  return reversed ? sorted.reverse() : sorted;
}

/** 检出框左边界（axis=0）或上边界（axis=1）的极差：手指展开方向的判据。 */
function spreadOf(nails: NailView[], axis: 0 | 1): number {
  if (nails.length < 2) return 0;
  const values = nails.map((nail) => nail.box[axis]!);
  return Math.max(...values) - Math.min(...values);
}

export interface Suggestion {
  finger: Finger;
  label: string;
  nail: NailView;
  /** 后端给的毫米（未标定时为 null）。 */
  widthMm: number | null;
  lengthMm: number | null;
  /** 是否落在 §5.4 的合理区间 8~20mm；越界只提示不阻拦。 */
  plausible: boolean;
}

/** 把检出的甲按默认朝向分配到五指，产出"AI 建议"表。超出五枚的部分忽略（一只手最多五枚）。 */
export function suggestSizes(nails: NailView[], side: Side, reversed = false): Suggestion[] {
  const ordered = sortedByFingerOrder(nails, side, reversed).slice(0, 5);
  const fingers = FINGER_ORDER[side];
  const labels = FINGER_LABELS[side];
  return ordered.map((nail, index) => ({
    finger: fingers[index]!,
    label: labels[index]!,
    nail,
    widthMm: nail.widthMm,
    lengthMm: nail.lengthMm,
    plausible: nail.widthMm === null || (nail.widthMm >= 8 && nail.widthMm <= 20),
  }));
}

/**
 * 解码 mask 位图（行优先，每字节 8 像素，低位在前）→ 0/1 数组。
 * 前端只拿它画半透明覆盖层，不做几何计算（几何一律以后端 minAreaRect 结果为准）。
 */
export function decodeMaskBits(bits: string, size: number): Uint8Array {
  const binary = atob(bits);
  const mask = new Uint8Array(size * size);
  for (let index = 0; index < mask.length; index += 1) {
    const byte = binary.charCodeAt(index >> 3);
    mask[index] = (byte >> (index & 7)) & 1;
  }
  return mask;
}

/** mask → 与 box 同形的覆盖画布（由调用方按 box 拉伸绘制）。 */
export function maskToCanvas(mask: Uint8Array, size: number): HTMLCanvasElement {
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const context = canvas.getContext('2d');
  if (!context) throw new Error('无法创建 2D 画布上下文');
  const image = context.createImageData(size, size);
  for (let index = 0; index < mask.length; index += 1) {
    if (!mask[index]) continue;
    image.data[index * 4] = 215;
    image.data[index * 4 + 1] = 196;
    image.data[index * 4 + 2] = 163;
    image.data[index * 4 + 3] = 150;
  }
  context.putImageData(image, 0, 0);
  return canvas;
}

/** AI 检出数与人手五指数的差异提示（照片裁剪/多手时会出现）。 */
export function coverageHint(nails: NailView[]): string {
  if (nails.length === 5) return '检出 5 枚，已按默认朝向对应五指';
  if (nails.length > 5) return `检出 ${nails.length} 枚（多于五指），已取靠前的 5 枚，请核对`;
  return `只检出 ${nails.length} 枚，请核对缺哪根手指，必要时重拍`;
}