import type { TrackerProvider, TrackerTrack } from './contract';

export interface TrackerConfig {
  /** micro-handpose 权重目录 */
  weightsUrl: string;
  /** MediaPipe wasm 文件集目录 */
  mediaPipeWasmPath: string;
  /** hand_landmarker.task 模型地址 */
  mediaPipeModelPath: string;
  maxHands: number;
  /**
   * 跳过探测、直接指定轨道。微信 web-view 大概率没有 WebGPU（§11.7 D-2），
   * 直接走稳妥轨可以省掉一次注定失败的初始化。
   */
  forceTrack?: TrackerTrack;
  /** 稳定模式优先 Worker；不支持时才使用既有主线程 CPU 适配器。 */
  worker?: boolean;
  signal?: AbortSignal;
}

/** 兼容性闸门：探测 navigator.gpu（方案 §2.2 快速轨触发条件）。 */
export function hasWebGPU() {
  return typeof navigator !== 'undefined' && 'gpu' in navigator;
}

/**
 * 页面加载时探测一次选定轨道，运行期不切换——切换需要重置追踪状态，易抖动（方案 §2.2）。
 * 两轨按需动态 import，避免把两条链路的代码都打进首包。
 */
export async function createTracker(
  config: TrackerConfig,
): Promise<TrackerProvider> {
  if (config.forceTrack !== 'mediapipe' && hasWebGPU()) {
    try {
      const { createMicroHandposeTracker } = await import(
        './trackers/microHandposeTracker'
      );
      return await createMicroHandposeTracker(config.weightsUrl, config.maxHands);
    } catch (error) {
      console.warn(
        '[tryon] micro-handpose 初始化失败，回落 MediaPipe WASM 轨',
        error,
      );
    }
  }
  const { createMediaPipeTracker } = await import(
    './trackers/mediaPipeTracker'
  );
  const options = {
    maxHands: config.maxHands,
    modelPath: new URL(config.mediaPipeModelPath, window.location.href).href,
    wasmPath: new URL(config.mediaPipeWasmPath, window.location.href).href,
  };
  if (config.worker && typeof Worker !== 'undefined' && typeof OffscreenCanvas !== 'undefined') {
    const { createMediaPipeWorkerTracker } = await import('./trackers/mediaPipeWorkerTracker');
    return createMediaPipeWorkerTracker(options, config.signal);
  }
  return createMediaPipeTracker(options);
}
