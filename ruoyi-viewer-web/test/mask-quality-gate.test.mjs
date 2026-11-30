import assert from 'node:assert/strict';
import { test } from 'node:test';
import { evaluateMaskQuality } from '../src/tryon/maskQualityGate.ts';

test('默认只复现当前线上边缘和覆盖率闸门', () => {
  assert.equal(evaluateMaskQuality({ coverage: .01, touchesBorder: false }).accepted, true);
  assert.deepEqual(evaluateMaskQuality({ coverage: .004, touchesBorder: false }).reasons, ['coverage']);
  assert.deepEqual(evaluateMaskQuality({ coverage: .02, touchesBorder: true }).reasons, ['border']);
});

test('跨帧面积突变需要调用方显式开启并可双向拒收', () => {
  const options = { maxAreaRatio: 2 };
  const enlarged = evaluateMaskQuality({ coverage: .1, touchesBorder: false, areaPixels: 201, previousAreaPixels: 100 }, options);
  assert.deepEqual(enlarged.reasons, ['area-jump']);
  assert.equal(enlarged.areaRatio, 2.01);
  assert.deepEqual(evaluateMaskQuality({ coverage: .1, touchesBorder: false, areaPixels: 49, previousAreaPixels: 100 }, options).reasons, ['area-jump']);
  assert.equal(evaluateMaskQuality({ coverage: .1, touchesBorder: false, areaPixels: 150, previousAreaPixels: 100 }, options).accepted, true);
});

test('关键点传播中心偏差可单独拒收', () => {
  const options = { maxCenterDriftPx: 12 };
  const close = evaluateMaskQuality({ coverage: .1, touchesBorder: false, center: { x: 10, y: 10 }, predictedCenter: { x: 18, y: 16 } }, options);
  assert.equal(close.accepted, true);
  assert.equal(close.centerDriftPx, 10);
  const far = evaluateMaskQuality({ coverage: .1, touchesBorder: false, center: { x: 10, y: 10 }, predictedCenter: { x: 30, y: 10 } }, options);
  assert.deepEqual(far.reasons, ['center-drift']);
  assert.equal(far.centerDriftPx, 20);
});

test('跨帧指标必须成对有效，避免用半条观测误过滤', () => {
  assert.deepEqual(evaluateMaskQuality({ coverage: .1, touchesBorder: false, areaPixels: 100 }, { maxAreaRatio: 2 }).reasons, ['invalid-metrics']);
  assert.deepEqual(evaluateMaskQuality({ coverage: .1, touchesBorder: false, center: { x: 1, y: 1 } }, { maxCenterDriftPx: 12 }).reasons, ['invalid-metrics']);
});

test('轮廓覆盖足够且不触边，也必须拒绝不关联的历史目标', () => {
  assert.deepEqual(evaluateMaskQuality({ coverage: .1, touchesBorder: false, associated: false }).reasons, ['target-lost']);
  assert.equal(evaluateMaskQuality({ coverage: .1, touchesBorder: false, associated: true }).accepted, true);
});
