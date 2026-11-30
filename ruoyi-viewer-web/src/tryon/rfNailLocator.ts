import type { RfNail } from './rfNailDecode';

/** 超过500ms的结果不再写入当前画面；RF定位周期另由既有30%时间预算调度。 */
export const RF_FRAME_MAX_AGE_MS = 500;
export interface RfNailResult { nails: RfNail[]; milliseconds: number }
export interface RfNailLocator {
  detect(source: HTMLCanvasElement, size: { width: number; height: number }): Promise<RfNailResult>;
  dispose(): void;
}

export async function createRfNailLocator(modelUrl: string, runtimeUrl: string, signal?: AbortSignal): Promise<RfNailLocator> {
  const worker = new Worker(new URL('./rfNailWorker.ts', import.meta.url), { type: 'module' });
  let closed = false, busy = false, nextId = 0;
  const pending = new Map<number, { resolve(value: RfNailResult): void; reject(error: Error): void; timer: ReturnType<typeof setTimeout> }>();
  function dispose(error: Error = new DOMException('甲面定位已退出', 'AbortError')) {
    if (closed) return;
    closed = true;
    worker.terminate();
    signal?.removeEventListener('abort', abort);
    for (const request of pending.values()) { clearTimeout(request.timer); request.reject(error); }
    pending.clear();
  }
  function abort() { dispose(); }
  signal?.addEventListener('abort', abort, { once: true });
  worker.onerror = e => dispose(new Error(e.message || '甲面定位Worker异常'));
  worker.onmessageerror = () => dispose(new Error('甲面定位消息不可用'));
  worker.onmessage = event => {
    const request = pending.get(event.data.id);
    if (!request) return;
    pending.delete(event.data.id); clearTimeout(request.timer);
    if (event.data.error) request.reject(new Error(event.data.error));
    else request.resolve(event.data.result);
  };
  function request(data: object, transfer: Transferable[] = []) {
    return new Promise<RfNailResult>((resolve, reject) => {
      if (closed) { reject(new DOMException('甲面定位已退出', 'AbortError')); return; }
      const id = ++nextId;
      const timer = setTimeout(() => dispose(new Error('甲面定位等待超时，可重试普通模式')), 60_000);
      pending.set(id, { resolve, reject, timer });
      try { worker.postMessage({ ...data, id }, transfer); }
      catch (error) {
        pending.delete(id); clearTimeout(timer);
        for (const resource of transfer) if (resource instanceof ImageBitmap) resource.close();
        reject(error);
      }
    });
  }
  if (signal?.aborted) dispose();
  try { await request({ type: 'init', modelUrl, runtimeUrl }); }
  catch (error) { dispose(); throw error; }
  return {
    async detect(source, size) {
      if (closed || busy) throw new Error('甲面定位已关闭或仍在进行');
      busy = true;
      let frame: ImageBitmap | undefined;
      try {
        frame = await createImageBitmap(source);
        if (closed) throw new DOMException('甲面定位已退出', 'AbortError');
        const response = request({ type: 'detect', frame, size }, [frame]);
        frame = undefined;
        return await response;
      } finally { frame?.close(); busy = false; }
    },
    dispose,
  };
}
