import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import { parse } from 'vue/compiler-sfc';
import ts from 'typescript';

const { descriptor } = parse(readFileSync(new URL('../src/pages/TryonPage.vue', import.meta.url), 'utf8'));
const ast = ts.createSourceFile('TryonPage.ts', descriptor.scriptSetup.content, ts.ScriptTarget.Latest, true);
function load(names, context) {
  const nodes = ast.statements.filter((n) => ts.isFunctionDeclaration(n) && names.includes(n.name?.text));
  assert.equal(nodes.length, names.length);
  vm.runInContext(ts.transpileModule(nodes.map((n) => n.getText(ast)).join('\n'), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText, context);
}

test('模型或追踪初始化失败与异常都清理会话，旧初始化不关闭新会话', async () => {
  for (const throws of [false, true]) {
    let stopped = 0;
    const c = vm.createContext({ bootRevision: 0, segmentRetirement: Promise.resolve(), failure: { value: null }, failed: { value: '' }, status: { value: '加载中' }, errorText: (e) => e.message, stopAll: () => { stopped++; }, bootSession: async () => { if (throws) throw new Error('GPU失效'); c.failed.value = '模型失败'; } });
    load(['boot'], c);
    await c.boot();
    assert.equal(stopped, 1);
    assert.equal(c.status.value, '');
  }
  let finish, stopped = 0;
  const c = vm.createContext({ bootRevision: 0, segmentRetirement: Promise.resolve(), failure: { value: null }, failed: { value: '' }, status: { value: '' }, stopAll: () => { stopped++; }, bootSession: () => new Promise((resolve) => { finish = resolve; }) });
  load(['boot'], c);
  const pending = c.boot();
  await new Promise((resolve) => setImmediate(resolve));
  c.bootRevision++;
  finish();
  await pending;
  assert.equal(stopped, 0);
});

test('定格停掉追踪和渲染，继续时恢复渲染；未就绪时禁止定格', () => {
  const loops = [];
  let paused = 0, played = 0, tracked = 0, drawn = 0;
  const c = vm.createContext({ camera: { video: { pause: () => { paused++; }, play: () => { played++; return Promise.resolve(); } } }, sessionReady: { value: true }, switching: { value: false }, frozen: { value: false }, cancelRefinement() {}, loopToken: 0, renderer: { setAnimationLoop: (v) => loops.push(v) }, renderLoop() {}, renderOnce: () => { drawn++; }, performanceState: { quality: 'keypoints', lowSince: 10 }, performanceNotice: { value: '' }, segmentStartedAt: 2, segmentOrigin: {}, running: true, loop: () => { tracked++; } });
  load(['toggleFreeze'], c);
  c.latestKeypoints = null;
  c.rfLocator = null;
  c.resetSmoothing = () => {};
  c.toggleFreeze();
  assert.equal(paused, 1);
  assert.equal(loops[0], null);
  assert.equal(c.loopToken, 1);
  assert.equal(drawn, 1);
  c.toggleFreeze();
  assert.equal(played, 1);
  assert.equal(loops[1], c.renderLoop);
  assert.equal(tracked, 1);
  c.sessionReady.value = false;
  c.toggleFreeze();
  assert.equal(paused, 1);
});

test('定格后窗口resize会重画静态叠加，不重新启动追踪', () => {
  let drawn = 0, resized = 0;
  const c = vm.createContext({ host: { value: { clientWidth: 390, clientHeight: 844 } }, camera: { video: { videoWidth: 720, videoHeight: 960 } }, previewFrame: { style: {} }, renderer: { domElement: { style: {} }, setSize: () => { resized++; } }, arCanvas: { value: null }, frozen: { value: true }, renderOnce: () => { drawn++; } });
  load(['fitOverlay'], c);
  c.fitOverlay();
  assert.equal(resized, 1);
  assert.equal(drawn, 1);
  assert.deepEqual(c.previewFrame.style, c.renderer.domElement.style, '配对背景与叠加画布必须使用同一 cover 几何');
  c.frozen.value = false;
  c.fitOverlay();
  assert.equal(drawn, 1);
});

test('相机play失败时停止已取得的设备流', async () => {
  const cameraSource = readFileSync(new URL('../src/tryon/camera.ts', import.meta.url), 'utf8');
  const cameraAst = ts.createSourceFile('camera.ts', cameraSource, ts.ScriptTarget.Latest, true);
  const fn = cameraAst.statements.find((n) => ts.isFunctionDeclaration(n) && n.name?.text === 'startCamera');
  let stopped = 0;
  const video = { play: async () => { throw new Error('播放失败'); } };
  const c = vm.createContext({ insecureContext: () => false, navigator: { mediaDevices: { getUserMedia: async () => ({ getTracks: () => [{ stop: () => { stopped++; } }] }) } }, document: { createElement: () => video } });
  vm.runInContext(ts.transpileModule(fn.getText(cameraAst).replace('export async', 'async'), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText, c);
  await assert.rejects(c.startCamera(), /播放失败/);
  assert.equal(stopped, 1);
  assert.equal(video.srcObject, null);
});
