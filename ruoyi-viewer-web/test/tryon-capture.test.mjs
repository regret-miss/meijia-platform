import assert from 'node:assert/strict';
import { test } from 'node:test';
import { coverCrop } from '../src/tryon/capture.ts';

test('横向视口只裁去源视频上下，不放大本机截图像素', () => {
  assert.deepEqual(coverCrop({ width: 720, height: 960 }, { width: 1200, height: 600 }), { x: 0, y: 300, width: 720, height: 360 });
});
test('竖向视口只裁源视频左右，视频/高DPR叠加取同一归一化区域', () => {
  const viewport = { width: 390, height: 844 }, video = { width: 1280, height: 720 }, overlay = { width: 2560, height: 1440 };
  const a = coverCrop(video, viewport), b = coverCrop(overlay, viewport);
  for (const key of ['x', 'y', 'width', 'height']) assert.ok(Math.abs(b[key] / 2 - a[key]) < 1e-10);
  assert.equal(a.y, 0); assert.equal(a.height, 720);
  assert.ok(Math.abs(a.width / a.height - 390 / 844) < 1e-10);
});
test('未就绪/无效画面拒绝保存，不产出空图', () => {
  for (const width of [0, -1, NaN, Infinity]) assert.throws(() => coverCrop({ width, height: 720 }, { width: 390, height: 844 }), /尚未就绪/);
});
