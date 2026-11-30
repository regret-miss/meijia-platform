// 简化光照估计（方案 §4 AR-3 Step 2）：取视频帧的平均亮度/色温，调环境光强度与色温，
// 让甲片高光跟随环境、避免「贴上去的塑料感」。纯函数，Node 可单测。
export interface LightEstimate {
  /** 灯光颜色（已按白平衡归一化，1 = 保持原色） */
  color: [number, number, number];
  /** 环境光强度倍率 */
  intensity: number;
  /** 暖冷倾向：>0 偏暖（R 多于 B）、<0 偏冷 */
  warmth: number;
}

/** 色偏只吃一半：全吃会把甲片染花，视觉上反而不自然。 */
const TINT_STRENGTH = 0.5;
/** 强度范围：太暗/太亮都夹住，避免甲片忽明忽暗。 */
const MIN_INTENSITY = 0.5;
const MAX_INTENSITY = 3;

/** 由 RGBA 像素（任意小图，如 16×16）估计环境光。 */
export function estimateLight(pixels: Uint8ClampedArray): LightEstimate {
  let red = 0;
  let green = 0;
  let blue = 0;
  let count = 0;
  for (let index = 0; index + 3 < pixels.length; index += 4) {
    red += pixels[index] ?? 0;
    green += pixels[index + 1] ?? 0;
    blue += pixels[index + 2] ?? 0;
    count += 1;
  }
  if (count === 0) {
    return { color: [1, 1, 1], intensity: 1, warmth: 0 };
  }
  red /= count;
  green /= count;
  blue /= count;
  const luminance = (0.2126 * red + 0.7152 * green + 0.0722 * blue) / 255;
  const peak = Math.max(red, green, blue, 1);
  const tint: [number, number, number] = [red / peak, green / peak, blue / peak];
  return {
    color: [
      1 + (tint[0] - 1) * TINT_STRENGTH,
      1 + (tint[1] - 1) * TINT_STRENGTH,
      1 + (tint[2] - 1) * TINT_STRENGTH,
    ],
    intensity: Math.min(MAX_INTENSITY, Math.max(MIN_INTENSITY, 0.5 + luminance * 2)),
    warmth: (red - blue) / 255,
  };
}

/** 归一化的视频帧绘制尺寸：只为取平均色，越小越省（16×16 = 256 个采样点）。 */
export const LIGHT_SAMPLE_SIZE = 16;