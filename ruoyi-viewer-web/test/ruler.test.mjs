import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  clampMm,
  deltaFromSuggestion,
  formatReading,
  MINOR_TICK_MM,
  readingParts,
  RULER_SPAN_MM,
  rulerTicks,
  rulerWindow,
  snapToStep,
  suggestionTarget,
  valueFromDrag,
} from '../src/measure/ruler.ts';

test('snapToStep：吸附到步进并消掉浮点噪声', () => {
  assert.equal(snapToStep(12.34), 12.3);
  assert.equal(snapToStep(12.35), 12.4);
  // 0.1 累加出来的噪声必须被清掉，否则读数会显示 12.300000000000001
  assert.equal(snapToStep(0.1 + 0.2), 0.3);
  assert.equal(snapToStep(7.25, 0.5), 7.5);
  // 非法步进不炸
  assert.equal(snapToStep(3.14, 0), 3.14);
});

test('clampMm：夹进范围，非法值退到下限', () => {
  assert.equal(clampMm(5, 1, 50), 5);
  assert.equal(clampMm(0, 1, 50), 1);
  assert.equal(clampMm(999, 1, 50), 50);
  assert.equal(clampMm(Number.NaN, 1, 50), 1);
});

test('rulerWindow：以当前值居中，且整体不越界', () => {
  const middle = rulerWindow(12, 1, 50);
  assert.equal(middle.to - middle.from, RULER_SPAN_MM);
  assert.equal(middle.from, 5);
  assert.equal(middle.to, 19);
  // 贴下限：窗口整体右移，不能出现 0 以下的刻度
  const low = rulerWindow(1.2, 1, 50);
  assert.equal(low.from, 1);
  assert.equal(low.to, 1 + RULER_SPAN_MM);
  // 贴上限
  const high = rulerWindow(49.5, 1, 50);
  assert.equal(high.to, 50);
  assert.equal(high.from, 50 - RULER_SPAN_MM);
});

test('rulerWindow：取值范围比窗口还窄时退化成整个范围（不能 from > to）', () => {
  const window = rulerWindow(2, 1, 3, 14);
  assert.equal(window.from, 1);
  assert.equal(window.to, 3);
});

test('rulerTicks：刻度间距为步进、分类正确、位置线性', () => {
  const window = { from: 10, to: 12 };
  const pxPerMm = 100;
  const ticks = rulerTicks(window, pxPerMm);
  // 10.0 ~ 12.0 每 0.1 一格 = 21 个
  assert.equal(ticks.length, 21);
  assert.equal(ticks[0].mm, 10);
  assert.equal(ticks[0].x, 0);
  assert.equal(ticks[ticks.length - 1].mm, 12);
  assert.equal(ticks[ticks.length - 1].x, 200);
  // 整数 = 主刻度，0.5 = 中刻度，其余细分
  assert.equal(ticks[0].kind, 'major');
  assert.equal(ticks[5].mm, 10.5);
  assert.equal(ticks[5].kind, 'medium');
  assert.equal(ticks[1].mm, 10.1);
  assert.equal(ticks[1].kind, 'minor');
  // 每个主刻度都落在整数上（浮点漂移会让 11 变成 10.999999）
  const majors = ticks.filter((tick) => tick.kind === 'major').map((tick) => tick.mm);
  assert.deepEqual(majors, [10, 11, 12]);
});

test('rulerTicks：窗口从非整刻度起（拖到中间）也不漏不多', () => {
  const ticks = rulerTicks({ from: 10.05, to: 10.25 }, 1000);
  assert.deepEqual(
    ticks.map((tick) => tick.mm),
    [10.1, 10.2],
  );
  // 位置按窗口左端算，不是按 0
  assert.equal(ticks[0].x, 50);
});

test('valueFromDrag：往右拖变大、按步进吸附、夹住范围', () => {
  // 100px/mm，右拖 30px = +0.3mm
  assert.equal(valueFromDrag(12, 30, 100, 1, 50), 12.3);
  assert.equal(valueFromDrag(12, -30, 100, 1, 50), 11.7);
  // 拖一点点不足以跨步：吸附回原值（避免手抖改数）
  assert.equal(valueFromDrag(12, 3, 100, 1, 50), 12);
  // 越界夹住
  assert.equal(valueFromDrag(1.2, -500, 100, 1, 50), 1);
  assert.equal(valueFromDrag(49.8, 500, 100, 1, 50), 50);
  // pxPerMm 为 0（画布还没布局）时返回原值而不是 NaN/Infinity
  assert.equal(valueFromDrag(12, 30, 0, 1, 50), 12);
});

test('formatReading / readingParts：一位小数、整数不拖 .0、小数位单独取', () => {
  assert.equal(formatReading(12.3), '12.3');
  assert.equal(formatReading(12), '12');
  assert.equal(formatReading(12.34), '12.3');
  assert.deepEqual(readingParts(12), { integer: '12', fraction: '0' });
  assert.deepEqual(readingParts(8.5), { integer: '8', fraction: '5' });
});

test('deltaFromSuggestion：与 AI 建议的差；没有建议返回 null', () => {
  assert.equal(deltaFromSuggestion(12.3, 12), 0.3);
  assert.equal(deltaFromSuggestion(12, 12.5), -0.5);
  assert.equal(deltaFromSuggestion(12, 12), 0);
  assert.equal(deltaFromSuggestion(12, null), null);
  assert.equal(deltaFromSuggestion(12, undefined), null);
  assert.equal(deltaFromSuggestion(12, Number.NaN), null);
});

test('suggestionTarget：后端两位小数的建议落在 0.1 步进的尺子上', () => {
  // 实测后端给的是 6.85，而尺子上只有 6.8 / 6.9 两根刻度
  const width = suggestionTarget(6.85, 1, 50, 0.1);
  assert.deepEqual(width, { raw: 6.85, target: 6.9 });
  // 关键性质：跳到 target 之后，差值必须是 0——否则界面会喊"我跳了怎么还差 0.05"
  assert.equal(deltaFromSuggestion(width.target, width.target), 0);
  // 原始值不能丢：按钮文案要显示后端真值
  assert.equal(width.raw, 6.85);
  // 越界建议先夹再吸附
  assert.deepEqual(suggestionTarget(999, 1, 50, 0.1), { raw: 50, target: 50 });
  // 没有建议 / 非法建议返回 null，调用方据此不出按钮
  assert.equal(suggestionTarget(null, 1, 50, 0.1), null);
  assert.equal(suggestionTarget(undefined, 1, 50, 0.1), null);
  assert.equal(suggestionTarget(Number.NaN, 1, 50, 0.1), null);
});

test('suggestionTarget：建议已经落在刻度上时不产生位移', () => {
  const exact = suggestionTarget(12.3, 1, 50, 0.1);
  assert.equal(exact.raw, exact.target);
  assert.equal(deltaFromSuggestion(12.3, exact.target), 0);
});

test('刻度尺度常量自洽：步进 = 细分刻度，且中/主刻度是它的整数倍', () => {
  assert.equal(MINOR_TICK_MM, 0.1);
  assert.equal(Math.round(0.5 / MINOR_TICK_MM), 5);
  assert.equal(Math.round(1 / MINOR_TICK_MM), 10);
});
