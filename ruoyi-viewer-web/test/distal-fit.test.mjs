import assert from 'node:assert/strict';
import { test } from 'node:test';
import { fingerCrop, localOffset, propagateMaskPose } from '../src/tryon/maskPose.ts';
import { OneEuroFilter } from '../src/tryon/oneEuro.ts';

test('弯指MCP/TIP接近时，裁剪仍包含甲床远节两端与上下文', () => {
  const mcp = { x: 160 / 720, y: 350 / 960 }, tip = { x: 170 / 720, y: 351 / 960 }, dip = { x: 106 / 720, y: 337 / 960 };
  const crop = fingerCrop(mcp, tip, 720, 960, undefined, dip);
  for (const p of [tip, dip]) {
    assert.ok(p.x * 720 > crop.x && p.x * 720 < crop.x + crop.width);
    assert.ok(p.y * 960 > crop.y && p.y * 960 < crop.y + crop.height);
  }
  assert.ok(crop.width > 64 && crop.height > 64);
});
test('弯指掌指投影收缩不改变甲面尺度，视觉传播只依据远节', () => {
  const frame = { width: 720, height: 960 }, tip = { x: 170 / 720, y: 351 / 960 }, dip = { x: 106 / 720, y: 337 / 960 };
  const pose = { x: 150 / 720, y: 347 / 960, length: 58 / 720, width: 27 / 960, angle: .1, coverage: .2, pixels: 2000 };
  const offset = localOffset(pose, tip, dip, frame);
  const translated = propagateMaskPose(pose, offset, { x: tip.x + .02, y: tip.y + .01 }, { x: dip.x + .02, y: dip.y + .01 }, frame);
  assert.ok(Math.abs(translated.x - pose.x - .02) < 1e-12);
  assert.ok(Math.abs(translated.y - pose.y - .01) < 1e-12);
  assert.ok(Math.abs(translated.length - pose.length) < 1e-12);
  assert.ok(Math.abs(translated.angle - pose.angle) < 1e-12);
});
test('视频像素滤波保留既有参数，移动时比归一化输入更快跟随', () => {
  const options = { freq: 30, minCutoff: 1, beta: .007, dCutoff: 1 };
  const pixel = new OneEuroFilter(options), normalized = new OneEuroFilter(options);
  pixel.filter(100, 0); normalized.filter(100 / 720, 0);
  let a, b;
  for (let i = 1; i <= 12; i++) { a = pixel.filter(100 + i * 6, i / 30); b = normalized.filter((100 + i * 6) / 720, i / 30) * 720; }
  assert.ok(172 - a < 172 - b, `像素滤波延迟${172-a}，归一化延迟${172-b}`);
  assert.ok(Number.isFinite(a));
});
