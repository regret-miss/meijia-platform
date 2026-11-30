import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  calibrate,
  MAX_KNOWN_MM,
  MIN_CALIBRATION_PX,
  mmFromPixels,
  nailSizeMm,
  normalizedFromVideo,
  overlayToVideo,
  pixelsPerMmAt,
  SPAN_RATIO_MAX,
  SPAN_RATIO_MIN,
  spanPx,
  stabilityHint,
  stabilityOf,
  videoToOverlay,
} from '../src/tryon/arMeasure.ts';

const FRAME = { width: 720, height: 1280 };

test('spanPx：按视频像素算，不能直接用归一化坐标（x/y 各除以不同的边长）', () => {
  // 归一化上 dx=dy=0.1，但 720×1280 的画面里横向 72px、纵向 128px，真实距离不是 0.1*√2
  const distance = spanPx({ x: 0.4, y: 0.4 }, { x: 0.5, y: 0.5 }, 720, 1280);
  assert.equal(Math.round(distance), Math.round(Math.hypot(72, 128)));
  // 帧尺寸没拿到（视频还没就绪）时返回 0，而不是 NaN
  assert.equal(spanPx({ x: 0, y: 0 }, { x: 1, y: 1 }, 0, 0), 0);
});

test('calibrate：线段够长、长度合法才产出校准', () => {
  // 银行卡长边 85.6mm 对应 856px → 10 px/mm
  const calibration = calibrate({ x: 0, y: 0 }, { x: 0.5, y: 0 }, 85.6, 200, 720, 1280);
  // 0.5 * 720 = 360px / 85.6 = 4.2056 px/mm
  assert.ok(calibration);
  assert.equal(Math.round(calibration.pixelsPerMm * 1000) / 1000, 4.206);
  assert.equal(calibration.referenceSpanPx, 200);
  assert.equal(calibration.knownMm, 85.6);
});

test('calibrate：线段太短 / 长度非法 / 跨度为 0 都拒绝', () => {
  const short = calibrate({ x: 0, y: 0 }, { x: 0.01, y: 0 }, 85.6, 200, 720, 1280);
  assert.equal(short, null, `${0.01 * 720}px 低于下限 ${MIN_CALIBRATION_PX}px`);
  assert.equal(calibrate({ x: 0, y: 0 }, { x: 0.5, y: 0 }, 0.5, 200, 720, 1280), null);
  assert.equal(calibrate({ x: 0, y: 0 }, { x: 0.5, y: 0 }, MAX_KNOWN_MM + 1, 200, 720, 1280), null);
  assert.equal(calibrate({ x: 0, y: 0 }, { x: 0.5, y: 0 }, 85.6, 0, 720, 1280), null);
});

test('pixelsPerMmAt：按掌长比例延续校准（手靠近镜头 → 每毫米占更多像素）', () => {
  const calibration = { pixelsPerMm: 5, referenceSpanPx: 200, knownMm: 85.6 };
  // 手没动
  assert.equal(pixelsPerMmAt(calibration, 200), 5);
  // 手靠近一倍：掌长 400px → 每毫米的像素数也翻倍
  assert.equal(pixelsPerMmAt(calibration, 400), 10);
  // 手远离：掌长 150px → 3.75 px/mm
  assert.equal(pixelsPerMmAt(calibration, 150), 3.75);
});

test('pixelsPerMmAt：比例越界时返回 null（这一刻不该出数，而不是给个看起来正常的错数）', () => {
  const calibration = { pixelsPerMm: 5, referenceSpanPx: 200, knownMm: 85.6 };
  assert.equal(pixelsPerMmAt(calibration, 200 * SPAN_RATIO_MAX + 1), null);
  assert.equal(pixelsPerMmAt(calibration, 200 * SPAN_RATIO_MIN - 1), null);
  // 边界值本身仍可用
  assert.equal(pixelsPerMmAt(calibration, 200 * SPAN_RATIO_MAX), 10);
  // 跨度为 0（关键点丢了）不能算出 Infinity
  assert.equal(pixelsPerMmAt(calibration, 0), null);
  assert.equal(pixelsPerMmAt({ pixelsPerMm: 5, referenceSpanPx: 0, knownMm: 85.6 }, 200), null);
});

