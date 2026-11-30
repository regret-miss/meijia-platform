import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import ts from 'typescript';

const source = readFileSync(new URL('../src/api/freeze.ts', import.meta.url), 'utf8').replaceAll('import.meta.env.VITE_API_BASE', "'/api'");
const compiled = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 } }).outputText;
function setup(token = 'consumer-test') {
  const calls = [];
  let payload = { code: 200, data: { taskId: 'task-1', assetId: 'asset-1', status: 'QUEUED', progress: 0, sourceSha256: 'a'.repeat(64), expiresAt: '2026-10-12T20:00:00', result: null, message: '等待精修' } };
  const exports = {};
  vm.runInNewContext(compiled, { exports, require: () => ({ query: () => token }), FormData, Blob, Error, atob, fetch: async (...args) => { calls.push(args); return new Response(JSON.stringify(payload)); } });
  return { api: exports, calls, setPayload: (v) => { payload = v; }, payload: () => payload };
}
test('未确认和未登录绝不发送定格帧', async () => {
  const { api, calls } = setup();
  await assert.rejects(api.createFrozenTask('asset-1', new Blob(), false, 'request-1', new AbortController().signal), /确认上传/);
  assert.equal(calls.length, 0);
  const loggedOut = setup('');
  await assert.rejects(loggedOut.api.createFrozenTask('asset-1', new Blob(), true, 'request-1', new AbortController().signal), /已登录/);
  assert.equal(loggedOut.calls.length, 0);
});
test('正确multipart、消费者头与请求ID，轮询不带照片', async () => {
  const { api, calls } = setup();
  const signal = new AbortController().signal;
  await api.createFrozenTask('asset-1', new Blob(['frame'], { type: 'image/png' }), true, 'request-1', signal);
  const [url, input] = calls[0];
  assert.equal(url, '/api/open/nail/tryon/freeze-tasks');
  assert.equal(input.headers['X-Nail-Token'], 'consumer-test');
  assert.equal(input.headers['X-Request-Id'], 'request-1');
  assert.equal(input.headers['Content-Type'], undefined);
  assert.equal(input.body.get('confirmed'), 'true');
  assert.equal(input.body.get('assetId'), 'asset-1');
  assert.equal(input.signal, signal);
  await api.getFrozenTask('task-1', signal);
  assert.equal(calls[1][1].body, undefined);
  assert.equal(calls[1][1].cache, 'no-store');
});
test('业务失败和坏mask不能冒充已精修', async () => {
  const { api, setPayload, payload } = setup();
  setPayload({ code: 403, msg: '请同意照片处理协议' });
  await assert.rejects(api.getFrozenTask('t', new AbortController().signal), /照片处理协议/);
  setPayload({ code: 200, data: { ...payload().data, taskId: 't', assetId: 'asset-1', status: 'DONE', progress: 100, sourceSha256: 'a'.repeat(64), expiresAt: 'date', message: '成功', result: { imageWidth: 720, imageHeight: 960, nails: [], qualityFlags: [] } } });
  await assert.rejects(api.getFrozenTask('t', new AbortController().signal), /格式异常/);
});
