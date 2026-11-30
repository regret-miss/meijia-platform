import { createApp, defineComponent } from 'vue';
import { describe, expect, it } from 'vitest';
import { useCursorList } from './use-cursor-list';

function pending<T>() {
  let resolve!: (value: T) => void;
  let reject!: (error: Error) => void;
  const promise = new Promise<T>((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
}

function harness(loader: (cursor: number) => Promise<number[]>) {
  let list!: ReturnType<typeof useCursorList<number, number>>;
  const app = createApp(defineComponent({
    setup() { list = useCursorList(loader, 0, (row) => row, 2); return () => null; },
  }));
  app.mount(document.createElement('div'));
  return { list, dispose: () => app.unmount() };
}

describe('cursor list lifecycle', () => {
  it('discards a slow response from the previous selection', async () => {
    const oldPage = pending<number[]>();
    const newPage = pending<number[]>();
    let calls = 0;
    const { list, dispose } = harness(() => (++calls === 1 ? oldPage : newPage).promise);
    try {
      const oldRequest = list.reset();
      const newRequest = list.reset();
      newPage.resolve([7]); await newRequest;
      oldPage.resolve([1, 2]); await oldRequest;
      expect(list.rows.value).toEqual([7]);
      expect(list.hasMore.value).toBe(false);
      expect(list.loading.value).toBe(false);
    } finally { dispose(); }
  });

  it('retries the same cursor after failure without losing loaded rows', async () => {
    const cursors: number[] = [];
    let fail = true;
    const { list, dispose } = harness(async cursor => {
      cursors.push(cursor);
      if (cursor === 0) return [1, 2];
      if (fail) { fail = false; throw new Error('offline'); }
      return [3];
    });
    try {
      await list.reset(); await list.next();
      expect(list.failed.value).toBe(true);
      expect(list.rows.value).toEqual([1, 2]);
      await list.next();
      expect(cursors).toEqual([0, 2, 2]);
      expect(list.rows.value).toEqual([1, 2, 3]);
      expect(list.failed.value).toBe(false);
    } finally { dispose(); }
  });

  it('deduplicates load-more clicks and ignores responses after unmount', async () => {
    const page = pending<number[]>();
    let calls = 0;
    const { list, dispose } = harness(() => { calls++; return page.promise; });
    const request = list.next();
    await list.next();
    expect(calls).toBe(1);
    dispose();
    page.resolve([1, 2]); await request;
    expect(list.rows.value).toEqual([]);
  });
});
