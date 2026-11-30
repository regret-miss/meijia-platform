import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  formatMillimeters,
  LENGTH_MAX_MM,
  stepMillimeters,
  toMillimeters,
  WIDTH_MAX_MM,
} from '../src/measure/sizes.ts';

test('toMillimeters：接受 1~上限内的 1~2 位小数', () => {
  assert.equal(toMillimeters('12.3', WIDTH_MAX_MM), 12.3);
  assert.equal(toMillimeters(' 12.30 ', WIDTH_MAX_MM), 12.3);
  assert.equal(toMillimeters('1', WIDTH_MAX_MM), 1);
  assert.equal(toMillimeters('50', WIDTH_MAX_MM), 50);
  assert.equal(toMillimeters('100', LENGTH_MAX_MM), 100);
});

test('toMillimeters：越界与超精度一律拒绝（后端 @Digits/@DecimalMax 同口径）', () => {
  assert.equal(toMillimeters('12.345', WIDTH_MAX_MM), null, '三位小数应被拒');
  assert.equal(toMillimeters('0.9', WIDTH_MAX_MM), null, '小于 1mm 应被拒');
  assert.equal(toMillimeters('50.1', WIDTH_MAX_MM), null, '超过宽上限应被拒');
  assert.equal(toMillimeters('100.5', LENGTH_MAX_MM), null, '超过长上限应被拒');
  assert.equal(toMillimeters('', WIDTH_MAX_MM), null);
  assert.equal(toMillimeters('abc', WIDTH_MAX_MM), null);
  assert.equal(toMillimeters('-12', WIDTH_MAX_MM), null, '负号不在允许字符内');
});

test('stepMillimeters：±0.1 步进并夹在 [1, 上限] 内', () => {
  assert.equal(stepMillimeters('12.3', 0.1, WIDTH_MAX_MM), '12.4');
  assert.equal(stepMillimeters('12.3', -0.1, WIDTH_MAX_MM), '12.2');
  assert.equal(stepMillimeters('50', 0.1, WIDTH_MAX_MM), '50.0', '上限不再涨');
  assert.equal(stepMillimeters('1', -0.1, LENGTH_MAX_MM), '1.0', '下限不再降');
  assert.equal(stepMillimeters('', 0.1, WIDTH_MAX_MM), '1.0', '空值从下限起步');
});

test('formatMillimeters：去掉尾随 0', () => {
  assert.equal(formatMillimeters(12.3), '12.3');
  assert.equal(formatMillimeters(12.0), '12');
  assert.equal(formatMillimeters(7.25), '7.25');
});