import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import ts from 'typescript';
import { parse } from 'vue/compiler-sfc';
import * as fingers from '../src/tryon/fingers.ts';
import { indexAnchor } from '../src/tryon/anchor.ts';
import { createTrackingFrame } from '../src/tryon/trackingFrame.ts';

test('冻结帧不随视频前进，尺寸变化时重新匹配像素空间', () => {
  const oldDocument = globalThis.document;
  const canvas = { width: 0, height: 0, pixels: null, getContext: () => ({ drawImage(video) { canvas.pixels = video.pixels; } }) };
  globalThis.document = { createElement: () => canvas };
  try {
    const capture = createTrackingFrame();
    const video = { videoWidth: 720, videoHeight: 960, pixels: 'frame A' };
    const frame = capture.capture(video);
    video.pixels = 'frame B';
    assert.equal(frame.pixels, 'frame A');
    assert.deepEqual([frame.width, frame.height], [720, 960]);
    video.videoWidth = 960; video.videoHeight = 720;
    assert.equal(capture.capture(video), frame, '复用画布，不为每帧分配画布');
    assert.deepEqual([frame.width, frame.height], [960, 720]);
    assert.equal(frame.pixels, 'frame B');
  } finally { globalThis.document = oldDocument; }
});

const script = parse(readFileSync(new URL('../src/pages/TryonPage.vue', import.meta.url), 'utf8')).descriptor.scriptSetup.content;
const ast = ts.createSourceFile('page.ts', script, ts.ScriptTarget.Latest, true);
const fn = ast.statements.find(n => ts.isFunctionDeclaration(n) && n.name?.text === 'loop');
const code = ts.transpileModule(fn.getText(ast), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;

for (const measuring of [false, true]) for (const coverageMode of [false, true]) test(`异步追踪后分割仍取同一帧；${measuring ? '测量保留五指轮转' : '试戴只刷新所显示甲片'}；诊断${coverageMode}`, async () => {
  const keypoints = Object.fromEntries(fingers.FINGERS.flatMap(f => Object.values(fingers.FINGER_LANDMARKS[f]).map(n => [n, { x: .5, y: .5, z: 0 }])));
  const video = { currentTime: 1, pixels: 'A' };
  const source = { pixels: null };
  let candidates, segmented;
  const context = vm.createContext({
    ...fingers, indexAnchor, loopToken: 0, running: true, camera: { video }, nail: {}, document: { hidden: false }, frozen: { value: false },
    performance: { now: () => 100 }, requestAnimationFrame: cb => cb(), FRAME_INTERVAL_MS: 33, createTrackingFrame: () => ({ capture: () => { source.pixels = video.pixels; return source; } }),
    tracker: { detect: async input => { assert.equal(input, source); video.pixels = 'B'; video.currentTime = 2; return [{ keypoints }]; } },
    probeMode: false, coverageMode, handVisible: { value: false }, LIGHT_EVERY: 30, syntheticMode: false, updateArReading() {},
    planSegmentation: () => ({ run: true, intervalMs: 33 }), segmentStartedAt: null, segmentCostMs: null,
    fingerState: Object.fromEntries(fingers.FINGERS.map(f => [f, {}])), segmenting: false, fingerMovedPixels: () => 0,
    measuring: { value: measuring }, performanceState: { quality: 'segmented' }, segmenter: {}, rfLocator: null, activeFinger: { value: null },
    segmentOrigin: null, reusedInLastCycle: 0, reusedFrames: 0, bootRevision: 0, segmentIntervalMs: 0,
    nextFingerToSegment: (_rotation, order) => { candidates = Array.from(order); return order[0]; },
    analyse: async (_hand, _finger, frame) => { segmented = frame.pixels; },
    drawArLayer() {}, applyAnchor() { context.running = false; },
    presentTrackedFrame(frame) { assert.equal(frame.pixels, 'A'); },
  });
  vm.runInContext(code, context);
  await context.loop();
  assert.equal(segmented, 'A', '不能裁异步推理结束时已前进到 B 的视频');
  assert.deepEqual(candidates, measuring ? Array.from(fingers.FINGERS) : ['INDEX']);
  if (coverageMode) {
    keypoints.index_tip.x = .9;
    assert.equal(context.latestCoverageFrame.mediaTime, 1, '显示元数据属于捕获帧A，不读已推进视频B');
    assert.equal(context.latestCoverageFrame.points.index_tip.x, .5, '后续追踪不得改写已呈现帧的点');
  }
});