test('mmFromPixels：未标定时给 null（界面显示 —，而不是 0 或假数）', () => {
  assert.equal(mmFromPixels(100, 10), 10);
  assert.equal(mmFromPixels(100, null), null);
  assert.equal(mmFromPixels(100, 0), null);
  assert.equal(mmFromPixels(Number.NaN, 10), null);
});

test('nailSizeMm：长归一化到帧宽、宽归一化到帧高（maskPose 的口径，别搞反）', () => {
  // 720×1280，10 px/mm；maskPose 里 length 除以帧宽、width 除以帧高
  const size = nailSizeMm({ width: 0.08, length: 0.1 }, FRAME, 10);
  assert.equal(size.lengthMm, (0.1 * 720) / 10);
  assert.equal(size.widthMm, (0.08 * 1280) / 10);
  // 未标定 → 两个都是 null
  assert.deepEqual(nailSizeMm({ width: 0.08, length: 0.1 }, FRAME, null), {
    widthMm: null,
    lengthMm: null,
  });
});

test('overlayToVideo：画布内坐标线性满铺到视频像素', () => {
  const video = overlayToVideo({ x: 180, y: 640 }, { width: 360, height: 1280 }, FRAME, false);
  assert.deepEqual(video, { x: 360, y: 640 });
  // 画布还没布局时返回 null（不能让 0 当分母）
  assert.equal(overlayToVideo({ x: 1, y: 1 }, { width: 0, height: 0 }, FRAME, false), null);
});

test('normalizedFromVideo：像素点换算成归一化点（calibrate 的口径）', () => {
  assert.deepEqual(normalizedFromVideo({ x: 360, y: 640 }, FRAME), { x: 0.5, y: 0.5 });
  // 帧尺寸没拿到时给 0 而不是 NaN/Infinity
  assert.deepEqual(normalizedFromVideo({ x: 360, y: 640 }, { width: 0, height: 0 }), { x: 0, y: 0 });
});

test('点选标定：像素点必须先归一化，否则 spanPx 会再乘一次帧尺寸', () => {
  // 参照物在视频里横跨 140px（720 宽的帧），已知 85.6mm → 1.6355 px/mm
  const a = { x: 220, y: 470 };
  const b = { x: 360, y: 470 };
  const right = calibrate(
    normalizedFromVideo(a, FRAME),
    normalizedFromVideo(b, FRAME),
    85.6,
    200,
    FRAME.width,
    FRAME.height,
  );
  assert.ok(right);
  assert.equal(Math.round(right.pixelsPerMm * 10000) / 10000, Math.round((140 / 85.6) * 10000) / 10000);

  // 把像素点直接喂进去（曾经的写法）：140 × 720 = 100800px，pixelsPerMm 大了 720 倍，
  // 甲宽会算成 0.04mm 这种明显不可能的数
  const wrong = calibrate(a, b, 85.6, 200, FRAME.width, FRAME.height);
  assert.ok(wrong);
  assert.ok(
    wrong.pixelsPerMm > right.pixelsPerMm * 100,
    `像素点当归一化点用应当放大 720 倍：${wrong.pixelsPerMm} vs ${right.pixelsPerMm}`,
  );
});

test('overlayToVideo：镜像时 x 翻过来（不翻会把标记画到手外面的另一侧）', () => {
  const mirrored = overlayToVideo({ x: 180, y: 640 }, { width: 360, height: 1280 }, FRAME, true);
  assert.deepEqual(mirrored, { x: 720 - 360, y: 640 });
  // y 不受镜像影响
  assert.equal(mirrored.y, 640);
});

test('videoToOverlay 是 overlayToVideo 的逆：正反两次要回到原点', () => {
  const size = { width: 360, height: 1280 };
  for (const mirrored of [false, true]) {
    for (const point of [
      { x: 0, y: 0 },
      { x: 123, y: 456 },
      { x: 359, y: 1279 },
    ]) {
      const video = overlayToVideo(point, size, FRAME, mirrored);
      const back = videoToOverlay(video, size, FRAME, mirrored);
      assert.ok(Math.abs(back.x - point.x) < 1e-6, `x 未还原：${back.x} vs ${point.x}`);
      assert.ok(Math.abs(back.y - point.y) < 1e-6, `y 未还原：${back.y} vs ${point.y}`);
    }
  }
  // 画布还没布局时返回 null
  assert.equal(videoToOverlay({ x: 1, y: 1 }, { width: 0, height: 0 }, FRAME, false), null);
});

