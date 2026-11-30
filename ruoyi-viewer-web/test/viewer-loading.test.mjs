import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import { parse, compileScript } from 'vue/compiler-sfc';
import * as vue from 'vue';
import ts from 'typescript';
import { NAIL_PROFILES, nailSurface } from '../../packages/nail-viewer/src/nailShape.ts';

// 执行真实页面 setup；仅替换网络和 GPU 边界，验证异步交互而不依赖真机。
const source = readFileSync(new URL('../src/pages/Viewer3dPage.vue', import.meta.url), 'utf8');
const { descriptor } = parse(source);
const script = compileScript(descriptor, { id: 'viewer-loading-test' }).content;
const compiled = ts.transpileModule(script.replaceAll('import.meta.env.BASE_URL', "'/'"), {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
}).outputText;

function deferred() {
  let resolve, reject;
  const promise = new Promise((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
}

function manifest(posterUrl = '/poster-1.webp') {
  return { posterUrl, disclaimer: '仅用于视觉体验', modes: { gyro: true, webxr: false } };
}

function setup() {
  const requests = [], loads = [], events = [], instances = [];
  let mounted, unmounted;
  class Viewer {
    constructor(_host, options) { this.options = options; this.auto = false; instances.push(this); }
    setBuiltInModel(model) { this.model = model; }
    setFinishPreset(value) { this.finish = value; }
    hasReliefDetail() { return false; }
    stopGyro() {}
    setAutoRotate(value) { this.auto = value; }
    load(value) { const pending = deferred(); loads.push({ ...pending, manifest: value }); return pending.promise; }
    supportsXR() { return Promise.resolve(false); }
    dispose() {}
  }
  const modules = {
    vue: { ...vue, onMounted: (fn) => { mounted = fn; }, onBeforeUnmount: (fn) => { unmounted = fn; } },
    '@nail/experience-viewer': {
      NailViewer: Viewer, MODELS: ['SQUARE_MEDIUM', 'ROUND_SHORT'], MODEL_LABELS: {},
      NAIL_PROFILES, nailSurface,
      FINISH_PRESETS: { GLOSS: {} }, FINISH_LABELS: {}, DISCLAIMER: '仅用于视觉体验',
      OrientationController: { supported: () => true }, deviceQuality: () => 'STANDARD',
    },
    '../api/experience': { fetchManifest: (_id, signal) => {
      const pending = deferred(); requests.push({ ...pending, signal }); return pending.promise;
    } },
    '../bridge': { track: (...args) => { events.push(args); }, useWebviewBridge: () => ({ bridge: null, goOrder() {} }) },
    '../query': { query: (name) => name === 'assetId' ? 'asset-1' : '' },
  };
  const exports = {};
  vm.runInNewContext(compiled, {
    exports, require: (name) => {
      assert.ok(name in modules, `未声明的测试依赖 ${name}`);
      return modules[name];
    },
    AbortController, Error, window: { location: { search: '?assetId=asset-1' } },
  });
  const page = exports.default.setup({}, { expose() {} });
  page.host.value = {};
  mounted();
  return { page, requests, loads, events, instances, unmount: () => unmounted() };
}

const flush = () => new Promise((resolve) => setImmediate(resolve));

test('无浮雕贴图的设计不可空切浮雕；恢复基础甲型后可展示示例', async () => {
  const { page, requests, loads, instances } = setup();
  page.pickFinish('RELIEF');
  assert.equal(page.finish.value, 'RELIEF');
  requests[0].resolve(manifest());
  await flush();
  loads[0].resolve(true);
  await flush();
  assert.equal(page.reliefAvailable.value, false);
  assert.equal(page.finish.value, 'GLOSS');
  assert.equal(instances[0].finish, 'GLOSS');
  page.pickFinish('RELIEF');
  assert.equal(page.finish.value, 'GLOSS');
  page.pickModel('SQUARE_SHORT');
  page.pickFinish('RELIEF');
  assert.equal(page.reliefAvailable.value, true);
  assert.equal(instances[0].finish, 'RELIEF');
});

test('甲型保留短中长，移除用户排除的短圆与杏仁，轮廓来自实际甲面几何', () => {
  const { page } = setup();
  assert.deepEqual(Array.from(page.modelOptions, ({ value }) => value), [
    'SQUARE_SHORT', 'OVAL_MEDIUM', 'SQUARE_LONG', 'OVAL_LONG',
    'SQUARE_SLENDER_LONG', 'OVAL_SLENDER_LONG',
  ]);
  assert.equal(page.baseModel.value, 'SQUARE_SHORT');
  assert.ok(page.modelOptions.every(({ outline }) => outline.split(' ').length > 8));
});

test('先显原图；渲染器加载失败保留原图；重试重新取清单且成功恢复 3D', async () => {
  const { page, requests, loads, events } = setup();
  requests[0].resolve(manifest());
  await flush();
  assert.equal(page.showingPoster.value, true);
  assert.equal(page.interactive.value, false);
  loads[0].reject(new Error('模型资源暂不可用'));
  await flush();
  assert.equal(page.designError.value, '模型资源暂不可用');
  assert.equal(page.showingPoster.value, true);
  assert.equal(page.designLoading.value, false);
  assert.equal(events.some(([name]) => name === 'viewer3d.loaded'), false);
  const retry = page.loadDesign();
  assert.equal(requests.length, 2);
  requests[1].resolve(manifest('/poster-renewed.webp'));
  await flush();
  assert.equal(page.poster.value, '/poster-renewed.webp');
  loads[1].resolve(true);
  await retry;
  assert.equal(page.showingPoster.value, false);
  assert.equal(page.interactive.value, true);
  assert.equal(page.usingBuiltIn.value, false);
  assert.equal(events.filter(([name]) => name === 'viewer3d.loaded').length, 1);
});

test('快速切换甲型丢弃旧清单，包括海报、权限和错误状态', async () => {
  const { page, requests, loads } = setup();
  page.pickModel('ROUND_SHORT');
  assert.equal(requests[0].signal.aborted, true);
  requests[0].resolve(manifest('/stale.webp'));
  await flush();
  assert.equal(page.poster.value, '');
  assert.equal(page.gyroAvailable.value, false);
  assert.equal(page.baseModel.value, 'ROUND_SHORT');
  assert.equal(page.designLoading.value, false);
  assert.equal(loads.length, 0);
});

test('GLB 加载中切甲型，旧加载取消/失败不能盖回原图或报错', async () => {
  const { page, requests, loads } = setup();
  requests[0].resolve(manifest());
  await flush();
  page.pickModel('ROUND_SHORT');
  loads[0].reject(new Error('旧加载失败'));
  await flush();
  assert.equal(page.showingPoster.value, false);
  assert.equal(page.designError.value, '');
  assert.equal(page.baseModel.value, 'ROUND_SHORT');
  assert.equal(page.interactive.value, true);
});

test('旧清单不能覆盖重试的新清单，卸载后不启动 GLB 加载', async () => {
  const { page, requests, loads, unmount } = setup();
  page.pickModel('ROUND_SHORT');
  const retry = page.loadDesign();
  requests[1].resolve(manifest('/new.webp'));
  await flush();
  requests[0].resolve(manifest('/old.webp'));
  await flush();
  assert.equal(page.poster.value, '/new.webp');
  assert.equal(loads.length, 1);
  loads[0].resolve(true);
  await retry;
  page.pickModel('ROUND_SHORT');
  const pending = page.loadDesign();
  unmount();
  assert.equal(requests[2].signal.aborted, true);
  requests[2].resolve(manifest('/unmounted.webp'));
  await pending;
  assert.equal(loads.length, 1);
});

test('原图坏链回到基础甲面；渲染上下文丢失保留可用原图', async () => {
  const { page, requests, loads, instances } = setup();
  requests[0].resolve(manifest());
  await flush();
  page.posterFailed.value = true;
  loads[0].reject(new Error('模型坏链'));
  await flush();
  assert.equal(page.showingPoster.value, false);
  assert.equal(page.interactive.value, true);
  page.posterFailed.value = false;
  instances[0].options.onContextLost();
  assert.equal(page.showingPoster.value, true);
  assert.equal(page.interactive.value, false);
  assert.equal(page.designLoading.value, false);
});

test('旧 XR 探测结果不能重新开启新清单已关闭的入口', async () => {
  const { page, requests, instances } = setup();
  const xr = deferred();
  instances[0].supportsXR = () => xr.promise;
  requests[0].resolve({ ...manifest(), modes: { gyro: true, webxr: true } });
  await flush();
  page.pickModel('ROUND_SHORT');
  xr.resolve(true);
  await flush();
  assert.equal(page.xrModes.value.length, 0);
});
