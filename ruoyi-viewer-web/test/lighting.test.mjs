import assert from 'node:assert/strict';
import { test } from 'node:test';

import { estimateLight } from '../src/tryon/lighting.ts';

/** 造 n 个同色像素的 RGBA 缓冲。 */
function solid(r, g, b, n = 16) {
  const pixels = new Uint8ClampedArray(n * 4);
  for (let index = 0; index < n; index += 1) {
    pixels[index * 4] = r;
    pixels[index * 4 + 1] = g;
    pixels[index * 4 + 2] = b;
    pixels[index * 4 + 3] = 255;
  }
  return pixels;
}

test('中性灰：强度居中、颜色保持中性', () => {
  const light = estimateLight(solid(128, 128, 128));
  assert.ok(Math.abs(light.intensity - (0.5 + (128 / 255) * 2)) < 1e-9);
  assert.deepEqual(light.color, [1, 1, 1]);
  assert.equal(light.warmth, 0);
});

test('暗环境压低强度、亮环境抬高，且被夹在范围内', () => {
  // 映射为 0.5 + 亮度×2：全黑 → 0.5，全白 → 2.5（夹取范围只是上下界保护）
  assert.equal(estimateLight(solid(0, 0, 0)).intensity, 0.5);
  assert.equal(estimateLight(solid(255, 255, 255)).intensity, 2.5);
  const mid = estimateLight(solid(200, 190, 180)).intensity;
  assert.ok(mid >= 0.5 && mid <= 3);
});

test('暖光：R 多于 B → warmth > 0，且红灯比例更高（只吃一半）', () => {
  const light = estimateLight(solid(255, 200, 160));
  assert.ok(light.warmth > 0);
  assert.ok(light.color[0] > light.color[2]);
  // 峰值通道归一化为 1，色偏按 TINT_STRENGTH=0.5 折算
  assert.ok(Math.abs(light.color[0] - 1) < 1e-9);
  assert.ok(Math.abs(light.color[2] - (1 + (160 / 255 - 1) * 0.5)) < 1e-9);
});

test('冷光：B 多于 R → warmth < 0', () => {
  const light = estimateLight(solid(180, 200, 255));
  assert.ok(light.warmth < 0);
  assert.ok(light.color[2] > light.color[0]);
});

test('空缓冲回落到中性值，不产生 NaN', () => {
  const light = estimateLight(new Uint8ClampedArray(0));
  assert.deepEqual(light, { color: [1, 1, 1], intensity: 1, warmth: 0 });
});