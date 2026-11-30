import type { HandKeypoints } from './contract';
import type { MaskPose } from './maskPose';
import { maskRenderSpans } from './maskPose.ts';

/**
 * 甲面在 AR 叠加空间的贴合位姿（方案 §4 AR-2）。
 *
 * <p>为什么单独一个模块：这三件事**此前都是按"对称球体占位"写的**，换成有方向、细长的甲面后
 * 三处语义同时失配，而且球体看不出朝向，所以朝向公式从来没被验证过：
 * ① **朝向差 90°**：局部 +y（甲根→甲尖）没有对齐到甲长轴，手指朝右时甲面朝上；
 * ② **原点**：甲面几何的局部原点是甲面中心（`nailSurface` 已居中），却被摆到指尖上 → 整片伸到指尖外；
 * ③ **尺度**：`|tip-mcp| × 0.28` 是给球体调的魔法系数，且 `|tip-mcp|` 用**归一化**坐标算——
 *    归一化空间各向异性（x 除以帧宽、y 除以帧高），同一个手指横放与竖放会算出不同的"长度"。
 *
 * <p>现在：位置/朝向/尺寸优先取**分割 mask**（它本来就是从可见指甲轮廓算出来的），
 * 关键点只在没有 mask 时兜底；所有像素量都先在视频像素空间算，再按各自分母折成正交空间量。
 *
 * <p>纯函数、不碰 DOM（见 test/nailPlacement.test.mjs）。
 */

export interface Frame {
  width: number;
  height: number;
}

/** 甲面位姿。位置用**归一化图像坐标**（y 向下），与关键点同口径；调用方负责翻转成正交空间。 */
export interface NailPlacement {
  x: number;
  y: number;
  /** 甲长轴在图像空间的方位角（atan2 口径）。调用方先平滑它，再用 `nailRotationZ` 求渲染旋转。 */
  axisAngle: number;
  /** 沿甲宽方向的缩放（正交单位）。 */
  scaleX: number;
  /** 沿甲长方向的缩放（正交单位）。 */
  scaleY: number;
  /** 位姿来源：mask 更贴合可见指甲轮廓，关键点只是兜底。 */
  source: 'mask' | 'landmarks';
}

/**
 * 甲床长度占 dip→tip 距离的比例。
 * 远节指骨大致就是"甲根到甲尖"，所以取 1.0；真机观感需要时在这里调（不要散在页面里）。
 */
export const NAIL_BED_LENGTH_RATIO = 1;
/** 甲床中心相对 dip→tip 中点的偏移（沿指尖方向，按甲长比例）：甲面略偏指尖一侧更自然。 */
export const NAIL_BED_CENTER_BIAS = 0.05;

/**
 * 正交空间里，沿**图像方向** (dx,dy) 走 1 个单位对应多少视频像素。
 *
 * <p>正交相机把 [0,1]² 铺满叠加画布，而画布是按视频比例摆的，所以 1 个正交单位在 x 方向等于
 * 帧宽像素、在 y 方向等于帧高像素——**两轴不同**。任何"把像素长度换算成正交长度"的地方都必须
 * 经过它，否则甲面尺寸会随手指朝向变化（横放一个值、竖放另一个值）。
 */
export function pixelsPerOrthoUnit(dx: number, dy: number, frame: Frame): number {
  const length = Math.hypot(dx, dy);
  if (!(length > 0)) return frame.width;
  const ux = dx / length;
  const uy = dy / length;
  return Math.hypot(ux * frame.width, uy * frame.height);
}

/**
 * 甲面局部 +y（甲根→甲尖）对齐到图像方向 (dx,dy) 时所需的 `rotation.z`。
 *
 * <p>局部 +y 绕 z 旋转 θ 后指向 (-sinθ, cosθ)；正交空间的 y 轴向上而图像 y 向下，
 * 所以图像方向 (dx,dy) 在正交空间是 (dx,-dy)。解得 θ = atan2(-dx, -dy)。
 * 手指朝右（dx=1,dy=0）时 θ = -π/2，甲面朝右——旧公式给 0，甲面朝上，整整差 90°。
 */
export function nailRotationZ(dx: number, dy: number): number {
  return Math.atan2(-dx, -dy);
}

/**
 * 视频像素中的正交基逐轴归一化为渲染矩阵。
 * 非方形视频不能直接在 [0,1]² 中旋转，否则斜向甲面会剪切并偏离手指方向。
 * axisAngle 可传入平滑后的角度；宽长仍从原位姿还原，不能因平滑而改变像素尺度。
 */
export function nailScreenMatrix(placement: NailPlacement, frame: Frame, axisAngle = placement.axisAngle): number[] {
  const widthPx = placement.scaleX * pixelsPerOrthoUnit(-Math.sin(placement.axisAngle), Math.cos(placement.axisAngle), frame);
  const alongPx = placement.scaleY * pixelsPerOrthoUnit(Math.cos(placement.axisAngle), Math.sin(placement.axisAngle), frame);
  const ux = Math.cos(axisAngle);
  const uy = Math.sin(axisAngle);
  return [
    -uy * widthPx / frame.width, -ux * widthPx / frame.height, 0, 0,
    ux * alongPx / frame.width, -uy * alongPx / frame.height, 0, 0,
    0, 0, Math.min(placement.scaleX, placement.scaleY), 0,
    placement.x, 1 - placement.y, 0, 1,
  ];
}

