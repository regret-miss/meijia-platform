import type { HandLandmarker, HandLandmarkerResult } from '@mediapipe/tasks-vision';

import type {
  HandKeypoints,
  TrackedHand,
  TrackerProvider,
} from '../contract';
import { LANDMARK_NAMES } from '../contract';

export interface MediaPipeTrackerOptions {
  /** wasm 文件集目录（自托管，来自 node_modules/@mediapipe/tasks-vision/wasm） */
  wasmPath: string;
  /** hand_landmarker.task 模型地址 */
  modelPath: string;
  maxHands: number;
}

/** 主线程/Worker 复用同一组 21 点映射，保持两轨契约一致。 */
export function toTrackedHands(result: HandLandmarkerResult): TrackedHand[] {
  return result.landmarks.map((points, index): TrackedHand => {
    const keypoints = Object.fromEntries(LANDMARK_NAMES.map((name, position) => [name, points[position]])) as unknown as HandKeypoints;
    const category = result.handedness[index]?.[0];
    return { handedness: category?.categoryName === 'Left' ? 'left' : 'right', keypoints, landmarks: points, score: category?.score ?? 0 };
  });
}

/**
 * 稳妥轨：MediaPipe Hand Landmarker（Apache 2.0，tasks-vision），方案 §2.2。
 * 统一约定用 WASM/CPU 委托——不占 GPU 与 WebGL 上下文，把 GPU 留给 Three.js。
 * 输出与快速轨同为 MediaPipe 21 点点序，上层无感切换。
 */
export async function createMediaPipeTracker(
  options: MediaPipeTrackerOptions,
): Promise<TrackerProvider> {
  const { FilesetResolver, HandLandmarker } = await import(
    '@mediapipe/tasks-vision'
  );
  const fileset = await FilesetResolver.forVisionTasks(options.wasmPath);
  const landmarker: HandLandmarker = await HandLandmarker.createFromOptions(
    fileset,
    {
      baseOptions: { delegate: 'CPU', modelAssetPath: options.modelPath },
      numHands: options.maxHands,
      runningMode: 'VIDEO',
    },
  );
  return {
    track: 'mediapipe',
    execution: 'main',
    detect: async (source) => {
      const result = landmarker.detectForVideo(source, performance.now());
      return toTrackedHands(result);
    },
    // MediaPipe 无跨帧状态重置接口，这里按契约留空实现。
    reset: () => {},
    dispose: () => landmarker.close(),
  };
}
