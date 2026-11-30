import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  calibrationWarnings,
  clampScalar,
  clampToImage,
  distanceToSegment,
  lineLength,
  MIN_CALIBRATION_PX,
  REFERENCE_PRESETS,
  snapToAxis,
  SNAP_TOLERANCE_DEG,
  toDisplayPoint,
  toImagePoint,
  translateSegment,
} from '../src/measure/calibration.ts';

test('显示坐标 ↔ 原图像素：往返一致（坐标契约的核心）', () => {
  const transform = { scale: 0.37, offsetX: 12, offsetY: 8 };
  const imagePoint = { x: 640, y: 480 };
  const display = toDisplayPoint(imagePoint, transform);
  assert.equal(Math.round(display.x), Math.round(640 * 0.37 + 12));
  const back = toImagePoint(display, transform);
  assert.ok(Math.abs(back.x - imagePoint.x) < 1e-9);
  assert.ok(Math.abs(back.y - imagePoint.y) < 1e-9);
});

test('参照物预设用标准尺寸，不是随手取整', () => {
  const card = REFERENCE_PRESETS.find((preset) => preset.key === 'card');
  assert.equal(card?.knownMm, 85.6, '银行卡长边是 85.60mm（ISO/IEC 7810 ID-1）');
  const coin = REFERENCE_PRESETS.find((preset) => preset.key === 'coin-1');
  assert.equal(coin?.knownMm, 25, '1 元硬币直径 25mm');
});

test('标定线太短或长度越界都会被提示', () => {
  const short = calibrationWarnings({ x: 0, y: 0 }, { x: MIN_CALIBRATION_PX - 1, y: 0 }, 85.6);
  assert.equal(short.length, 1);
  assert.match(short[0], /太短/);

  const absurd = calibrationWarnings({ x: 0, y: 0 }, { x: 200, y: 0 }, 500);
  assert.equal(absurd.length, 1);
  assert.match(absurd[0], /1~300mm/);

  assert.deepEqual(calibrationWarnings({ x: 0, y: 0 }, { x: 200, y: 0 }, 85.6), []);
});

test('点被夹进图内，拖出画面不会提交越界坐标', () => {
  assert.deepEqual(clampToImage({ x: -5, y: 30 }, 100, 80), { x: 0, y: 30 });
  assert.deepEqual(clampToImage({ x: 120, y: 90 }, 100, 80), { x: 100, y: 80 });
});

test('线段长度按欧氏距离算', () => {
  assert.equal(lineLength({ x: 0, y: 0 }, { x: 3, y: 4 }), 5);
});

test('接近水平的线吸附成水平：只抹平 y，x 保留（长度变成投影长度）', () => {
  const anchor = { x: 100, y: 50 };
  const moved = snapToAxis(anchor, { x: 300, y: 53 }); // 约 0.86°
  assert.deepEqual(moved, { x: 300, y: 50 });
  // 反向拖（角度接近 ±180°）也要认成水平，否则"从右往左沿卡边"会吸附失败
  assert.deepEqual(snapToAxis(anchor, { x: 0, y: 47 }), { x: 0, y: 50 });
});

test('接近垂直的线吸附成垂直：只抹平 x，y 保留', () => {
  assert.deepEqual(snapToAxis({ x: 50, y: 0 }, { x: 52, y: 100 }), { x: 50, y: 100 });
  assert.deepEqual(snapToAxis({ x: 50, y: 100 }, { x: 48, y: 0 }), { x: 50, y: 0 });
});

test('超出吸附容差的斜线保持原样，不偷偷改用户的线', () => {
  const moving = { x: 100, y: 12 }; // 约 6.8° > 5°
  assert.deepEqual(snapToAxis({ x: 0, y: 0 }, moving), moving);
  // 容差可调：放宽到 8° 就该吸上
  assert.deepEqual(snapToAxis({ x: 0, y: 0 }, moving, 8), { x: 100, y: 0 });
});

test('零长度线段不做吸附（起点终点重合时 atan2 没有意义）', () => {
  const point = { x: 7, y: 9 };
  assert.deepEqual(snapToAxis(point, { ...point }), point);
  assert.equal(SNAP_TOLERANCE_DEG, 5);
});

test('点到线段距离：垂足在线内取垂距，在线外取到端点的距离', () => {
  const from = { x: 0, y: 0 };
  const to = { x: 100, y: 0 };
  assert.equal(distanceToSegment({ x: 50, y: 0 }, from, to), 0);
  assert.equal(distanceToSegment({ x: 50, y: 12 }, from, to), 12);
  // 线外（x>100）要算到端点 (100,0) 的距离，而不是到延长线的垂距
  assert.equal(distanceToSegment({ x: 130, y: 0 }, from, to), 30);
  assert.equal(distanceToSegment({ x: -30, y: 40 }, from, to), 50);
  // 退化线段（两点重合）退化成点距，不能除以 0
  assert.equal(distanceToSegment({ x: 3, y: 4 }, from, { ...from }), 5);
});

test('整线平移：两端同步位移，长度与方向不变', () => {
  const from = { x: 100, y: 100 };
  const to = { x: 300, y: 140 };
  const moved = translateSegment(from, to, 20, -30, 1000, 1000);
  assert.deepEqual(moved.from, { x: 120, y: 70 });
  assert.deepEqual(moved.to, { x: 320, y: 110 });
  assert.equal(lineLength(moved.from, moved.to), lineLength(from, to));
});

test('整线平移贴边即停：整条线一起被夹住，不被拉变形', () => {
  const from = { x: 100, y: 100 };
  const to = { x: 300, y: 140 };
  // 往左上顶到边界：整体只挪 -100 / -100，而不是把某一端单独夹到 0
  const topLeft = translateSegment(from, to, -500, -500, 1000, 1000);
  assert.deepEqual(topLeft.from, { x: 0, y: 0 });
  assert.deepEqual(topLeft.to, { x: 200, y: 40 });
  // 往右下顶到边界：整体停在 maxX=1000 / maxY=1000
  const bottomRight = translateSegment(from, to, 5000, 5000, 1000, 1000);
  assert.deepEqual(bottomRight.from, { x: 800, y: 960 });
  assert.deepEqual(bottomRight.to, { x: 1000, y: 1000 });
  // 端点顺序反过来（用户从右下往左上拖）也要用 min/max 夹，不能依赖 from/to 谁大：
  // 第一参数是 (300,140)，所以它被夹到 (200,40)，第二参数 (100,100) 被夹到 (0,0)
  const reversed = translateSegment(to, from, -500, -500, 1000, 1000);
  assert.deepEqual(reversed.from, { x: 200, y: 40 });
  assert.deepEqual(reversed.to, { x: 0, y: 0 });
});
test('clampScalar：夹进区间（放大镜贴边时用），上下界反了也不炸', () => {
  assert.equal(clampScalar(50, 0, 100), 50);
  assert.equal(clampScalar(-10, 0, 100), 0);
  assert.equal(clampScalar(999, 0, 100), 100);
  // 容器比放大镜还小时（max < min）取 min，至少不返回 NaN 或负数
  assert.equal(clampScalar(10, 20, 5), 20);
});
