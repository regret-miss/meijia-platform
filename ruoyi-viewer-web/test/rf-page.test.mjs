import assert from 'node:assert/strict';
import { test } from 'node:test';
import fs from 'node:fs';
import vm from 'node:vm';
import ts from 'typescript';
import { parse } from 'vue/compiler-sfc';
import { associateNail } from '../src/tryon/nailAssociation.ts';
import { LANDMARK_NAMES } from '../src/tryon/contract.ts';
import { FINGERS, FINGER_LANDMARKS, segmentAttempt, fingerPoints } from '../src/tryon/fingers.ts';

const script = parse(fs.readFileSync(new URL('../src/pages/TryonPage.vue', import.meta.url), 'utf8')).descriptor.scriptSetup.content;
const ast = ts.createSourceFile('page.ts', script, ts.ScriptTarget.Latest, true);
const fn = ast.statements.find(n => ts.isFunctionDeclaration(n) && n.name?.text === 'analyseRf');
const code = ts.transpileModule(fn.getText(ast), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;

function setup() {
  let time = 100, finish, fail;
  const points = Object.fromEntries(LANDMARK_NAMES.map(n => [n, { x: .5, y: .5, z: 0 }]));
  FINGERS.forEach((f, i) => {
    const names = FINGER_LANDMARKS[f], x = .1 + i * .18;
    for (const [joint, y] of [['mcp', .7], ['pip', .5], ['dip', .4], ['tip', .3]]) points[names[joint]] = { x, y, z: 0 };
  });
  points.wrist = { x: .46, y: .9, z: 0 };
  const mask = new Uint8Array(256 ** 2);
  for (let y = 30; y < 226; y++) for (let x = 50; x < 206; x++) mask[y * 256 + x] = 1;
  const nail = { query: 0, score: .95, mask, size: 256, crop: { x: .28 * 640 - 12, y: 145, width: 24, height: 32 } };
  const c = vm.createContext({
    rfLocator: { detect: () => new Promise((resolve, reject) => { finish = resolve; fail = reject; }) }, camera: { video: { videoWidth: 640, videoHeight: 480 } },
    segmentationRevision: 0, performance: { now: () => time }, RF_FRAME_MAX_AGE_MS: 500, frozen: { value: false },
    fingerState: { INDEX: {} }, DEFAULT_FINGER: 'INDEX', fingerPoints, associateNail, segmentAttempt, probeMode: false,
    clears: 0, applies: 0, clearAlpha() { c.clears++; }, nail: { visible: true }, nailX: { reset() {} }, nailY: { reset() {} }, angleFilter: { reset() {} },
    applyAlpha() { c.applies++; }, alignNailMask: mask => mask, segmentLabel: '', segInfo: { value: '' }, errorText: e => e.message,
    latestKeypoints: null, handVisible: { value: false }, indexAnchor: () => ({}), coverageMode: false,
    rfPosition: { reset() {} },
    applyAnchor(p) { c.renderedTipX = p.index_tip.x; }, rendered: 0, renderOnce() { c.rendered++; c.paintedVisible = c.nail.visible; },
    coverageArmed: { value: false }, coverageRecords: [], recordCoverageTrace(...args) { c.coverageRecords.push(args); }, coverageMessage: { value: '' },
  });
  vm.runInContext(code, c);
  const hand = { keypoints: points };
  return { c, hand, start: (capturedAt = time, source = {}) => c.analyseRf(hand, source, { capturedAt, mediaTime: 1, frame: { width: 640, height: 480 } }), result: { nails: [nail], milliseconds: 100 }, respond: result => finish(result), fail: error => fail(error), time: value => { time = value; } };
}

test('覆盖诊断在等待RF前保存输入图像，拒收和旧会话不产生成功记录', async () => {
  const s = setup();
  s.c.coverageMode = true; s.c.coverageArmed.value = true;
  let image = 'input A';
  const pending = s.start(100, { toDataURL: () => image });
  image = 'input B';
  s.hand.keypoints.index_tip.x = .9;
  s.respond(s.result); await pending;
  assert.equal(s.c.coverageRecords.length, 1);
  assert.equal(s.c.coverageRecords[0][0].imagePng, 'input A');
  assert.equal(s.c.coverageRecords[0][0].mediaTime, 1);
  assert.notEqual(s.c.coverageRecords[0][0].points.index_tip.x, .9);
  const old = s.start(100, { toDataURL: () => image });
  s.c.segmentationRevision++;
  s.respond(s.result); await old;
  assert.equal(s.c.coverageRecords.length, 1);
});

test('RF成功只用该捕获帧关键点；缺失目标立刻隐藏且不显示邻甲', async () => {
  const s = setup(), { c, hand } = s;
  const pending = s.start();
  const oldX = hand.keypoints.index_tip.x;
  c.latestKeypoints = structuredClone(hand.keypoints);
  c.latestKeypoints.index_tip.x = .35;
  c.handVisible.value = true;
  hand.keypoints.index_tip.x = .9;
  s.respond(s.result); await pending;
  assert.equal(c.fingerState.INDEX.rfAnchor.points.index_tip.x, oldX);
  assert.equal(c.applies, 1);
  assert.equal(c.rendered, 1, '定位返回立即绘制，不等下一次追踪');
  assert.equal(c.renderedTipX, .35, '绘制使用最新配对帧关键点，而非旧捕获帧位置');
  assert.equal(c.fingerState.INDEX.rfHidden, false);
  hand.keypoints.index_tip.x = oldX;
  const missing = s.start(); s.respond({ nails: [], milliseconds: 100 }); await missing;
  assert.equal(c.fingerState.INDEX.rfHidden, true);
  assert.equal(c.fingerState.INDEX.pose, undefined);
  assert.equal(c.nail.visible, false);
  assert.equal(c.clears, 1);
  assert.equal(c.applies, 1);
  assert.equal(c.rendered, 2, '拒收后立即清除已绘甲片，不能等下一次追踪帧');
  assert.equal(c.paintedVisible, false);
});

for (const reason of ['expired', 'resized', 'error']) test(`RF ${reason} 拒收立即清屏，不残留上次成功画面`, async () => {
  const s = setup(), { c } = s;
  c.latestKeypoints = s.hand.keypoints;
  c.handVisible.value = true;
  const first = s.start(); s.respond(s.result); await first;
  assert.equal(c.paintedVisible, true);
  const pending = s.start();
  if (reason === 'expired') s.time(601);
  if (reason === 'resized') c.camera.video.videoWidth = 1280;
  if (reason === 'error') s.fail(new Error('Worker failure'));
  else s.respond(s.result);
  await pending;
  assert.equal(c.applies, 1, '拒收结果不更新甲面');
  assert.equal(c.rendered, 2, '同一回调立即绘制隐藏状态');
  assert.equal(c.paintedVisible, false);
});

for (const invalidation of ['revision', 'frozen', 'locator']) test(`RF迟到结果在${invalidation}变化后不能覆盖会话`, async () => {
  const s = setup(), pending = s.start();
  if (invalidation === 'revision') s.c.segmentationRevision++;
  if (invalidation === 'frozen') s.c.frozen.value = true;
  if (invalidation === 'locator') s.c.rfLocator = {};
  s.respond(s.result); await pending;
  assert.equal(s.c.applies, 0);
  assert.equal(s.c.fingerState.INDEX.rfAnchor, undefined);
  assert.equal(s.c.rendered, 0, '失效会话的旧响应不能触发绘制');
});

test('超过500ms的RF帧不写入当前画面，不伪造定位成功', async () => {
  const s = setup(), pending = s.start();
  s.time(601); s.respond(s.result); await pending;
  assert.equal(s.c.applies, 0);
  assert.equal(s.c.nail.visible, false);
  assert.match(s.c.segInfo.value, /过期/);
});

test('帧龄包含RF之前的追踪耗时，源尺寸变化也拒收', async () => {
  const slow = setup(), pending = slow.start(-350);
  slow.time(200); slow.respond(slow.result); await pending;
  assert.equal(slow.c.applies, 0, '追踪450ms+定位100ms已超时');
  const resized = setup(), second = resized.start();
  resized.c.camera.video.videoWidth = 1280;
  resized.respond(resized.result); await second;
  assert.equal(resized.c.applies, 0);
  assert.equal(resized.c.fingerState.INDEX.rfAnchor, undefined);
  assert.match(resized.c.segInfo.value, /取景/);
});

const rendering = ast.statements.filter(n => ts.isFunctionDeclaration(n) && ['applyAnchor', 'toggleFreeze'].includes(n.name?.text));
const renderCode = ts.transpileModule(rendering.map(n => n.getText(ast)).join('\n'), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;
for (const expired of [false, true]) test(`RF${expired ? '过期隐藏后定格不复活' : '有效定格后长期重画仍保留'}，继续恢复RF而非关键点兜底`, () => {
  let time = expired ? 2001 : 100;
  const pose = { x: .5, y: .4, length: .1, width: .05, angle: 0 };
  const c = vm.createContext({
    camera: { video: { videoWidth: 640, videoHeight: 480, pause() {}, play: async () => {} } },
    nail: { visible: true, matrix: { fromArray() {} } }, fingerState: { INDEX: { pose, rfAnchor: { capturedAt: 0 } } },
    DEFAULT_FINGER: 'INDEX', MAX_SEGMENT_FAILURES: 3, RF_FRAME_MAX_AGE_MS: 500, performance: { now: () => time }, frozen: { value: false },
    performanceState: { quality: 'segmented' }, propagateRfPose: () => pose, nailPlacement: () => ({ x: .5, y: .4, axisAngle: 0 }), nailScreenMatrix: p => { c.finalX = p.x; return []; }, nailAspect: 1.7,
    nailX: { filter: x => x + 8 }, nailY: { filter: x => x }, angleFilter: { filter: x => x }, lastPlacement: null,
    rfPosition: { position: () => pose, reset() {} }, latestTrackedAt: 100,
    sessionReady: { value: true }, switching: { value: false }, latestKeypoints: {}, handVisible: { value: true }, indexAnchor: () => ({}),
    cancelRefinement() {}, renderer: { setAnimationLoop() {} }, loopToken: 0, renderOnce() {}, renderLoop() {},
    resetSmoothing() {}, rfLocator: {}, performanceNotice: { value: '' }, segmentStartedAt: null, segmentOrigin: null, running: true, loop() {},
  });
  vm.runInContext(renderCode, c);
  c.applyAnchor({}, {});
  c.toggleFreeze();
  if (!expired) assert.equal(c.finalX, .5, '可信定格锁定原位姿，不保留实时平滑滞后');
  time = 5000;
  c.applyAnchor({}, {});
  assert.equal(c.nail.visible, !expired);
  c.performanceState.quality = 'frozen';
  c.toggleFreeze();
  assert.equal(c.performanceState.quality, 'segmented');
});
