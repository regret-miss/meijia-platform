import { test } from 'node:test';
import assert from 'node:assert/strict';
import { fingerCrop, fingerRecoveryCrop, maskTouchesBorder, maskFitsCrop } from '../src/tryon/maskPose.ts';

test('卷曲手指的恢复框包含各关节，保留训练 margin 并且夹在源帧内', () => {
  const points = [{ x: .55, y: .5 }, { x: .48, y: .3 }, { x: .24, y: .39 }, { x: .32, y: .41 }];
  const tight = fingerCrop(points[0], points[3], 720, 960, undefined, points[2]);
  const wide = fingerRecoveryCrop(points, 720, 960);
  assert.ok(wide.width > tight.width);
  assert.equal(wide.width, wide.height);
  for (const p of points) {
    assert.ok(p.x * 720 >= wide.x && p.x * 720 <= wide.x + wide.width);
    assert.ok(p.y * 960 >= wide.y && p.y * 960 <= wide.y + wide.height);
  }
  const edge = fingerRecoveryCrop([{ x: 0, y: .95 }, { x: .1, y: 1 }], 720, 960);
  assert.ok(edge.x >= 0 && edge.y >= 0 && edge.x + edge.width <= 720 && edge.y + edge.height <= 960);
});

test('检测四侧被截断的 mask；完整内部轮廓和空白不误判', () => {
  const size = 16;
  for (const index of [0, 15, 16 * 15, 16 * 15 + 15, 8, 16 * 8]) {
    const mask = new Uint8Array(size * size); mask[index] = 1;
    assert.equal(maskTouchesBorder(mask, size), true);
  }
  const inside = new Uint8Array(size * size); inside[8 * size + 8] = 1;
  assert.equal(maskTouchesBorder(inside, size), false);
  assert.equal(maskTouchesBorder(new Uint8Array(size * size), size), false);
});

test('恢复甲面完整包含于指尖框才返回小框，边缘/空结果和长甲保留恢复框', () => {
  const source = { x: 10, y: 20, width: 100, height: 200 };
  const target = { x: 30, y: 60, width: 60, height: 120 };
  const mask = new Uint8Array(100);
  mask[4 * 10 + 4] = 1;
  assert.equal(maskFitsCrop(mask, 10, source, target), true);
  mask[2 * 10 + 4] = 1;
  assert.equal(maskFitsCrop(mask, 10, source, target), false, '实际像素贴着小框边界，不能回小框');
  assert.equal(maskFitsCrop(new Uint8Array(100), 10, source, target), false);
  mask[2 * 10 + 4] = 0;
  mask[8 * 10 + 4] = 1;
  assert.equal(maskFitsCrop(mask, 10, source, target), false, '长甲超出框时保留大框');
});
