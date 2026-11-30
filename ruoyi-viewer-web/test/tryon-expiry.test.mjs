import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import { parse } from 'vue/compiler-sfc';
import ts from 'typescript';
import * as fingers from '../src/tryon/fingers.ts';
import * as masks from '../src/tryon/maskPose.ts';
import * as measure from '../src/tryon/arMeasure.ts';
import { evaluateMaskQuality } from '../src/tryon/maskQualityGate.ts';
import { LANDMARK_NAMES } from '../src/tryon/contract.ts';

// 执行页面原函数及真实 mask/计数逻辑，只替换摄像头、推理与 GPU 资源边界。
const { descriptor } = parse(readFileSync(new URL('../src/pages/TryonPage.vue', import.meta.url), 'utf8'));
const ast = ts.createSourceFile('TryonPage.ts', descriptor.scriptSetup.content, ts.ScriptTarget.Latest, true);
const names = ['analyse', 'clearAlpha', 'applyAlpha', 'resetSmoothing', 'resetReadings', 'updateArReading'];
const functions = ast.statements.filter((node) => ts.isFunctionDeclaration(node) && names.includes(node.name?.text));
assert.equal(functions.length, names.length, '页面状态函数必须仍可测试');
const compiled = ts.transpileModule(functions.map((node) => node.getText(ast)).join('\n'), {
  compilerOptions: { target: ts.ScriptTarget.ES2022 },
}).outputText;

function setup() {
  const keypoints = Object.fromEntries(LANDMARK_NAMES.map((name) => [name, { x: .5, y: .5, z: 0 }]));
  for (const landmarks of Object.values(fingers.FINGER_LANDMARKS)) {
    keypoints[landmarks.mcp] = { x: .5, y: .7, z: 0 };
    keypoints[landmarks.dip] = { x: .5, y: .5, z: 0 };
    keypoints[landmarks.tip] = { x: .5, y: .3, z: 0 };
  }
  keypoints.wrist = { x: .5, y: .9, z: 0 };
  const hand = { keypoints };
  const material = { alphaMap: null, transparent: false, alphaTest: 0 };
  const texture = { disposed: 0, dispose() { this.disposed++; } };
  material.alphaMap = texture;
  const material2 = { ...material };
  const unrelated = { alphaMap: { original: true } };
  const filter = () => ({ resets: 0, reset() { this.resets++; } });
  const context = vm.createContext({
    ...fingers, ...masks, ...measure, evaluateMaskQuality,
    performance, Error, MASK_MIN_COVERAGE: .005,
    camera: { video: { videoWidth: 640, videoHeight: 480 } },
    nail: { traverse(fn) { fn({ isMesh: true, material }); fn({ isMesh: true, material: [material2, unrelated] }); } },
    alphaTexture: texture, segmentationRevision: 0, frozen: { value: false },
    fingerState: Object.fromEntries(fingers.FINGERS.map((f) => [f, { failures: 0, pose: { old: true }, offset: { old: true } }])),
    segmenter: { segment: async () => ({ mask: new Uint8Array(256), size: 16, provider: 'wasm', milliseconds: 1 }) },
    segmentLabel: '', segInfo: { value: '' }, errorText: (e) => e.message,
    maskToAlphaCanvas: (mask, size) => ({ mask, size }),
    alignNailMask: (mask) => mask,
    THREE: { CanvasTexture: class { constructor(image) { this.image = image; } dispose() {} } },
    readings: Object.fromEntries(fingers.FINGERS.map((f) => [f, { widthMm: 12, lengthMm: 18, spreadMm: 1 }])),
    recentWidthsByFinger: Object.fromEntries(fingers.FINGERS.map((f) => [f, [12, 12.1]])),
    nailReading: { value: { widthMm: 12, lengthMm: 18 } }, stability: { value: {} },
    measuring: { value: true }, calibration: { value: {} }, activeFinger: { value: 'INDEX' },
    lastPpm: null, positionX: filter(), positionY: filter(), nailX: filter(), nailY: filter(), angleFilter: filter(), rfPosition: filter(), latestTrackedAt: 123,
  });
  vm.runInContext(compiled, context);
  return { context, hand, material, material2, unrelated, texture };
}

test('食指连续失败到期才清遮罩，单帧失败保持原预览', async () => {
  const { context: c, hand, material, material2, unrelated, texture } = setup();
  for (let i = 1; i < fingers.MAX_SEGMENT_FAILURES; i++) {
    await c.analyse(hand, 'INDEX');
    assert.equal(c.fingerState.INDEX.failures, i);
    assert.match(c.segInfo.value, /轮廓/);
    assert.equal(material.alphaMap, texture);
    assert.ok(c.fingerState.INDEX.pose);
    assert.equal(c.nailX.resets, 0, '单帧失败保留现有滤波状态');
  }
  await c.analyse(hand, 'INDEX');
  assert.equal(c.fingerState.INDEX.pose, undefined);
  assert.equal(c.fingerState.INDEX.offset, undefined);
  assert.equal(c.nailX.resets, 1);
  assert.equal(c.nailY.resets, 1);
  assert.equal(c.angleFilter.resets, 1);
  assert.equal(material.alphaMap, null);
  assert.equal(material2.alphaMap, null);
  assert.equal(unrelated.alphaMap.original, true);
  assert.equal(texture.disposed, 1);
  await c.analyse(hand, 'INDEX');
  assert.equal(texture.disposed, 1, '重复过期不重复释放');
  c.updateArReading(hand);
  assert.equal(c.readings.INDEX.widthMm, null);
  assert.equal(c.readings.INDEX.lengthMm, null);
  assert.equal(c.recentWidthsByFinger.INDEX.length, 0);
});

