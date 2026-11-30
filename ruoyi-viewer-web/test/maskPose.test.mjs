import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  fingerCrop,
  localOffset,
  maskPose,
  maskRenderSpans,
  nearestComponent,
  propagateOffset,
  propagateMask,
} from '../src/tryon/maskPose.ts';

const SIZE = 64;

/** 造一张 size×size 的 mask，用回调决定每个像素是否前景。 */
function makeMask(predicate) {
  const mask = new Uint8Array(SIZE * SIZE);
  for (let y = 0; y < SIZE; y += 1) {
    for (let x = 0; x < SIZE; x += 1) {
      if (predicate(x, y)) mask[y * SIZE + x] = 1;
    }
  }
  return mask;
}

const CROP = { height: 100, width: 100, x: 50, y: 20 };

test('maskPose：轴对齐矩形 → 质心居中、主轴沿 x、跨度正确', () => {
  const mask = makeMask((x, y) => x >= 12 && x < 52 && y >= 28 && y < 36);
  const pose = maskPose(mask, SIZE, CROP, 300, 400);
  assert.ok(pose, '应能算出位姿');
  // 质心是像素均值：x∈[12,52) → 31.5，y∈[28,36) → 31.5（不是几何中心 32）
  // → 帧坐标 (50 + 31.5*100/64, 20 + 31.5*100/64)，再归一化到 300×400
  assert.ok(Math.abs(pose.x - (50 + (31.5 * 100) / SIZE) / 300) < 1e-6);
  assert.ok(Math.abs(pose.y - (20 + (31.5 * 100) / SIZE) / 400) < 1e-6);
  assert.ok(Math.abs(pose.angle) < 1e-9, `主轴应沿 x 轴，实际 ${pose.angle}`);
  // 跨度按像素边界算：x 方向 51-12=39 px，y 方向 35-28=7 px
  assert.ok(Math.abs(pose.length - ((39 / SIZE) * 100) / 300) < 1e-6);
  assert.ok(Math.abs(pose.width - ((7 / SIZE) * 100) / 400) < 1e-6);
  assert.ok(Math.abs(pose.coverage - (40 * 8) / (SIZE * SIZE)) < 1e-9);
  assert.equal(pose.renderLength, pose.length, '对称轮廓不额外扩大');
  assert.equal(pose.renderWidth, pose.width);
});

test('完整渐窄甲面以质心为锚，视觉范围覆盖每个前景点且测量跨度不变', () => {
  const size = 256, mask = new Uint8Array(size * size);
  for (let y = 48; y <= 208; y++) {
    const half = 8 + (y - 48) / 160 * 44;
    for (let x = 0; x < size; x++) if (Math.abs(x - 128) <= half) mask[y * size + x] = 1;
  }
  const pose = maskPose(mask, size, { x: 0, y: 0, width: size, height: size }, size, size);
  assert.equal(pose.pixels, 9665);
  assert.equal(pose.length * size, 160, '测量保留原始总跨度');
  assert.ok(pose.renderLength > pose.length);
  const cx = pose.x * size, cy = pose.y * size, cos = Math.cos(pose.angle), sin = Math.sin(pose.angle);
  let oldLost = 0, newLost = 0;
  for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) {
    if (!mask[y * size + x]) continue;
    const along = (x - cx) * cos + (y - cy) * sin;
    const across = -(x - cx) * sin + (y - cy) * cos;
    if (Math.abs(along) > pose.length * size / 2 || Math.abs(across) > pose.width * size / 2) oldLost++;
    if (Math.abs(along) > pose.renderLength * size / 2 || Math.abs(across) > pose.renderWidth * size / 2) newLost++;
  }
  assert.equal(oldLost, 427, '旧范围复现甲面截断');
  assert.equal(newLost, 0, '新视觉范围不能裁掉输入甲面');
});

test('旧位姿兼容；视觉跨度无效或偏小时不缩小实测范围', () => {
  const pose = { length: .3, width: .1 };
  assert.deepEqual(maskRenderSpans(pose), pose);
  for (const value of [0, -1, NaN, Infinity, .01]) {
    assert.deepEqual(maskRenderSpans({ ...pose, renderLength: value, renderWidth: value }), pose);
  }
  assert.deepEqual(maskRenderSpans({ ...pose, renderLength: .4, renderWidth: .2 }), { length: .4, width: .2 });
});

test('maskPose：45° 旋转矩形 → 主轴为 π/4', () => {
  // 沿 x=y 方向的细长条
  const mask = makeMask((x, y) => Math.abs(x - y) <= 2 && x >= 12 && x <= 52);
  const pose = maskPose(mask, SIZE, CROP, 300, 400);
  assert.ok(pose);
  assert.ok(Math.abs(pose.angle - Math.PI / 4) < 0.05, `实际 ${pose.angle}`);
});

test('maskPose：前景过少返回 null', () => {
  const mask = makeMask((x, y) => x === 0 && y === 0);
  assert.equal(maskPose(mask, SIZE, CROP, 300, 400), null);
});

test('nearestComponent：只留最靠近给定点的连通域', () => {
  const mask = makeMask(
    (x, y) =>
      (x >= 4 && x < 12 && y >= 4 && y < 12) || (x >= 40 && x < 56 && y >= 40 && y < 56),
  );
  const nearLeft = nearestComponent(mask, SIZE, 8, 8);
  assert.equal(nearLeft.reduce((sum, value) => sum + value, 0), 64);
  assert.equal(nearLeft[4 * SIZE + 4], 1);
  assert.equal(nearLeft[40 * SIZE + 40], 0);

  const nearRight = nearestComponent(mask, SIZE, 48, 48);
  assert.equal(nearRight.reduce((sum, value) => sum + value, 0), 256);
  assert.equal(nearRight[40 * SIZE + 40], 1);
});

