/**
 * 分割降频调度（方案 §2.3 风险 3/5、§AR-2 Step 5）。
 *
 * 端侧分割两档差一个数量级：WebGPU 9ms、WASM 单线程 133ms（2026-09-22 实测）。
 * 关键区别是**单线程 WASM 的 session.run 占着主线程算完**——每帧都跑，帧间隔被拉到 133ms
 * （≈7fps），渲染与追踪一起被饿死；原先写死"每 3 帧一次"照样把推理排满，只是把饥饿摊平。
 *
 * 这里只做一件事：按最近一次推理的**实测耗时**推算出"下一次最早什么时候再跑"，
 * 让推理占用的墙钟时间不超过 `SEGMENT_BUDGET_SHARE`。间隔帧不重跑，靠关键点仿射传播
 * （`maskPose.propagateOffset`）把上一次 mask 的位置续到当前帧——指甲形状不随手指姿态变，
 * 位置与朝向由关键点每帧更新，所以复用是几何上成立的，不是"看着不卡就行"。
 *
 * 纯函数，便于单测钉住"快速档几乎每帧、慢速档自动退到 2~3 次/秒、快速移动时提前刷新"。
 */

/** 推理最多占多少墙钟时间。留 70% 给追踪与渲染，否则移动端会整体掉帧。 */
export const SEGMENT_BUDGET_SHARE = 0.3;
/** 间隔下限（ms）：快速档也不超过每 2 帧一次——同一姿态重复推理没有收益。 */
export const SEGMENT_MIN_INTERVAL_MS = 33;
/** 指尖相对上次分割移动超过这个距离（视频像素）就提前刷新：位置由传播续上，但裁剪框已经变了。 */
export const SEGMENT_MOVE_TRIGGER_PX = 12;

export interface PlanInput {
  /** 当前时刻（ms，单调递增，性能计时器口径）。 */
  nowMs: number;
  /** 上一次推理**开始**的时刻；从未跑过为 null。 */
  lastStartedMs: number | null;
  /** 最近一次推理的实测总耗时（含裁剪与后处理，ms）；未知为 null。 */
  lastCostMs: number | null;
  /** 是否已经有一份可复用的 mask。没有就必须先跑一次。 */
  hasMask: boolean;
  /** 是否有推理在飞（单线程 WASM 下重叠推理只会互相拖慢）。 */
  busy: boolean;
  /** 自上次推理以来指尖移动了多少（视频像素，归一化坐标换算后传入）。 */
  fingerMovedPx: number;
}

export interface Plan {
  /** 这一帧要不要跑分割。 */
  run: boolean;
  reason: 'busy' | 'first' | 'budget' | 'moved' | 'none';
  /** 按当前耗时算出的目标间隔（ms）。 */
  intervalMs: number;
  /** 距离下一次可以跑还差多少毫秒（run 为 true 时为 0）。 */
  waitMs: number;
}

/**
 * 目标间隔：耗时未知或异常时退回下限（宁可多跑一次，也不要因为一次坏测量把间隔算成无穷大）。
 * `cost / share` 的含义：让推理占到 1/share 分之一的墙钟时间——share 越小、跑得越稀。
 */
function intervalFor(costMs: number | null): number {
  if (costMs === null || !Number.isFinite(costMs) || costMs <= 0) return SEGMENT_MIN_INTERVAL_MS;
  return Math.max(SEGMENT_MIN_INTERVAL_MS, costMs / SEGMENT_BUDGET_SHARE);
}

export function planSegmentation(input: PlanInput): Plan {
  const intervalMs = intervalFor(input.lastCostMs);
  if (input.busy) return { run: false, reason: 'busy', intervalMs, waitMs: 0 };
  if (!input.hasMask || input.lastStartedMs === null) {
    return { run: true, reason: 'first', intervalMs, waitMs: 0 };
  }

  const sinceMs = input.nowMs - input.lastStartedMs;
  if (sinceMs >= intervalMs) return { run: true, reason: 'budget', intervalMs, waitMs: 0 };

  // 手指明显移动：裁剪框已经不在原来那块了，续着的 mask 会越用越偏，值得提前刷新。
  // 但不能比"上一次推理本身"还快——那等于把自己排满，慢速档反而更卡。
  const costFloor = Math.max(
    input.lastCostMs !== null && Number.isFinite(input.lastCostMs) ? input.lastCostMs : 0,
    SEGMENT_MIN_INTERVAL_MS,
  );
  if (input.fingerMovedPx >= SEGMENT_MOVE_TRIGGER_PX && sinceMs >= costFloor) {
    return { run: true, reason: 'moved', intervalMs, waitMs: 0 };
  }

  return { run: false, reason: 'none', intervalMs, waitMs: Math.max(0, intervalMs - sinceMs) };
}