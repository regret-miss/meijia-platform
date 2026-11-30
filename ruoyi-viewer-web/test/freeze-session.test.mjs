import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import { parse } from 'vue/compiler-sfc';
import ts from 'typescript';

const { descriptor } = parse(readFileSync(new URL('../src/pages/TryonPage.vue', import.meta.url), 'utf8'));
const ast = ts.createSourceFile('TryonPage.ts', descriptor.scriptSetup.content, ts.ScriptTarget.Latest, true);
const names = ['cancelRefinement', 'refineFrozenFrame'];
const compiled = ts.transpileModule(ast.statements.filter(n => ts.isFunctionDeclaration(n) && names.includes(n.name?.text)).map(n => n.getText(ast)).join('\n'), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;
function setup() {
  const calls = [];
  const c = vm.createContext({ AbortController, DOMException, Error, performance, setTimeout, clearTimeout, Uint8Array,
    crypto: {}, canRefine: { value: true }, freezeConfirmed: { value: true }, refining: { value: false }, frozen: { value: true },
    refineMessage: { value: '' }, refineError: { value: '' }, refinedResult: { value: null }, refinedIndex: { value: -1 },
    refinementRevision: 0, refinementRequest: undefined, refinementTimer: undefined, refinementFrame: undefined, refinementKey: '', refinementDigest: '',
    frozenFrame: async () => new Blob(['frame']), newRequestId: () => 'request-1', query: () => 'asset-1', errorText: e => e.message,
    createFrozenTask: async (...args) => { calls.push(args); return { assetId: 'asset-1', status: 'DONE', message: '完成', result: { nails: [{ box: [1] }] } }; }, pickRefinedNail: () => {},
  });
  vm.runInContext(compiled, c);
  return { c, calls };
}
test('未确认不读帧；取消后迟到blob不污染下一帧或触发上传', async () => {
  const { c, calls } = setup();
  c.freezeConfirmed.value = false;
  await c.refineFrozenFrame();assert.equal(calls.length, 0);
  c.freezeConfirmed.value = true;
  let finish;c.frozenFrame = () => new Promise(resolve => { finish = resolve; });
  const pending = c.refineFrozenFrame();
  c.cancelRefinement();c.frozen.value = false;
  finish(new Blob(['old-frame']));await pending;
  assert.equal(c.refinementFrame, undefined);assert.equal(c.refinementDigest, '');assert.equal(calls.length, 0);
});
test('继续后迟到精修结果不得覆盖实时模型', async () => {
  const { c } = setup();
  let finish;c.createFrozenTask = () => new Promise(resolve => { finish = resolve; });
  const pending = c.refineFrozenFrame();await new Promise(resolve => setImmediate(resolve));
  c.cancelRefinement();c.frozen.value = false;
  finish({ assetId: 'asset-1', status: 'DONE', result: { nails: [] } });await pending;
  assert.equal(c.refinedResult.value, null);assert.equal(c.refining.value, false);
});
test('错资产和源帧hash不一致时不应用结果', async () => {
  const { c } = setup();
  c.refinementDigest = 'expected';
  c.createFrozenTask = async () => ({ assetId: 'asset-1', sourceSha256: 'wrong', status: 'DONE' });
  await c.refineFrozenFrame();assert.match(c.refineError.value, /定格帧不一致/);assert.equal(c.refinedResult.value, null);
});
