import assert from 'node:assert/strict';
import { test } from 'node:test';
import { samplePerformance } from '../src/tryon/performancePolicy.ts';

const low = (nowMs, extra = {}) => ({ nowMs, fps: 19, hasHand: true, active: true, ...extra });
const initial = () => ({ quality: 'segmented', lowSince: null });

test('连续低于20fps满5秒才停分割，再满5秒才定格', () => {
  let state = samplePerformance(initial(), low(1000));
  assert.equal(samplePerformance(state, low(5999)).quality, 'segmented');
  state = samplePerformance(state, low(6000));
  assert.equal(state.quality, 'keypoints');
  assert.equal(state.lowSince, null);
  state = samplePerformance(state, low(7000));
  assert.equal(samplePerformance(state, low(11999)).quality, 'keypoints');
  assert.equal(samplePerformance(state, low(12000)).quality, 'frozen');
});

test('恢复到20fps会清掉累计慢速时间，不自动恢复质量避免来回抖动', () => {
  let state = samplePerformance(initial(), low(0));
  state = samplePerformance(state, low(4000, { fps: 20 }));
  assert.equal(state.lowSince, null);
  state = samplePerformance(state, low(5000));
  assert.equal(samplePerformance(state, low(9000)).quality, 'segmented');
  assert.equal(samplePerformance({ quality: 'keypoints', lowSince: 0 }, low(9000, { fps: 30 })).quality, 'keypoints');
});

test('初始化、后台、无手、无效采样不触发降级', () => {
  for (const extra of [{ hasHand: false }, { active: false }, { fps: NaN }, { fps: Infinity }]) {
    const state = samplePerformance({ quality: 'segmented', lowSince: 0 }, low(10000, extra));
    assert.equal(state.quality, 'segmented');
    assert.equal(state.lowSince, null);
  }
});

test('定格不再降级；时间回拨重新开始计时', () => {
  assert.equal(samplePerformance({ quality: 'frozen', lowSince: null }, low(10000)).quality, 'frozen');
  assert.equal(samplePerformance({ quality: 'segmented', lowSince: 2000 }, low(1000)).lowSince, 1000);
});
