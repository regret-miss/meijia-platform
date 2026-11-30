import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import ts from 'typescript';
import { test } from 'node:test';

const source = readFileSync(new URL('../src/tryon/trackers/mediaPipeWorkerTracker.ts', import.meta.url), 'utf8');
const code = ts.transpileModule(source.replace(/import type[^;]+;/gs, '').replace('export async function', 'async function').replace("new URL('./mediaPipeWorker.ts', import.meta.url)", "'test-worker'"), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;
const tick = () => new Promise(resolve => setImmediate(resolve));
function setup({ autoInit = true, delayedBitmap = false } = {}) {
  let worker, finishBitmap;
  const frames = [];
  class Bitmap { closed = 0; close() { this.closed++; } }
  const context = vm.createContext({
    Map, Promise, Error, DOMException, AbortController, ImageBitmap: Bitmap, performance, setTimeout, clearTimeout,
    Worker: class {
      messages = []; terminated = 0;
      constructor() { worker = this; }
      postMessage(message, transfer) {
        this.messages.push({ message, transfer });
        if (message.type === 'init' && autoInit) queueMicrotask(() => this.reply(message.id, null));
      }
      reply(id, result) { this.onmessage({ data: { id, result } }); }
      terminate() { this.terminated++; }
    },
    createImageBitmap: () => {
      const frame = new Bitmap(); frames.push(frame);
      if (delayedBitmap) return new Promise(resolve => { finishBitmap = () => resolve(frame); });
      return Promise.resolve(frame);
    },
  });
  vm.runInContext(code, context);
  return { context, frames, get worker() { return worker; }, finishBitmap: () => finishBitmap() };
}

test('稳定模式初始化、传帧及输出沿现有契约；重开后的检测排在旧检测之后', async () => {
  const s = setup();
  const tracker = await s.context.createMediaPipeWorkerTracker({ maxHands: 1 });
  const first = tracker.detect({}); await tick();
  const second = tracker.detect({}); await tick();
  assert.equal(s.worker.messages.filter(x => x.message.type === 'detect').length, 1);
  const result = [{ keypoints: { index_tip: { x: .2, y: .3 } } }];
  s.worker.reply(s.worker.messages[1].message.id, result);
  assert.deepEqual(await first, result);
  await tick();
  assert.equal(s.worker.messages.filter(x => x.message.type === 'detect').length, 2);
  s.worker.reply(s.worker.messages[2].message.id, []);
  await second;
  tracker.dispose(); tracker.dispose();
  assert.equal(s.worker.terminated, 1);
});

test('退出中的位图创建能关闭资源，在途检测退场后不返回旧手势', async () => {
  const s = setup({ delayedBitmap: true });
  const tracker = await s.context.createMediaPipeWorkerTracker({});
  const detecting = tracker.detect({}); await tick();
  tracker.dispose(); s.finishBitmap();
  assert.equal((await detecting).length, 0);
  assert.equal(s.frames[0].closed, 1);
  assert.equal(s.worker.messages.length, 1);
});

test('活动 Worker 出错必须上报，不能伪装成永远检不到手', async () => {
  const s = setup();
  const tracker = await s.context.createMediaPipeWorkerTracker({});
  const pending = tracker.detect({}); await tick();
  s.worker.onerror({ message: 'worker crashed' });
  await assert.rejects(pending, /worker crashed/);
  await assert.rejects(tracker.detect({}), /worker crashed/);
  tracker.dispose(); assert.equal(s.worker.terminated, 1);
});

test('初始化中切换模式立即退掉 Worker，不等待模型下载完成', async () => {
  const s = setup({ autoInit: false });
  const abort = new AbortController();
  const pending = s.context.createMediaPipeWorkerTracker({}, abort.signal);
  abort.abort();
  await assert.rejects(pending, { name: 'AbortError' });
  assert.equal(s.worker.terminated, 1);
});