test('其他手指过期不清食指遮罩，失败尝试仍更新时间用于轮转', async () => {
  const { context: c, hand, material, texture } = setup();
  for (let i = 0; i < fingers.MAX_SEGMENT_FAILURES; i++) await c.analyse(hand, 'MIDDLE');
  assert.equal(c.fingerState.MIDDLE.pose, undefined);
  assert.ok(Number.isFinite(c.fingerState.MIDDLE.maskAtMs));
  assert.ok(c.fingerState.INDEX.pose);
  assert.equal(material.alphaMap, texture);
  assert.equal(texture.disposed, 0);
});

test('覆盖不足、触边和推理异常都不能保留旧成功 HUD，下一次成功可恢复', async () => {
  for (const failure of ['empty', 'border', 'error']) {
    const { context: c, hand } = setup();
    c.segmentLabel = '旧成功';
    if (failure === 'border') c.segmenter.segment = async () => ({ mask: new Uint8Array(256).fill(1), size: 16 });
    if (failure === 'error') c.segmenter.segment = async () => { throw new Error('推理失败'); };
    await c.analyse(hand, 'INDEX');
    assert.equal(c.segmentLabel, '', '每秒HUD不得再使用旧成功信息');
    assert.match(c.segInfo.value, /轮廓|边缘|失败/);
    const mask = new Uint8Array(256);
    for (let y = 3; y < 13; y++) for (let x = 5; x < 11; x++) mask[y * 16 + x] = 1;
    c.segmenter.segment = async () => ({ mask, size: 16, provider: 'wasm', milliseconds: 1 });
    await c.analyse(hand, 'INDEX');
    assert.equal(c.fingerState.INDEX.failures, 0);
    assert.match(c.segInfo.value, /分割 wasm/);
  }
});

test('大框找回的甲面完整进入指尖框后，下次实际分割重新使用指尖框', async () => {
  const { context: c, hand } = setup();
  const mask = new Uint8Array(256);
  for (let y = 3; y < 9; y++) for (let x = 6; x < 10; x++) mask[y * 16 + x] = 1;
  const crops = [];
  c.fingerState.INDEX.wideCrop = true;
  c.segmenter.segment = async (_source, crop) => { crops.push(crop); return { mask, size: 16, provider: 'wasm', milliseconds: 1 }; };
  await c.analyse(hand, 'INDEX');
  assert.equal(c.fingerState.INDEX.wideCrop, false);
  await c.analyse(hand, 'INDEX');
  assert.ok(crops[1].width < crops[0].width, '大框不是永久状态');
});

test('推理抛错也计入失效，之后成功能恢复位姿和新遮罩', async () => {
  const { context: c, hand, material, texture } = setup();
  c.segmenter.segment = async () => { throw new Error('推理失败'); };
  for (let i = 0; i < fingers.MAX_SEGMENT_FAILURES; i++) await c.analyse(hand, 'INDEX');
  assert.equal(material.alphaMap, null);
  assert.match(c.segInfo.value, /推理失败/);
  const mask = new Uint8Array(256);
  for (let y = 3; y < 13; y++) for (let x = 5; x < 11; x++) mask[y * 16 + x] = 1;
  c.segmenter.segment = async () => ({ mask, size: 16, provider: 'wasm', milliseconds: 1 });
  await c.analyse(hand, 'INDEX');
  assert.equal(c.fingerState.INDEX.failures, 0);
  assert.ok(c.fingerState.INDEX.pose?.coverage > 0);
  assert.ok(c.fingerState.INDEX.offset);
  assert.ok(material.alphaMap);
  assert.notEqual(material.alphaMap, texture);
});

test('手离场重置清掉遮罩及读数，迟到的成功结果不能恢复旧状态', async () => {
  const { context: c, hand, material, texture } = setup();
  let resolve;
  c.segmenter.segment = () => new Promise((done) => { resolve = done; });
  const pending = c.analyse(hand, 'INDEX');
  c.resetSmoothing();
  assert.equal(c.rfPosition.resets, 1);
  assert.equal(c.latestTrackedAt, 0);
  assert.equal(material.alphaMap, null);
  assert.equal(texture.disposed, 1);
  assert.equal(c.nailReading.value, null);
  for (const finger of fingers.FINGERS) assert.equal(c.readings[finger].widthMm, null);
  resolve({ mask: new Uint8Array(256).fill(1), size: 16 });
  await pending;
  assert.equal(c.fingerState.INDEX.pose, undefined);
  assert.equal(c.fingerState.INDEX.maskAtMs, undefined);
  assert.equal(material.alphaMap, null);
});

test('重置后迟到的失败不污染新一轮计数和错误提示', async () => {
  const { context: c, hand } = setup();
  let reject;
  c.segmenter.segment = () => new Promise((_done, fail) => { reject = fail; });
  const pending = c.analyse(hand, 'INDEX');
  c.resetSmoothing();
  reject(new Error('旧会话失败'));
  await pending;
  assert.equal(c.fingerState.INDEX.failures, undefined);
  assert.equal(c.segInfo.value, '');
});
