import assert from 'node:assert/strict';
import { test } from 'node:test';

import { OneEuroAngleFilter, OneEuroFilter } from '../src/tryon/oneEuro.ts';

const STEP = 1 / 30;

test('OneEuroFilter：恒定输入不产生漂移', () => {
  const filter = new OneEuroFilter();
  let time = 0;
  let output = 0;
  for (let index = 0; index < 60; index += 1) {
    output = filter.filter(0.4, time);
    time += STEP;
  }
  assert.ok(Math.abs(output - 0.4) < 1e-6, `实际 ${output}`);
});

test('OneEuroFilter：抖动被压低，且跟得上阶跃', () => {
  const filter = new OneEuroFilter();
  const noisy = [];
  let time = 0;
  for (let index = 0; index < 90; index += 1) {
    const noise = index % 2 === 0 ? 0.01 : -0.01;
    noisy.push(filter.filter(0.5 + noise, time));
    time += STEP;
  }
  const tail = noisy.slice(-30);
  const spread = Math.max(...tail) - Math.min(...tail);
  assert.ok(spread < 0.008, `稳态抖动应被压低，实际幅度 ${spread}`);

  // 阶跃到 0.8 后应在半秒内跟上大半
  for (let index = 0; index < 20; index += 1) {
    filter.filter(0.8, time);
    time += STEP;
  }
  assert.ok(filter.filter(0.8, time) > 0.75);
});

test('OneEuroAngleFilter：跨 ±π 解卷绕，不被 2π 跳变带偏', () => {
  const filter = new OneEuroAngleFilter();
  let time = 0;
  const nearPi = 3.1;
  filter.filter(nearPi, time);
  time += STEP;
  filter.filter(-3.1, time); // 等价于继续转过 π
  time += STEP;
  const output = filter.filter(-3.05, time);
  // 过滤后的角度应仍在 ±π 附近，而不是被拉回到 0 附近
  assert.ok(Math.abs(output) > 3, `实际 ${output}`);
});

test('reset 后重新起算，不受历史影响', () => {
  const filter = new OneEuroFilter();
  let time = 0;
  for (let index = 0; index < 30; index += 1) {
    filter.filter(1, time);
    time += STEP;
  }
  filter.reset();
  const output = filter.filter(0.2, time);
  assert.equal(output, 0.2);
});