import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import ts from 'typescript';

const source = readFileSync(new URL('../src/tryon/segmenter.ts', import.meta.url), 'utf8');
const ast = ts.createSourceFile('segmenter.ts', source, ts.ScriptTarget.Latest, true);
const declaration = ast.statements.find((n) => ts.isClassDeclaration(n) && n.name.text === 'NailSegmenter');
const compiled = ts.transpileModule(declaration.getText(ast).replace('export class', 'class').replaceAll('import.meta.env.BASE_URL', "'/'") + '\nthis.NailSegmenter = NailSegmenter;', { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;

function setup(run) {
  let released = 0;
  const context = vm.createContext({
    Promise, Error, performance, Float32Array, Uint8Array,
    UNET_SIZE: 256, MEAN: [0, 0, 0], STD: [1, 1, 1],
    ort: { Tensor: class {} },
    document: { createElement: () => ({ getContext: () => ({ drawImage() {}, getImageData: () => ({ data: new Uint8Array(256 * 256 * 4) }) }) }) },
  });
  vm.runInContext(compiled, context);
  const session = { run, release: async () => { released++; } };
  return { segmenter: new context.NailSegmenter(session, 'wasm'), releases: () => released };
}

test('卸载等待在途推理完成，重复释放只调用一次底层release', async () => {
  let finish;
  const { segmenter, releases } = setup(() => new Promise((resolve) => { finish = resolve; }));
  const pending = segmenter.segment({}, { x: 0, y: 0, width: 256, height: 256 });
  const retiring = segmenter.dispose();
  assert.equal(segmenter.dispose(), retiring);
  await Promise.resolve();
  assert.equal(releases(), 0);
  await assert.rejects(segmenter.segment({}, {}), /会话已关闭/);
  finish({ mask_logits: { data: new Float32Array(256 * 256) } });
  await pending;
  await retiring;
  assert.equal(releases(), 1);
});

test('在途推理失败也能释放资源，不被旧错误阻止清理', async () => {
  let fail;
  const { segmenter, releases } = setup(() => new Promise((_resolve, reject) => { fail = reject; }));
  const pending = segmenter.segment({}, { x: 0, y: 0, width: 256, height: 256 });
  const retiring = segmenter.dispose();
  fail(new Error('设备失效'));
  await assert.rejects(pending, /设备失效/);
  await retiring;
  assert.equal(releases(), 1);
});
