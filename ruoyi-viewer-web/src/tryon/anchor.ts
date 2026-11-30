import type { HandKeypoints } from './contract';

/** 甲片锚点，全部基于归一化图像坐标（x、y ∈ [0,1]）。 */
export interface Anchor {
  /** 锚点横坐标 */
  x: number;
  /** 锚点纵坐标 */
  y: number;
  /** 甲片朝向（弧度），取自 index_mcp→index_tip 连线方向 */
  angle: number;
  /** 指节长度（归一化），用于按远近自适应甲片尺度 */
  fingerLength: number;
}

/**
 * 食指甲片锚点（方案 §4 AR-1 Step 4）：位置与朝向都取自 index_mcp→index_tip 连线。
 * 位置取指尖——甲面位于指尖末端；尺度用指节长度做自适应，手前后移动时甲片不会忽大忽小。
 */
export function indexAnchor(keypoints: HandKeypoints): Anchor {
  const mcp = keypoints.index_mcp;
  const tip = keypoints.index_tip;
  const dx = tip.x - mcp.x;
  const dy = tip.y - mcp.y;
  return {
    x: tip.x,
    y: tip.y,
    angle: Math.atan2(dy, dx),
    fingerLength: Math.hypot(dx, dy),
  };
}

/** 归一化坐标 → 视频像素坐标。 */
export function toVideoPixels(
  anchor: Anchor,
  width: number,
  height: number,
): { x: number; y: number } {
  return { x: anchor.x * width, y: anchor.y * height };
}

// 这里原有 `nailScale = fingerLength × 0.28` 与 `NAIL_FINGER_RATIO`，是给**半径 0.5 的球体占位**
// 调的视觉系数。换成细长甲面（包围盒 1 × aspect × 拱度）后它同时错在三处：系数不对、
// 用归一化坐标算 hypot 会随手指朝向漂（归一化空间各向异性）、且只有统一缩放无法让显示出来的
// 宽/长等于实测值。贴合已改由 tryon/nailPlacement.ts 承担（mask 优先、dip→tip 兜底），故删除。

/** One Euro 滤波起步参数（方案 §4 AR-2 Step 5：freq=30、minCutoff=1.0、beta=0.007、dCutoff=1.0）。 */
export const ONE_EURO = { freq: 30, minCutoff: 1, beta: 0.007, dCutoff: 1 } as const;
