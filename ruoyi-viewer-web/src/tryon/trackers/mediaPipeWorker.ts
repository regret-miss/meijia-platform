import { FilesetResolver, HandLandmarker } from '@mediapipe/tasks-vision';
import { toTrackedHands, type MediaPipeTrackerOptions } from './mediaPipeTracker';

type Request = { id: number } & (
  | { type: 'init'; options: MediaPipeTrackerOptions }
  | { type: 'detect'; frame: ImageBitmap; timestamp: number }
);
const scope = self as unknown as {
  onmessage: ((event: MessageEvent<Request>) => void) | null;
  postMessage(data: unknown): void;
};
let landmarker: HandLandmarker | undefined;
// 初始化/检测串行处理；不积压视频帧，主线程只允许一个在途请求。
let queued = Promise.resolve();
scope.onmessage = (event) => {
  const message = event.data;
  queued = queued.then(async () => {
    try {
      if (message.type === 'init') {
        const options = message.options;
        // 锁定的 tasks-vision 1.0.1 提供 module loader，普通 glue 不能在 module Worker 中 importScripts。
        const fileset = await FilesetResolver.forVisionTasks(options.wasmPath, true);
        landmarker = await HandLandmarker.createFromOptions(fileset, {
          baseOptions: { delegate: 'CPU', modelAssetPath: options.modelPath },
          numHands: options.maxHands,
          runningMode: 'VIDEO',
        });
        scope.postMessage({ id: message.id, result: null });
      } else {
        if (!landmarker) throw new Error('手部追踪尚未初始化');
        const frame = message.frame;
        const result = landmarker.detectForVideo(frame, message.timestamp);
        scope.postMessage({ id: message.id, result: toTrackedHands(result) });
      }
    } catch (error) {
      scope.postMessage({ id: message.id, error: error instanceof Error ? error.message : String(error) });
    } finally {
      if (message.type === 'detect') message.frame.close();
    }
  });
};
