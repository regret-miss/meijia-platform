import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import ts from 'typescript';
import { parse } from 'vue/compiler-sfc';

const source = parse(readFileSync(new URL('../src/pages/TryonPage.vue', import.meta.url), 'utf8')).descriptor.scriptSetup.content;
const ast = ts.createSourceFile('page.ts', source, ts.ScriptTarget.Latest, true);
const fn = ast.statements.find(n => ts.isFunctionDeclaration(n) && n.name?.text === 'analyse');
const code = ts.transpileModule(fn.getText(ast), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;
for (const failure of [false, true]) test(`定格后迟到分割${failure ? '失败' : '成功'}不覆盖冻结位姿或遮罩`, async () => {
  let finish, fail;
  const state = { pose: { x: .4, y: .3 }, maskAtMs: 10 };
  const c = vm.createContext({
    segmenter: { segment: () => new Promise((resolve, reject) => { finish = resolve; fail = reject; }) },
    camera: { video: { videoWidth: 720, videoHeight: 960 } }, nail: {},
    hasFingerLandmarks: () => true, fingerState: { INDEX: state }, fingerPoints: () => ({ tip: {}, mcp: {} }), fingerCrop: () => ({}),
    segmentationRevision: 0, frozen: { value: false }, segInfo: { value: '冻结前' },
    nearestComponent: () => { throw new Error('不应处理冻结后的mask'); },
  });
  vm.runInContext(code, c);
  const pending = c.analyse({ keypoints: {} }, 'INDEX');
  c.frozen.value = true;
  if (failure) fail(new Error('失效设备')); else finish({ mask: new Uint8Array(1), size: 1 });
  await pending;
  assert.deepEqual(state, { pose: { x: .4, y: .3 }, maskAtMs: 10 });
  assert.equal(c.segInfo.value, '冻结前');
});
