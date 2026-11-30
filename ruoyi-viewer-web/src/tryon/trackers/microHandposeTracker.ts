import type { Handpose } from '@svenflow/micro-handpose';

import { createHandpose } from '@svenflow/micro-handpose';

import type { TrackerProvider } from '../contract';
import { guardTracker } from './guardTracker';

/**
 * 快速轨：micro-handpose（WebGPU，MIT，方案 §2.2）。
 * 锁版本 0.3.0 + 权重自托管，权重由 scripts/copy-handpose-weights.mjs 拷贝到 public/models/handpose。
 */
export async function createMicroHandposeTracker(
  weightsUrl: string,
  maxHands = 1,
): Promise<TrackerProvider> {
  const handpose: Handpose = await createHandpose({ weightsUrl, maxHands });
  return guardTracker({
    track: 'micro-handpose',
    detect: (source) => handpose.detect(source),
    reset: () => handpose.reset(),
    dispose: () => handpose.dispose(),
  });
}
