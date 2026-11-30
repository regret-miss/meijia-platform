import assert from 'node:assert/strict';
import { test } from 'node:test';

import { MAX_LONG_EDGE, MIN_LONG_EDGE, SHARPNESS_FLOOR, sharpnessOf, targetSize } from '../src/measure/photo.ts';

const SIZE = 128;

/** 固定种子的伪随机（mulberry32），保证测试可复现。 */
function random(seed) {
  let state = seed;
  return () => {
    state = (state + 0x6d2b79f5) | 0;
    let t = Math.imul(state ^ (state >>> 15), 1 | state);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function noiseGray() {
  const next = random(20260921);
  const gray = new Uint8ClampedArray(SIZE * SIZE);
  for (let index = 0; index < gray.length; index += 1) gray[index] = next() * 255;
  return gray;
}

/** 3×3 均值模糊，模拟失焦/运动模糊。 */
function blur(gray) {
  const out = new Uint8ClampedArray(gray.length);
  for (let y = 1; y < SIZE - 1; y += 1) {
    for (let x = 1; x < SIZE - 1; x += 1) {
      let sum = 0;
      for (let dy = -1; dy <= 1; dy += 1) {
        for (let dx = -1; dx <= 1; dx += 1) sum += gray[(y + dy) * SIZE + x + dx];
      }
      out[y * SIZE + x] = sum / 9;
    }
  }
  return out;
}

test('纯色画面无梯度，清晰度为 0', () => {
  const gray = new Uint8ClampedArray(SIZE * SIZE).fill(128);
  assert.equal(sharpnessOf(gray, SIZE, SIZE), 0);
});

test('纹理画面清晰度高于下限，模糊后显著下降', () => {
  const sharp = noiseGray();
  const blurred = blur(sharp);
  const sharpValue = sharpnessOf(sharp, SIZE, SIZE);
  const blurredValue = sharpnessOf(blurred, SIZE, SIZE);
  assert.ok(sharpValue > SHARPNESS_FLOOR, `清晰纹理应高于下限，实际 ${sharpValue}`);
  assert.ok(blurredValue < sharpValue * 0.2, `模糊后应大幅下降，实际 ${blurredValue}`);
});

test('尺寸过小不参与计算，返回 0', () => {
  assert.equal(sharpnessOf(new Uint8ClampedArray(4), 2, 2), 0);
});

test('targetSize：手机直出的大图等比缩到长边上限（够小、不踩 2000px 红线）', () => {
  const portrait = targetSize(3000, 4000);
  assert.equal(portrait.scaled, true);
  assert.equal(portrait.height, MAX_LONG_EDGE);
  assert.equal(portrait.width, 1800);
  // 缩放后的长边仍高于 §5.4 红线，否则等于我们把照片压到不合格
  assert.ok(Math.max(portrait.width, portrait.height) >= MIN_LONG_EDGE);
});

test('targetSize：横构图缩长边那一侧，比例不歪', () => {
  const landscape = targetSize(4032, 3024);
  assert.deepEqual(landscape, { width: MAX_LONG_EDGE, height: 1800, scaled: true });
});

test('targetSize：不用缩的（含刚好等于上限）原样返回，绝不放大', () => {
  assert.deepEqual(targetSize(960, 1280), { width: 960, height: 1280, scaled: false });
  assert.deepEqual(targetSize(2400, 1800), { width: 2400, height: 1800, scaled: false });
  // 低于红线的照片照旧交给 warnings 提示重拍，而不是在这里被放大
  assert.deepEqual(targetSize(800, 600), { width: 800, height: 600, scaled: false });
});

test('targetSize：极端细长图不会算出 0 边长', () => {
  const wide = targetSize(9000, 100);
  assert.deepEqual(wide, { width: MAX_LONG_EDGE, height: 27, scaled: true });
});