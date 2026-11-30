import { createApp, defineComponent } from 'vue';

import { describe, expect, it } from 'vitest';

import { useLatestRequest } from './use-latest-request';

describe('async selection updates', () => {
  it('prevents old customer data and loading state from replacing a new selection', async () => {
    let begin!: ReturnType<typeof useLatestRequest>;
    const app = createApp(
      defineComponent({
        setup() {
          begin = useLatestRequest();
          return () => null;
        },
      }),
    );
    app.mount(document.createElement('div'));
    let content = '';
    let finishOld!: (value: string) => void;
    const oldResult = new Promise<string>((resolve) => {
      finishOld = resolve;
    });
    const oldIsCurrent = begin();
    const oldUpdate = oldResult.then((value) => {
      if (oldIsCurrent()) content = value;
    });
    const newIsCurrent = begin();
    if (newIsCurrent()) content = 'customer B';
    finishOld('customer A');
    await oldUpdate;
    expect(content).toBe('customer B');
    app.unmount();
    expect(newIsCurrent()).toBe(false);
    expect(begin()()).toBe(false);
  });
});
