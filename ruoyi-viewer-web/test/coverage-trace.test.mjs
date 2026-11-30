import assert from 'node:assert/strict';
import { test } from 'node:test';
import { coverageTraceEnabled, makeCoverageTrace } from '../src/tryon/coverageTrace.ts';

function fixture() {
  const identity = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1];
  const png = 'data:image/png;base64,cG5n';
  const frame = { width: 640, height: 480 };
  const points = { index_tip: { x: .4, y: .3, z: 0 } };
  return {
    capture: { capturedAt: 100, mediaTime: 1, frame, points, imagePng: png, matrix: identity },
    nail: { query: 1, score: .9, mask: Uint8Array.of(0, 1, 1, 0), size: 2, crop: { x: 10, y: 20, width: 20, height: 30 } },
    pose: { x: .4, y: .3, angle: 0, length: .1, width: .05, coverage: .5, pixels: 2 },
    alpha: Uint8Array.of(1, 0, 0, 1),
    display: { capturedAt: 166, mediaTime: 1.066, frame: { ...frame }, points: structuredClone(points), imagePng: png, overlayPng: png,
      renderedAt: 200, matrix: [...identity], unfilteredMatrix: [...identity], visible: true, placement: { x: .4, y: .3, axisAngle: 0, scaleX: .1, scaleY: .1, source: 'mask' }, rendererSize: { width: 640, height: 480 } },
    meshes: [{ name: 'NailSurface', positions: [0, 0, 0, 1, 0, 0, 0, 1, 0], uv1: [0, 0, 1, 0, 0, 1], indices: [0, 1, 2], matrix: [...identity], sides: [2] }],
    aspect: 1.7, mirrored: false,
  };
}

test('覆盖诊断必须同时显式probe、coverage和录制视频，普通摄像头不开放', () => {
  assert.equal(coverageTraceEnabled(true, '1', '/test/clip.webm'), true);
  for (const args of [[false, '1', '/test/clip.webm'], [true, '', '/test/clip.webm'], [true, '1', '']]) assert.equal(coverageTraceEnabled(...args), false);
});

test('定位输入与随后显示帧各自保存元数据，不把可变关键点、mask、几何引用留在记录里', () => {
  const input = fixture(), trace = makeCoverageTrace(input);
  input.capture.points.index_tip.x = .9;
  input.display.points.index_tip.x = .8;
  input.nail.mask[1] = 0;
  input.alpha[0] = 0;
  input.meshes[0].positions[0] = 10;
  input.display.matrix[12] = 10;
  assert.equal(trace.capture.points.index_tip.x, .4);
  assert.equal(trace.display.points.index_tip.x, .4);
  assert.equal(trace.capture.mediaTime, 1);
  assert.equal(trace.display.mediaTime, 1.066);
  assert.deepEqual(trace.localization.mask, [0, 1, 1, 0]);
  assert.deepEqual(trace.alpha.mask, [1, 0, 0, 1]);
  assert.equal(trace.meshes[0].positions[0], 0);
  assert.equal(trace.display.matrix[12], 0);
  assert.match(trace.warning, /not pixel ground truth/);
});

for (const mismatch of ['dimensions', 'older-display', 'nonfinite', 'missing-image', 'hidden', 'bad-mask', 'bad-index']) test(`拒绝不可复算诊断：${mismatch}`, () => {
  const input = fixture();
  if (mismatch === 'dimensions') input.display.frame.width = 1280;
  if (mismatch === 'older-display') input.display.capturedAt = 99;
  if (mismatch === 'nonfinite') input.display.matrix[0] = NaN;
  if (mismatch === 'missing-image') input.capture.imagePng = '';
  if (mismatch === 'hidden') input.display.visible = false;
  if (mismatch === 'bad-mask') input.nail.mask[0] = 255;
  if (mismatch === 'bad-index') input.meshes[0].indices[0] = 100;
  assert.throws(() => makeCoverageTrace(input), /诊断/);
});
