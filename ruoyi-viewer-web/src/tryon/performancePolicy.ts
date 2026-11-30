/** §4 AR-4：20fps 闸门；连续 5 秒由用户在 2026-10-12 确认。 */
export const LOW_FPS = 20;
export const LOW_FPS_WINDOW_MS = 5000;
export const FRAME_INTERVAL_MS = 1000 / 30;

export type TryonQuality = 'segmented' | 'keypoints' | 'frozen';

export interface PerformanceState {
  quality: TryonQuality;
  lowSince: number | null;
}

/** 不把无手、后台、定格或初始化耗时算成设备性能失败；只降级，恢复由用户决定。 */
export function samplePerformance(
  state: PerformanceState,
  sample: { nowMs: number; fps: number; hasHand: boolean; active: boolean },
): PerformanceState {
  if (state.quality === 'frozen' || !sample.active || !sample.hasHand
    || !Number.isFinite(sample.fps) || sample.fps >= LOW_FPS) {
    return { ...state, lowSince: null };
  }
  if (state.lowSince === null || sample.nowMs < state.lowSince) {
    return { ...state, lowSince: sample.nowMs };
  }
  if (sample.nowMs - state.lowSince < LOW_FPS_WINDOW_MS) return state;
  return { quality: state.quality === 'segmented' ? 'keypoints' : 'frozen', lowSince: null };
}
