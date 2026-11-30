import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  planSegmentation,
  SEGMENT_BUDGET_SHARE,
  SEGMENT_MIN_INTERVAL_MS,
  SEGMENT_MOVE_TRIGGER_PX,
} from '../src/tryon/segmentationPlan.ts';

/** 默认入参：已经有一份 mask、上一次推理 133ms 前开始、上一次耗时 133ms（WASM 单线程实测档）。 */
function input(overrides = {}) {
  return {
    nowMs: 1000,
    lastStartedMs: 867,
    lastCostMs: 133,
    hasMask: true,
    busy: false,
    fingerMovedPx: 0,
    ...overrides,
  };
}

test('没有 mask 时立刻跑，和间隔无关（首帧不能等）', () => {
  const plan = planSegmentation(input({ hasMask: false, lastStartedMs: null, lastCostMs: null }));
  assert.equal(plan.run, true);
  assert.equal(plan.reason, 'first');
});

test('推理在飞时不重叠——单线程 WASM 下叠起来只会互相拖慢', () => {
  const plan = planSegmentation(input({ busy: true, nowMs: 5000 }));
  assert.equal(plan.run, false);
  assert.equal(plan.reason, 'busy');
});

test('快速档（WebGPU 9ms）几乎每帧都跑：间隔被下限卡在 33ms', () => {
  const cost = 9;
  const plan = planSegmentation(input({ lastCostMs: cost, nowMs: 867 + 40 }));
  assert.equal(plan.intervalMs, SEGMENT_MIN_INTERVAL_MS, '9/0.3=30ms < 33ms 下限');
  assert.equal(plan.run, true);
  assert.equal(plan.reason, 'budget');
});

test('慢速档（WASM 133ms）自动退到约 2.3 次/秒，而不是把主线程排满', () => {
  const interval = 133 / SEGMENT_BUDGET_SHARE;
  assert.ok(Math.abs(interval - 443.33) < 0.01, `133/0.3=${interval}`);
  const early = planSegmentation(input({ nowMs: 867 + 300 }));
  assert.equal(early.run, false, '300ms 时还在预算外');
  assert.equal(early.reason, 'none');
  assert.ok(Math.abs(early.waitMs - (interval - 300)) < 0.01, `waitMs=${early.waitMs}`);
  const onTime = planSegmentation(input({ nowMs: 867 + interval }));
  assert.equal(onTime.run, true);
  assert.equal(onTime.reason, 'budget');
  assert.equal(onTime.waitMs, 0);
});

test('指尖移动超过阈值且上一次推理已结束 → 提前刷新（裁剪框已经变了）', () => {
  const moved = planSegmentation(input({
    nowMs: 867 + 140,
    fingerMovedPx: SEGMENT_MOVE_TRIGGER_PX,
  }));
  assert.equal(moved.run, true);
  assert.equal(moved.reason, 'moved');
  const almost = planSegmentation(input({ nowMs: 867 + 140, fingerMovedPx: SEGMENT_MOVE_TRIGGER_PX - 1 }));
  assert.equal(almost.run, false, '差 1px 不该触发');
});

test('移动也不能把自己排满：上一次推理还没跑完就不重跑', () => {
  const plan = planSegmentation(input({ nowMs: 867 + 60, fingerMovedPx: 400 }));
  assert.equal(plan.run, false, '60ms < 上次耗时 133ms，再快也只是卡住主线程');
  assert.equal(plan.reason, 'none');
});

test('耗时未知或异常时退回下限，不产生 0/NaN/无穷大的间隔', () => {
  for (const cost of [null, 0, -5, Number.NaN, Number.POSITIVE_INFINITY]) {
    const plan = planSegmentation(input({ lastCostMs: cost, nowMs: 867 + SEGMENT_MIN_INTERVAL_MS }));
    assert.equal(plan.intervalMs, SEGMENT_MIN_INTERVAL_MS, `cost=${cost}`);
    assert.equal(plan.run, true);
  }
});

test('手刚回到画面（基准被清掉）时立刻重测，不等旧间隔', () => {
  const plan = planSegmentation(input({ lastStartedMs: null, lastCostMs: 133, nowMs: 9000 }));
  assert.equal(plan.run, true);
  assert.equal(plan.reason, 'first');
});