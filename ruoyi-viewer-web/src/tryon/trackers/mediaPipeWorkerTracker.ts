import type { TrackedHand, TrackerProvider, TrackingSource } from '../contract';
import type { MediaPipeTrackerOptions } from './mediaPipeTracker';

/** 稳定模式：CPU 推理放到独立 Worker，UI 和 Three 渲染不被同步 detectForVideo 阻塞。 */
export async function createMediaPipeWorkerTracker(options: MediaPipeTrackerOptions, signal?: AbortSignal): Promise<TrackerProvider> {
  const worker = new Worker(new URL('./mediaPipeWorker.ts', import.meta.url), { type: 'module' });
  let closed = false;
  let disposed = false;
  let terminalError: Error | undefined;
  let detection = Promise.resolve();
  let nextId = 0;
  const pending = new Map<number, { resolve(value: TrackedHand[] | null): void; reject(error: Error): void; timer: ReturnType<typeof setTimeout> }>();
  function close(error: Error = new DOMException('追踪会话已关闭', 'AbortError')) {
    if (closed) return;
    closed = true;
    if (!disposed) terminalError = error;
    worker.terminate();
    signal?.removeEventListener('abort', abort);
    for (const request of pending.values()) { clearTimeout(request.timer); request.reject(error); }
    pending.clear();
  }
  function abort() { disposed = true; close(); }
  signal?.addEventListener('abort', abort, { once: true });
  if (signal?.aborted) abort();
  worker.onmessage = (event: MessageEvent<{ id: number; result?: TrackedHand[] | null; error?: string }>) => {
    const message = event.data;
    const request = pending.get(message.id);
    if (!request) return;
    pending.delete(message.id);
    clearTimeout(request.timer);
    if (message.error) request.reject(new Error(message.error));
    else request.resolve(message.result ?? null);
  };
  worker.onerror = (event) => close(new Error(event.message || '追踪 Worker 无法运行'));
  worker.onmessageerror = () => close(new Error('追踪 Worker 消息无法读取'));
  function request(data: object, transfer: Transferable[] = []): Promise<TrackedHand[] | null> {
    if (closed) return Promise.reject(new DOMException('追踪会话已关闭', 'AbortError'));
    const id = ++nextId;
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => close(new Error('追踪 Worker 等待超时，请重试')), 30_000);
      pending.set(id, { resolve, reject, timer });
      try { worker.postMessage({ ...data, id }, transfer); }
      catch (error) {
        pending.delete(id); clearTimeout(timer);
        for (const resource of transfer) if (resource instanceof ImageBitmap) resource.close();
        reject(error);
      }
    });
  }
  try { await request({ type: 'init', options }); }
  catch (error) { close(); throw error; }
  return {
    track: 'mediapipe',
    execution: 'worker',
    detect(source: TrackingSource) {
      // 定格/继续或换相机后，新循环可能早于旧 detect 完成；串行接续而非再开并行推理。
      const current = detection.then(async () => {
        if (closed) { if (terminalError && !disposed) throw terminalError; return []; }
        let bitmap: ImageBitmap | undefined;
        try {
          bitmap = await createImageBitmap(source);
          if (closed) { if (terminalError && !disposed) throw terminalError; return []; }
          const frame = bitmap;
          const result = request({ type: 'detect', frame, timestamp: performance.now() }, [frame]);
          bitmap = undefined; // 传输后由 Worker 关闭。
          return (await result) ?? [];
        } catch (error) { if (!disposed) throw error; return []; }
        finally { bitmap?.close(); }
      });
      detection = current.then(() => undefined, () => undefined);
      return current;
    },
    // HandLandmarker 无 reset；拍摄源改变时由页面重开会话，常规丢失由 VIDEO 模式重新检测。
    reset() {},
    dispose() { disposed = true; close(); },
  };
}
