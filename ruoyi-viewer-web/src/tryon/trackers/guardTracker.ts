import type { TrackerProvider } from '../contract';

/** 退出先禁止新推理，等在途 GPU 读回结束才释放缓冲，避免 mapAsync 被销毁打断。 */
export function guardTracker(inner: TrackerProvider): TrackerProvider {
  let closing = false;
  let disposed = false;
  let pending = 0;
  const release = () => {
    if (closing && !pending && !disposed) {
      disposed = true;
      inner.dispose();
    }
  };
  return {
    track: inner.track,
    async detect(source) {
      if (closing) return [];
      pending++;
      try {
        const hands = await inner.detect(source);
        return closing ? [] : hands;
      } catch (error) {
        if (!closing) throw error;
        return [];
      } finally {
        pending--;
        release();
      }
    },
    reset() { if (!closing) inner.reset(); },
    dispose() { closing = true; release(); },
  };
}