/**
 * 两个方向对镜像的处理是**不对称**的，这条测试把不对称本身钉住：
 * - 点选（屏幕坐标 → 视频像素）要镜像：屏幕上的位置 s 对应视频像素 V(1−s/W)；
 * - 绘制（视频像素 → 画布位图）不要镜像：位图列 b 会被 CSS 显示在屏幕 W−b，
 *   所以要让标记落在 s 处，位图列应当是 (v/V)·W，与镜像无关。
 *
 * 这一条是页面里真出现过的 bug：两处都传了 mirrored=true，等于翻了两次，
 * 标记画到手指的另一侧。round-trip 测试抓不到它——那测的是两个纯函数互相自洽，
 * 而 CSS transform 是第三个参与者。
 */
test('镜像方向的不对称：点选要镜像、绘制不要（CSS 已经翻过）', () => {
  const size = { width: 360, height: 1280 };
  const screenLocal = 90; // 手指按在画布左起 90px 处

  // 点选：屏幕 → 视频。0.25 屏宽处按下的视频像素是 720×(1−0.25)=540
  const video = overlayToVideo({ x: screenLocal, y: 100 }, size, FRAME, true);
  assert.equal(video.x, 540);

  // 绘制：视频 → 位图（不镜像）。视频像素 540 对应位图列 (540/720)×360=270，
  // 而位图列 270 会被 CSS 显示在屏幕 360−270=90 —— 正是手指处
  const bitmap = videoToOverlay({ x: 540, y: 100 }, size, FRAME, false);
  assert.equal(bitmap.x, 270);
  assert.equal(size.width - bitmap.x, screenLocal, '位图列经 CSS 镜像后应落在手指处');

  // 反面：若绘制时也镜像，位图列变成 90 → 显示在屏幕 270，标记跑到手指对面
  const doubleMirrored = videoToOverlay({ x: 540, y: 100 }, size, FRAME, true);
  assert.equal(doubleMirrored.x, size.width - bitmap.x);
  assert.equal(size.width - doubleMirrored.x, 270, '双重翻转会把标记画到 270 而不是 90');
});

test('stabilityOf：样本不够或抖动大都不算稳', () => {
  const few = stabilityOf([12.3, 12.31]);
  assert.equal(few.stable, false, '只有 2 个样本，不该判稳');
  assert.equal(few.samples, 2);

  const steady = stabilityOf([12.3, 12.31, 12.29, 12.3, 12.32, 12.3]);
  assert.equal(steady.stable, true);
  assert.equal(steady.spreadMm, 0.03);

  const jumpy = stabilityOf([12.3, 12.9, 12.4, 12.8, 12.5, 13.1]);
  assert.equal(jumpy.stable, false);
  assert.equal(jumpy.spreadMm, 0.8);

  // 非法值被丢掉，不参与极差
  const withNaN = stabilityOf([12.3, Number.NaN, 12.3, 12.3, 12.3, 12.3]);
  assert.equal(withNaN.stable, true);
});

test('stabilityOf：只取最近 window 个样本（旧读数不该拖累当前判断）', () => {
  const history = [1, 1, 1, 1, 1, 12.3, 12.3, 12.3, 12.3, 12.3];
  const recent = stabilityOf(history, { window: 5 });
  assert.equal(recent.samples, 5);
  assert.equal(recent.spreadMm, 0);
  assert.equal(recent.stable, true);
});

test('stabilityHint：没标定 / 读数太少 / 还在跳 / 已稳定各有话说', () => {
  const none = stabilityOf([]);
  assert.match(stabilityHint(none, false), /标定/);
  assert.match(stabilityHint(none, true), /正在读数/);
  const jumpy = stabilityOf([12.3, 12.9, 12.4, 12.8, 12.5, 13.1]);
  assert.match(stabilityHint(jumpy, true), /再稳一下/);
  const steady = stabilityOf([12.3, 12.31, 12.29, 12.3, 12.32, 12.3]);
  assert.match(stabilityHint(steady, true), /稳定/);
});