/** 像素量 → 位姿的公共装配。所有输入都必须是**视频像素**。 */
function fromPixels(
  center: { x: number; y: number },
  direction: { x: number; y: number },
  lengthPx: number,
  widthPx: number,
  frame: Frame,
  aspect: number,
  source: NailPlacement['source'],
): NailPlacement | null {
  const dirLength = Math.hypot(direction.x, direction.y);
  if (!(dirLength > 0) || !(lengthPx > 0) || !(widthPx > 0) || !(aspect > 0)) return null;
  const ux = direction.x / dirLength;
  const uy = direction.y / dirLength;
  // 甲长轴方向的单位换算因子；甲宽方向取垂直方向（-uy, ux）
  const perUnitAlong = pixelsPerOrthoUnit(ux, uy, frame);
  const perUnitAcross = pixelsPerOrthoUnit(-uy, ux, frame);
  if (!(perUnitAlong > 0) || !(perUnitAcross > 0)) return null;
  return {
    x: center.x / frame.width,
    y: center.y / frame.height,
    axisAngle: Math.atan2(uy, ux),
    // 甲面网格宽恒为 1、长 = aspect：要让显示出来的宽/长等于实测像素，就得分轴缩放
    scaleX: widthPx / perUnitAcross,
    scaleY: lengthPx / (aspect * perUnitAlong),
    source,
  };
}

/**
 * 用分割 mask 的位姿（质心 + PCA 长轴 + 沿轴/垂直跨度）定位甲面。
 *
 * <p>`tip` 只用来消除 PCA 的 180° 歧义（长轴没有方向，得看哪一端靠指尖）。
 * 注意 `maskPose.length` 归一化到**帧宽**、`width` 归一化到**帧高**，两者分母不同。
 */
export function placementFromMask(
  pose: MaskPose,
  tip: { x: number; y: number } | null,
  frame: Frame,
  aspect: number,
): NailPlacement | null {
  if (!(frame.width > 0) || !(frame.height > 0)) return null;
  const center = { x: pose.x * frame.width, y: pose.y * frame.height };
  const renderSpans = maskRenderSpans(pose);
  let angle = pose.angle;
  if (tip) {
    const towardTip = { x: tip.x * frame.width - center.x, y: tip.y * frame.height - center.y };
    // 在像素空间做点积：归一化空间的点积会被各向异性带偏，虽然只取符号也不该凑合
    if (Math.cos(angle) * towardTip.x + Math.sin(angle) * towardTip.y < 0) angle += Math.PI;
  }
  return fromPixels(
    center,
    { x: Math.cos(angle), y: Math.sin(angle) },
    renderSpans.length * frame.width,
    renderSpans.width * frame.height,
    frame,
    aspect,
    'mask',
  );
}

/**
 * 没有 mask 时的兜底：用食指的 dip→tip 当甲床（远节指骨 ≈ 甲根到甲尖）。
 * 比原来的"|tip-mcp| × 0.28"有依据——那是给球体调的系数，且随手指朝向漂。
 */
export function placementFromLandmarks(
  keypoints: HandKeypoints,
  frame: Frame,
  aspect: number,
): NailPlacement | null {
  if (!(frame.width > 0) || !(frame.height > 0)) return null;
  const dip = { x: keypoints.index_dip.x * frame.width, y: keypoints.index_dip.y * frame.height };
  const tip = { x: keypoints.index_tip.x * frame.width, y: keypoints.index_tip.y * frame.height };
  const direction = { x: tip.x - dip.x, y: tip.y - dip.y };
  const span = Math.hypot(direction.x, direction.y);
  if (!(span > 0)) return null;
  const lengthPx = span * NAIL_BED_LENGTH_RATIO;
  const center = {
    x: (dip.x + tip.x) / 2 + (direction.x / span) * lengthPx * NAIL_BED_CENTER_BIAS,
    y: (dip.y + tip.y) / 2 + (direction.y / span) * lengthPx * NAIL_BED_CENTER_BIAS,
  };
  return fromPixels(center, direction, lengthPx, lengthPx / aspect, frame, aspect, 'landmarks');
}

/** 组合入口：有 mask 用 mask，否则退关键点；都没有返回 null（页面据此隐藏甲面）。 */
export function nailPlacement(input: {
  pose?: MaskPose | null;
  keypoints?: HandKeypoints | null;
  frame: Frame;
  aspect: number;
}): NailPlacement | null {
  const { pose, keypoints, frame, aspect } = input;
  if (pose && keypoints) {
    const fromMask = placementFromMask(pose, keypoints.index_tip, frame, aspect);
    if (fromMask) return fromMask;
  }
  if (keypoints) return placementFromLandmarks(keypoints, frame, aspect);
  return null;
}
