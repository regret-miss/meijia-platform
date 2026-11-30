import type { HandKeypoints } from './contract';
import { DEFAULT_FINGER, FINGERS, fingerPoints, hasFingerLandmarks } from './fingers.ts';
import { SPAN_RATIO_MIN, SPAN_RATIO_MAX } from './arMeasure.ts';
import { fingerRecoveryCrop, maskPose, nearestComponent, propagateMask, type MaskPose } from './maskPose.ts';
import type { RfNail } from './rfNailDecode';

type Frame = { width: number; height: number };
type Point = { x: number; y: number };
export interface RfAnchor {
  nail: RfNail;
  pose: MaskPose;
  points: HandKeypoints;
  frame: Frame;
  capturedAt: number;
}

function distance(point: Point, a: Point, b: Point, frame: Frame) {
  const dx = (b.x - a.x) * frame.width, dy = (b.y - a.y) * frame.height;
  const px = (point.x - a.x) * frame.width, py = (point.y - a.y) * frame.height;
  const span = dx * dx + dy * dy;
  if (!(span > 0)) return Infinity;
  const t = Math.max(0, Math.min(1, (px * dx + py * dy) / span));
  return Math.hypot(px - t * dx, py - t * dy);
}

/** §5.2已用掌长传播物距尺度；弯指时不把DIP/TIP投影缩短误当距离缩放。 */
export function propagateRfPose(anchor: RfAnchor, points: HandKeypoints, frame: Frame): MaskPose | null {
  if (frame.width !== anchor.frame.width || frame.height !== anchor.frame.height) return null;
  const valid = (point: Point | undefined) => point && Number.isFinite(point.x) && Number.isFinite(point.y);
  if (!hasFingerLandmarks(anchor.points, DEFAULT_FINGER) || !hasFingerLandmarks(points, DEFAULT_FINGER)
    || !valid(anchor.points.wrist) || !valid(anchor.points.middle_mcp) || !valid(points.wrist) || !valid(points.middle_mcp)) return null;
  const old = fingerPoints(anchor.points, DEFAULT_FINGER), next = fingerPoints(points, DEFAULT_FINGER);
  const palm = (p: HandKeypoints) => Math.hypot((p.middle_mcp.x - p.wrist.x) * frame.width, (p.middle_mcp.y - p.wrist.y) * frame.height);
  const oldPalm = palm(anchor.points), newPalm = palm(points);
  const oldAngle = Math.atan2((old.tip.y - old.dip.y) * frame.height, (old.tip.x - old.dip.x) * frame.width);
  const nextAngle = Math.atan2((next.tip.y - next.dip.y) * frame.height, (next.tip.x - next.dip.x) * frame.width);
  const oldSpan = Math.hypot((old.tip.x - old.dip.x) * frame.width, (old.tip.y - old.dip.y) * frame.height);
  const nextSpan = Math.hypot((next.tip.x - next.dip.x) * frame.width, (next.tip.y - next.dip.y) * frame.height);
  if (!(oldPalm > 0 && newPalm > 0 && oldSpan > 0 && nextSpan > 0)) return null;
  const scale = newPalm / oldPalm, delta = nextAngle - oldAngle;
  if (!Number.isFinite(scale) || scale < SPAN_RATIO_MIN || scale > SPAN_RATIO_MAX
    || ![anchor.pose.x, anchor.pose.y, anchor.pose.length, anchor.pose.width, anchor.pose.angle].every(Number.isFinite)) return null;
  const ox = (anchor.pose.x - old.tip.x) * frame.width, oy = (anchor.pose.y - old.tip.y) * frame.height;
  const x = next.tip.x + scale * (ox * Math.cos(delta) - oy * Math.sin(delta)) / frame.width;
  const y = next.tip.y + scale * (ox * Math.sin(delta) + oy * Math.cos(delta)) / frame.height;
  return { ...anchor.pose, x, y, angle: anchor.pose.angle + delta, length: anchor.pose.length * scale, width: anchor.pose.width * scale,
    renderLength: (anchor.pose.renderLength ?? anchor.pose.length) * scale, renderWidth: (anchor.pose.renderWidth ?? anchor.pose.width) * scale };
}

/** 每个检测先归到最近的远节，不强行凑五指；目标缺失时不把邻甲配给食指。 */
export function associateNail(nails: RfNail[], points: HandKeypoints, frame: Frame, previous?: RfAnchor): { nail?: RfNail; pose?: MaskPose; reason: string } {
  if (!hasFingerLandmarks(points, DEFAULT_FINGER)) return { reason: '食指位置未确认，请露出完整手指' };
  const candidates: { nail: RfNail; pose: MaskPose }[] = [];
  for (const nail of nails) {
    const mask = nearestComponent(nail.mask, nail.size, nail.size / 2, nail.size / 2);
    const pose = maskPose(mask, nail.size, nail.crop, frame.width, frame.height);
    if (!pose) continue;
    const ranked = FINGERS.filter(finger => hasFingerLandmarks(points, finger)).map(finger => {
      const p = fingerPoints(points, finger);
      return { finger, value: distance(pose, p.dip, p.tip, frame) };
    }).sort((a, b) => a.value - b.value);
    if (ranked[0].finger !== DEFAULT_FINGER || !Number.isFinite(ranked[0].value) || ranked[0].value === ranked[1]?.value) continue;
    const p = fingerPoints(points, DEFAULT_FINGER);
    const crop = fingerRecoveryCrop([p.mcp, p.pip, p.dip, p.tip], frame.width, frame.height);
    const px = pose.x * frame.width, py = pose.y * frame.height;
    if (px < crop.x || px > crop.x + crop.width || py < crop.y || py > crop.y + crop.height) continue;
    // 图像边缘处被截断的甲面不能作为完整轮廓。
    if (nail.crop.x <= 0 || nail.crop.y <= 0 || nail.crop.x + nail.crop.width >= frame.width || nail.crop.y + nail.crop.height >= frame.height) continue;
    if (previous) {
      const predicted = propagateRfPose(previous, points, frame);
      if (!predicted || !(previous.pose.length > 0)) continue;
      const before = fingerPoints(previous.points, DEFAULT_FINGER);
      const oldSpan = Math.hypot((before.tip.x - before.dip.x) * frame.width, (before.tip.y - before.dip.y) * frame.height);
      const dx = (p.tip.x - p.dip.x) * frame.width, dy = (p.tip.y - p.dip.y) * frame.height;
      const span = Math.hypot(dx, dy);
      if (!(span > 0)) continue;
      const scale = predicted.length / previous.pose.length;
      const dip = { x: p.tip.x - dx / span * oldSpan * scale / frame.width, y: p.tip.y - dy / span * oldSpan * scale / frame.height };
      const reference = propagateMask({ ...previous.nail, frame: previous.frame, tip: before.tip, dip: before.dip }, p.tip, dip, frame, nail.crop, nail.size);
      if (!mask.some((value, index) => Boolean(value && reference[index]))) continue;
    }
    candidates.push({ nail: { ...nail, mask }, pose });
  }
  if (candidates.length !== 1) return { reason: candidates.length ? '甲面归属不明确，请张开手指' : '食指甲面未确认，请露出完整指甲' };
  return { ...candidates[0], reason: '' };
}
