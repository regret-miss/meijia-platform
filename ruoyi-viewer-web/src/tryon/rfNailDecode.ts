import type { CropRect } from './segmenter';

/** 自训ep79已验证契约，见m0_measure.py；FP32/RGB、无NMS。 */
export const RF_INPUT_SIZE = 312;
export const RF_MASK_SIZE = 256;
export interface RfNail {
  query: number;
  score: number;
  crop: CropRect;
  mask: Uint8Array;
  size: number;
}

export function rfInput(rgba: Uint8ClampedArray): Float32Array {
  const plane = RF_INPUT_SIZE ** 2;
  if (rgba.length !== plane * 4) throw new Error('RF输入尺寸不符');
  const input = new Float32Array(plane * 3);
  const mean = [.485, .456, .406], std = [.229, .224, .225];
  for (let c = 0; c < 3; c++) for (let i = 0; i < plane; i++) input[c * plane + i] = (rgba[i * 4 + c] / 255 - mean[c]) / std[c];
  return input;
}

const sigmoid = (value: number) => 1 / (1 + Math.exp(-value));

/** sigmoid后双线性插值，再二值化；坐标对齐OpenCV half-pixel，不插值二值logit。 */
export function decodeRfNails(
  boxes: Float32Array, labels: Float32Array, logits: Float32Array,
  frame: { width: number; height: number },
): RfNail[] {
  if (boxes.length !== 400 || labels.length !== 200 || logits.length !== 100 * 78 * 78
    || !(frame.width > 0 && frame.height > 0)) throw new Error('RF输出契约不符');
  const nails: RfNail[] = [];
  for (let q = 0; q < 100; q++) {
    const score = sigmoid(labels[q * 2]);
    if (!(score > .4)) continue;
    const [cx, cy, bw, bh] = boxes.subarray(q * 4, q * 4 + 4);
    if (![cx, cy, bw, bh].every(Number.isFinite) || bw <= 0 || bh <= 0) continue;
    const left = Math.max(0, Math.trunc((cx - bw / 2) * frame.width));
    const top = Math.max(0, Math.trunc((cy - bh / 2) * frame.height));
    const right = Math.min(frame.width, Math.ceil((cx + bw / 2) * frame.width));
    const bottom = Math.min(frame.height, Math.ceil((cy + bh / 2) * frame.height));
    if (right <= left || bottom <= top) continue;
    const crop = { x: left, y: top, width: right - left, height: bottom - top };
    const probabilities = Float32Array.from(logits.subarray(q * 78 * 78, (q + 1) * 78 * 78), sigmoid);
    const mask = new Uint8Array(RF_MASK_SIZE ** 2);
    for (let y = 0; y < RF_MASK_SIZE; y++) for (let x = 0; x < RF_MASK_SIZE; x++) {
      // 先对应原图二值mask的像素，再以最近邻采样到框内256²（与定格契约一致）。
      const px = left + Math.floor(x * crop.width / RF_MASK_SIZE);
      const py = top + Math.floor(y * crop.height / RF_MASK_SIZE);
      const sx = Math.max(0, Math.min(77, (px + .5) * 78 / frame.width - .5));
      const sy = Math.max(0, Math.min(77, (py + .5) * 78 / frame.height - .5));
      const x0 = Math.floor(sx), y0 = Math.floor(sy), x1 = Math.min(77, x0 + 1), y1 = Math.min(77, y0 + 1);
      const fx = sx - x0, fy = sy - y0;
      const a = probabilities[y0 * 78 + x0] * (1 - fx) + probabilities[y0 * 78 + x1] * fx;
      const b = probabilities[y1 * 78 + x0] * (1 - fx) + probabilities[y1 * 78 + x1] * fx;
      mask[y * RF_MASK_SIZE + x] = a * (1 - fy) + b * fy > .5 ? 1 : 0;
    }
    if (mask.some(Boolean)) nails.push({ query: q, score, crop, mask, size: RF_MASK_SIZE });
  }
  return nails;
}
