import assert from 'node:assert/strict';
import { test } from 'node:test';
import { Matrix4, Vector3 } from 'three';
import { placementFromMask, nailScreenMatrix } from '../src/tryon/nailPlacement.ts';
import { localOffset, propagateMaskPose, maskPose } from '../src/tryon/maskPose.ts';
import { nailSizeMm } from '../src/tryon/arMeasure.ts';

const close = (a, b) => assert.ok(Math.abs(a - b) < 1e-8, `${a} != ${b}`);
const frame = { width: 720, height: 960 };
const pose = { x: .45, y: .3, angle: -Math.PI / 4, length: 180 / 720, width: 60 / 960, coverage: .4, pixels: 300 };

test('非方形 L2 裁框先还原视频像素，再求 mask 长轴', () => {
  const mask = new Uint8Array(64 * 64);
  for (let y = 8; y < 56; y++) for (let x = 8; x < 56; x++) if (Math.abs(x - y) < 2) mask[y * 64 + x] = 1;
  const p = maskPose(mask, 64, { x: 0, y: 0, width: 128, height: 256 }, 720, 960);
  assert.ok(Math.abs(p.angle - Math.atan2(2, 1)) < .003);
});

for (const angle of [-Math.PI / 2, -Math.PI / 4, 0, Math.PI / 4]) {
  test(`非方形视频投影保持甲面角度、宽长与正交关系 ${angle}`, () => {
    const p = placementFromMask({ ...pose, angle }, null, frame, 3);
    const matrix = new Matrix4().fromArray(nailScreenMatrix(p, frame));
    const pixel = (x, y) => {
      const v = new Vector3(x, y, 0).applyMatrix4(matrix);
      return { x: v.x * frame.width, y: (1 - v.y) * frame.height };
    };
    const c = pixel(0, 0), w = pixel(1, 0), l = pixel(0, 3);
    const wx = w.x - c.x, wy = w.y - c.y, lx = l.x - c.x, ly = l.y - c.y;
    close(Math.hypot(wx, wy), 60);
    close(Math.hypot(lx, ly), 180);
    close(wx * lx + wy * ly, 0);
    close(Math.atan2(ly, lx), angle);
    close(c.x, pose.x * 720); close(c.y, pose.y * 960);
  });
}

test('平滑角度不改变 mask 给出的像素宽长', () => {
  const p = placementFromMask(pose, null, frame, 3);
  const m = new Matrix4().fromArray(nailScreenMatrix(p, frame, -.1));
  const v = new Vector3(1, 0, 0).applyMatrix4(m).sub(new Vector3(0, 0, 0).applyMatrix4(m));
  close(Math.hypot(v.x * 720, v.y * 960), 60);
});

test('分割间隔帧的90度旋转及两倍距离传播位置、朝向和尺度', () => {
  const original = { ...pose, x: 340 / 720, y: 300 / 960, angle: 0 };
  const tip = { x: 360 / 720, y: 300 / 960 }, mcp = { x: 260 / 720, y: 300 / 960 };
  const offset = localOffset(original, tip, mcp, frame);
  const nextTip = { x: 400 / 720, y: 500 / 960 }, nextMcp = { x: 400 / 720, y: 300 / 960 };
  const next = propagateMaskPose(original, offset, nextTip, nextMcp, frame);
  close(next.x * 720, 400); close(next.y * 960, 460);
  close(next.angle, Math.PI / 2);
  close(next.length, original.length * 2); close(next.width, original.width * 2);
  assert.deepEqual(original, { ...pose, x: 340 / 720, y: 300 / 960, angle: 0 });
});

test('视觉范围在非方形帧按相同尺度传播，实际矩阵覆盖新范围，毫米仍只使用原宽长', () => {
  const original = { ...pose, x: 340 / 720, y: 300 / 960, angle: 0, renderLength: 220 / 720, renderWidth: 80 / 960 };
  const tip = { x: 360 / 720, y: 300 / 960 }, dip = { x: 260 / 720, y: 300 / 960 };
  const offset = localOffset(original, tip, dip, frame);
  const next = propagateMaskPose(original, offset, { x: 400 / 720, y: 500 / 960 }, { x: 400 / 720, y: 300 / 960 }, frame);
  close(next.renderLength, original.renderLength * 2);
  close(next.renderWidth, original.renderWidth * 2);
  const placement = placementFromMask(next, null, frame, 1.7);
  const matrix = new Matrix4().fromArray(nailScreenMatrix(placement, frame, -.1));
  const center = new Vector3(0, 0, 0).applyMatrix4(matrix);
  const w = new Vector3(1, 0, 0).applyMatrix4(matrix).sub(center);
  const l = new Vector3(0, 1.7, 0).applyMatrix4(matrix).sub(center);
  close(Math.hypot(w.x * 720, w.y * 960), 160);
  close(Math.hypot(l.x * 720, l.y * 960), 440);
  close(w.x * l.x * 720 * 720 + w.y * l.y * 960 * 960, 0);
  close(center.x, next.x); close(1 - center.y, next.y);
  const measured = nailSizeMm(next, frame, 10);
  close(measured.lengthMm, 36); close(measured.widthMm, 12);
  assert.deepEqual(nailSizeMm(next, frame, 10), nailSizeMm({ width: next.width, length: next.length }, frame, 10));
  assert.deepEqual(original, { ...pose, x: 340 / 720, y: 300 / 960, angle: 0, renderLength: 220 / 720, renderWidth: 80 / 960 });
});
