import type { HandKeypoints } from './contract';

/**
 * 五指的手指标识与关键点映射，以及"下一次给哪根手指跑分割"的轮转。
 *
 * <p>为什么需要轮转：端侧分割一次只裁**一根**手指（U-Net 是在单甲裁剪上训练的，喂整只手会失败），
 * 五根全跑就是 5 倍推理代价——单线程 WASM 下这是不可接受的（见 segmentationPlan 的口径）。
 * 但指甲相对指节基本不动，所以**每根手指不需要每帧重测**：一次推理轮转一根，
 * 各指的位姿在间隔帧里靠关键点传播延续（maskPose 的 localOffset/propagateOffset）。
 * 这样推理代价不变，五根手指都能出读数。
 *
 * <p>纯函数、不碰 DOM（见 test/fingers.test.mjs）。
 */

export const FINGERS = ['THUMB', 'INDEX', 'MIDDLE', 'RING', 'LITTLE'] as const;
export type FingerKey = (typeof FINGERS)[number];

export const FINGER_LABELS: Record<FingerKey, string> = {
  THUMB: '拇指',
  INDEX: '食指',
  MIDDLE: '中指',
  RING: '无名指',
  LITTLE: '小指',
};

/**
 * 每指的 mcp / dip / tip 关键点名。
 *
 * <p>拇指没有独立的近端指间关节名（micro-handpose 只给 thumb_cmc/mcp/ip/tip），
 * 用 `thumb_ip` 当"甲根"位置——它与食指的 dip 语义一致（甲根所在的关节）。
 */
export const FINGER_LANDMARKS: Record<
  FingerKey,
  { mcp: keyof HandKeypoints; dip: keyof HandKeypoints; tip: keyof HandKeypoints }
> = {
  THUMB: { mcp: 'thumb_mcp', dip: 'thumb_ip', tip: 'thumb_tip' },
  INDEX: { mcp: 'index_mcp', dip: 'index_dip', tip: 'index_tip' },
  MIDDLE: { mcp: 'middle_mcp', dip: 'middle_dip', tip: 'middle_tip' },
  RING: { mcp: 'ring_mcp', dip: 'ring_dip', tip: 'ring_tip' },
  LITTLE: { mcp: 'pinky_mcp', dip: 'pinky_dip', tip: 'pinky_tip' },
};

/** 取某根手指的 mcp / dip / tip 三点。 */
export function fingerPoints(
  keypoints: HandKeypoints,
  finger: FingerKey,
): { mcp: HandKeypoints[keyof HandKeypoints]; dip: HandKeypoints[keyof HandKeypoints]; tip: HandKeypoints[keyof HandKeypoints]; pip: HandKeypoints[keyof HandKeypoints] } {
  const names = FINGER_LANDMARKS[finger];
  const pip: keyof HandKeypoints = finger === 'THUMB' ? 'thumb_mcp' :
    finger === 'INDEX' ? 'index_pip' : finger === 'MIDDLE' ? 'middle_pip' : finger === 'RING' ? 'ring_pip' : 'pinky_pip';
  return {
    mcp: keypoints[names.mcp],
    dip: keypoints[names.dip],
    tip: keypoints[names.tip],
    pip: keypoints[pip],
  };
}

/**
 * 下一次该给哪根手指跑分割：**没测过的优先，都测过就取最久没测的**。
 * 返回顺序按 `order` 稳定（初始那一轮依次填满五指），便于测试与调试。
 */
export function nextFingerToSegment(
  markedAtMs: Partial<Record<FingerKey, number>>,
  order: readonly FingerKey[] = FINGERS,
): FingerKey {
  let oldest = order[0] ?? 'INDEX';
  let oldestAt = Number.POSITIVE_INFINITY;
  for (const finger of order) {
    const at = markedAtMs[finger];
    if (at === undefined) return finger; // 还没有任何 mask 的手指最优先
    if (at < oldestAt) {
      oldestAt = at;
      oldest = finger;
    }
  }
  return oldest;
}

/** 初始索引（写模型/读关键点时用不到轮转的场合）。 */
export const DEFAULT_FINGER: FingerKey = 'INDEX';

/**
 * 分割连续失败的容忍次数：连着这么多次轮到它、都拿不到指甲，就判定这一指的位姿**过期**。
 *
 * <p>为什么需要它：手指仍在画面里（关键点仍在）但指甲被挡住/蜷起时，分割每次都返回"没找到"，
 * 而 `analyse` 的设计是**保留上一次位姿**（单帧抖动不该让甲片闪一下）。结果就是旧位姿、
 * 旧读数一直挂在面板上——用户看到的是一个不再更新的数，却没有任何"它已经过期"的信号。
 *
 * <p>取 3：单帧抖动能容忍（一次坏帧不清），又不至于太久。实际时长取决于轮转周期——
 * WebGPU 档每指约 0.2s 一次（≈0.5s 判过期），单线程 WASM 档每指约 2~3s 一次（≈7s）。
 */
export const MAX_SEGMENT_FAILURES = 3;

export interface SegmentAttemptResult {
  /** 更新后的连续失败次数。 */
  failures: number;
  /** 这一指是否应当判为过期（作废位姿与读数）。 */
  expired: boolean;
}

/**
 * 记一次分割尝试：成功清零，失败累加；达到上限即判过期。
 * 纯函数（见 test/fingers.test.mjs），阈值与边界都在这里定死，页面上只做"过期就作废"。
 */
export function segmentAttempt(
  failures: number,
  ok: boolean,
  limit = MAX_SEGMENT_FAILURES,
): SegmentAttemptResult {
  if (ok) return { failures: 0, expired: false };
  const next = failures + 1;
  return { failures: next, expired: next >= limit };
}

/** 把关键点表里缺的手指判断出来（端侧模型偶尔漏点，缺了就不该跑那一指）。 */
export function hasFingerLandmarks(keypoints: HandKeypoints, finger: FingerKey): boolean {
  const names = FINGER_LANDMARKS[finger];
  return [names.mcp, names.dip, names.tip].every((name) => {
    const point = keypoints[name];
    return !!point && Number.isFinite(point.x) && Number.isFinite(point.y);
  });
}
