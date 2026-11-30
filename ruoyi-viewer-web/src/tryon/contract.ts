/**
 * 追踪契约（方案 §2.2）：两轨输出同一套 21 点，点序为 MediaPipe 顺序，
 * 上层贴合/渲染代码对轨道无感。这里直接复用 micro-handpose 的类型，
 * 因为它实现的就是同一套 MediaPipe 21 点契约。
 */
export type {
  HandposeResult as TrackedHand,
  Keypoints as HandKeypoints,
  Landmark,
} from '@svenflow/micro-handpose';
export { LANDMARK_NAMES } from '@svenflow/micro-handpose';

/** 追踪轨道。页面加载时探测一次选定，运行期不切换（切换需重置状态，易抖动）。 */
export type TrackerTrack = 'micro-handpose' | 'mediapipe';
export type TrackingSource = HTMLVideoElement | HTMLCanvasElement;

export interface TrackerProvider {
  readonly track: TrackerTrack;
  readonly execution?: 'worker' | 'main';
  detect(source: TrackingSource): Promise<import('@svenflow/micro-handpose').HandposeResult[]>;
  reset(): void;
  dispose(): void;
}
