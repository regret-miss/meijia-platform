import type { FrozenResult } from '../api/freeze';
import { decodeMaskBits } from '../measure/nails.ts';
import { maskPose, nearestComponent } from './maskPose.ts';

export function closestFrozenTip(tips: { x: number; y: number }[], center: { x: number; y: number }, frame: { width: number; height: number }) {
  return [...tips].sort((a, b) =>
    Math.hypot((a.x - center.x) * frame.width, (a.y - center.y) * frame.height)
    - Math.hypot((b.x - center.x) * frame.width, (b.y - center.y) * frame.height))[0];
}

/** 返回接口帧的坐标应等比映回原视频；镜像只在显示层，不能翻后端mask。 */
export function frozenSelection(result: FrozenResult, index: number, frame: { width: number; height: number }) {
  const item = result.nails[index];
  if (!item || !frame.width || !frame.height) throw new Error('没有找到要贴合的甲面。');
  const [left, top, right, bottom] = item.box;
  const crop = {
    x: left * frame.width / result.imageWidth,
    y: top * frame.height / result.imageHeight,
    width: (right - left) * frame.width / result.imageWidth,
    height: (bottom - top) * frame.height / result.imageHeight,
  };
  const mask = nearestComponent(decodeMaskBits(item.maskBits, 256), 256, 128, 128);
  const pose = maskPose(mask, 256, crop, frame.width, frame.height);
  if (!pose) throw new Error('该甲面边缘不完整，请重新定格。');
  return { mask, pose, crop, size: 256 };
}
