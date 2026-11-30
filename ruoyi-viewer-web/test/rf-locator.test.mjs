import assert from 'node:assert/strict';
import { test } from 'node:test';
import fs from 'node:fs';
import vm from 'node:vm';
import ts from 'typescript';

const path = new URL('../src/tryon/rfNailLocator.ts', import.meta.url);
const code = ts.transpileModule(fs.readFileSync(path, 'utf8').replaceAll('import.meta.url', JSON.stringify(path.href)), {
  compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.CommonJS },
}).outputText;

function setup(bitmap = async () => ({ closed: 0, close() { this.closed++; } })) {
  const workers = [];
  class Worker {
    terminated = 0;
    messages = [];
    constructor() { workers.push(this); }
    postMessage(message) {
      this.messages.push(message);
      if (message.type === 'init') queueMicrotask(() => this.onmessage({ data: { id: message.id, result: null } }));
    }
    terminate() { this.terminated++; }
    respond(result) { this.onmessage({ data: { id: this.messages.at(-1).id, result } }); }
  }
  const context = vm.createContext({ exports: {}, Worker, URL, DOMException, Error, setTimeout, clearTimeout, createImageBitmap: bitmap, ImageBitmap: class {} });
  vm.runInContext(code, context);
  return { create: context.exports.createRfNailLocator, workers };
}

test('RF仅允许单个在途检测，退出使迟到结果失效', async () => {
  const { create, workers } = setup(), locator = await create('/model', '/ort/');
  const first = locator.detect({}, { width: 640, height: 480 });
  await new Promise(resolve => setImmediate(resolve));
  await assert.rejects(locator.detect({}, { width: 640, height: 480 }), /仍在进行/);
  const rejected = assert.rejects(first, /退出/);
  locator.dispose();
  workers[0].respond({ nails: [{ old: true }], milliseconds: 1 });
  await rejected;
  locator.dispose();
  assert.equal(workers[0].terminated, 1);
});

test('退出中的异步位图会关闭，不向已销毁Worker传帧', async () => {
  let finish;
  const frame = { closed: 0, close() { this.closed++; } };
  const { create, workers } = setup(() => new Promise(resolve => { finish = resolve; }));
  const locator = await create('/model', '/ort/');
  const pending = locator.detect({}, { width: 640, height: 480 });
  const rejected = assert.rejects(pending, /退出/);
  locator.dispose(); finish(frame);
  await rejected;
  assert.equal(frame.closed, 1);
  assert.equal(workers[0].messages.length, 1, '只发送初始化');
});

test('活动Worker错误必须拒绝请求，不能伪装成一直没有甲面', async () => {
  const { create, workers } = setup(), locator = await create('/model', '/ort/');
  const pending = locator.detect({}, { width: 640, height: 480 });
  await new Promise(resolve => setImmediate(resolve));
  const rejected = assert.rejects(pending, /GPU lost/);
  workers[0].onerror({ message: 'GPU lost' });
  await rejected;
  assert.equal(workers[0].terminated, 1);
});