test('nearestComponent：噪点被最小面积阈值挡掉', () => {
  const mask = makeMask((x, y) => x === 2 && y === 2);
  const kept = nearestComponent(mask, SIZE, 2, 2);
  assert.equal(kept.reduce((sum, value) => sum + value, 0), 0);
});

test('已获取目标优先关联传播mask，不跳到裁框中心的邻甲', () => {
  const reference = makeMask((x, y) => x >= 4 && x < 12 && y >= 24 && y < 40);
  const mask = makeMask((x, y) => reference[y * SIZE + x] || (x >= 28 && x < 40 && y >= 24 && y < 40));
  const selected = nearestComponent(mask, SIZE, 32, 32, reference);
  assert.deepEqual(selected, reference);
  const distractorOnly = makeMask((x, y) => x >= 28 && x < 40 && y >= 24 && y < 40);
  assert.equal(nearestComponent(distractorOnly, SIZE, 32, 32, reference).some(Boolean), false,
    '历史目标消失时，不用最近的其他域补位');
});

test('mask传播在非方形视频中保持同帧轮廓，并处理旋转、缩放和裁框变化', () => {
  const size = 64, frame = { width: 640, height: 480 };
  const crop = { x: 0, y: 0, width: 64, height: 64 };
  const mask = makeMask((x, y) => x >= 20 && x <= 28 && y >= 16 && y <= 40);
  const reference = { mask, size, crop, frame, tip: { x: 32 / 640, y: 16 / 480 }, dip: { x: 32 / 640, y: 48 / 480 } };
  assert.deepEqual(propagateMask(reference, reference.tip, reference.dip, frame, crop, size), mask);
  assert.deepEqual(propagateMask(reference, reference.tip, reference.dip, { width: 1280, height: 960 }, { x: 0, y: 0, width: 128, height: 128 }, size), mask,
    '取景分辨率改变，旧裁框和旧TIP仍必须按旧帧像素换算');
  // 旧tip(32,16) -> 新tip(128,128)，旧向量(0,-32) -> 新向量(64,0)。
  const tip = { x: 128 / 640, y: 128 / 480 }, dip = { x: 64 / 640, y: 128 / 480 };
  const projected = propagateMask(reference, tip, dip, frame, { x: 64, y: 96, width: 128, height: 128 }, size);
  for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) {
    // 当前每格2px，逆变换 old=(y+16,48-x)。
    const ox = y + 16, oy = 48 - x;
    const expected = ox >= 20 && ox <= 28 && oy >= 16 && oy <= 40 ? 1 : 0;
    assert.equal(projected[y * size + x], expected, `${x},${y}`);
  }
  assert.equal(propagateMask(reference, tip, tip, frame, crop, size).some(Boolean), false, '退化基不能抓取邻甲');
});

test('多个相交域按交并比关联，空历史不能回退成最近域', () => {
  const reference = makeMask((x, y) => x >= 4 && x < 20 && y >= 8 && y < 48);
  const mask = makeMask((x, y) => (x >= 4 && x < 20 && y >= 8 && y < 32) || (x >= 18 && x < 32 && y >= 40 && y < 56));
  const selected = nearestComponent(mask, SIZE, 25, 45, reference);
  assert.equal(selected[10 * SIZE + 8], 1);
  assert.equal(selected[45 * SIZE + 25], 0);
  assert.equal(nearestComponent(mask, SIZE, 25, 45, new Uint8Array(SIZE * SIZE)).some(Boolean), false);
});

test('fingerCrop：正方形、夹在图内、中心超过指尖', () => {
  // 手指竖直向下（图像坐标 y 向下）：mcp (0.5, 0.3) → tip (0.5, 0.6)
  const crop = fingerCrop({ x: 0.5, y: 0.3 }, { x: 0.5, y: 0.6 }, 720, 1280, 0.15);
  assert.equal(crop.width, crop.height);
  assert.ok(crop.x >= 0 && crop.y >= 0);
  assert.ok(crop.x + crop.width <= 720 && crop.y + crop.height <= 1280);
  const centerY = crop.y + crop.height / 2;
  assert.ok(centerY > 0.6 * 1280, `裁剪中心应在指尖之外，实际 ${centerY}`);
});

test('localOffset / propagateOffset：同一姿态下可来回换算', () => {
  const mcp = { x: 0.5, y: 0.3 };
  const tip = { x: 0.5, y: 0.62 };
  const centroid = { x: 0.51, y: 0.66 };
  const offset = localOffset(centroid, tip, mcp);
  const restored = propagateOffset(offset, tip, mcp);
  assert.ok(Math.abs(restored.x - centroid.x) < 1e-12);
  assert.ok(Math.abs(restored.y - centroid.y) < 1e-12);
});

test('propagateOffset：手指转向后偏移随手指一起旋转', () => {
  // 局部偏移：沿手指方向 0.05、垂直 0
  const horizontalMcp = { x: 0.2, y: 0.5 };
  const horizontalTip = { x: 0.6, y: 0.5 };
  const moved = propagateOffset({ along: 0.05, perp: 0 }, horizontalTip, horizontalMcp);
  assert.ok(Math.abs(moved.x - 0.65) < 1e-12);
  assert.ok(Math.abs(moved.y - 0.5) < 1e-12);
});
