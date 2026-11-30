import assert from 'node:assert/strict';
import { test } from 'node:test';
import { guardTracker } from '../src/tryon/trackers/guardTracker.ts';

function setup(detect) {
  let releases = 0, resets = 0;
  const tracker = guardTracker({ track: 'micro-handpose', detect, reset() { resets++; }, dispose() { releases++; } });
  return { tracker, releases: () => releases, resets: () => resets };
}
test('退出等待GPU读回，不重复释放或返回迟到手势', async () => {
  let finish;
  const s = setup(() => new Promise(resolve => { finish = resolve; }));
  const pending = s.tracker.detect({});
  s.tracker.dispose(); s.tracker.dispose(); s.tracker.reset();
  assert.equal(s.releases(), 0); assert.equal(s.resets(), 0);
  assert.deepEqual(await s.tracker.detect({}), []);
  finish([{ keypoints: {} }]);
  assert.deepEqual(await pending, []); assert.equal(s.releases(), 1);
});
test('退出中的推理异常仍释放，活动会话异常不被吞掉', async () => {
  let fail;
  const s = setup(() => new Promise((_resolve, reject) => { fail = reject; }));
  const pending = s.tracker.detect({}); s.tracker.dispose(); fail(new Error('device lost'));
  assert.deepEqual(await pending, []); assert.equal(s.releases(), 1);
  const active = setup(async () => { throw new Error('device lost'); });
  await assert.rejects(active.tracker.detect({}), /device lost/);
  active.tracker.dispose(); assert.equal(active.releases(), 1);
});
test('正常追踪与reset保持契约，空闲dispose立即释放', async () => {
  const result = [{ keypoints: {} }], s = setup(async () => result);
  assert.equal(await s.tracker.detect({}), result);
  s.tracker.reset(); assert.equal(s.resets(), 1);
  s.tracker.dispose(); assert.equal(s.releases(), 1);
});
