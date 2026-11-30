import assert from 'node:assert/strict';
import { test } from 'node:test';
import { RfPositionSmoother } from '../src/tryon/rfPosition.ts';
import { propagateRfPose } from '../src/tryon/nailAssociation.ts';
import { LANDMARK_NAMES } from '../src/tryon/contract.ts';

function fixture(frame = { width: 720, height: 960 }) {
  const points = Object.fromEntries(LANDMARK_NAMES.map(name => [name, { x: .4, y: .5, z: 0 }]));
  points.wrist = { x: .5, y: .85, z: 0 };
  points.middle_mcp = { x: .5, y: .6, z: 0 };
  points.index_dip = { x: .4, y: .45, z: 0 };
  points.index_tip = { x: .4, y: .3, z: 0 };
  const pose = { x: .41, y: .34, angle: -Math.PI/2, length: .08, width: .035 };
  return { points, pose, frame, capturedAt: 0 };
}
function close(a, b) {
  assert.ok(Math.abs(a.x-b.x) < 1e-12, `${a.x} != ${b.x}`);
  assert.ok(Math.abs(a.y-b.y) < 1e-12, `${a.y} != ${b.y}`);
}
function move(points, frame, angle, scale, dx, dy) {
  return Object.fromEntries(Object.entries(points).map(([name, point]) => {
    const x = point.x*frame.width, y = point.y*frame.height;
    return [name, { x: (scale*(x*Math.cos(angle)-y*Math.sin(angle))+dx)/frame.width, y: (scale*(x*Math.sin(angle)+y*Math.cos(angle))+dy)/frame.height, z: point.z }];
  }));
}

test('局部偏移恒定时，逐帧平移、转向、掌长缩放直接跟随，包括重新定位的锚点', () => {
  const initial = fixture(), filter = new RfPositionSmoother();
  close(filter.position(initial, initial.points, initial.frame, 0), initial.pose);
  for (let i = 1; i <= 18; i++) {
    const points = move(initial.points, initial.frame, i*.025, 1+i*.02, i*9, -i*3);
    const pose = propagateRfPose(initial, points, initial.frame);
    close(filter.position(initial, points, initial.frame, i*33), pose);
    const updated = { ...initial, points, pose, capturedAt: i*33 };
    close(filter.position(updated, points, initial.frame, i*33), pose);
  }
});

test('静止手部的新RF位置噪声仍被滤波，未直接禁用平滑', () => {
  const anchor = fixture(), filter = new RfPositionSmoother();
  const first = filter.position(anchor, anchor.points, anchor.frame, 0);
  const noisy = { ...anchor, pose: { ...anchor.pose, x: anchor.pose.x+8/anchor.frame.width }, capturedAt: 33 };
  const result = filter.position(noisy, anchor.points, anchor.frame, 33);
  assert.ok(result.x > first.x && result.x < noisy.pose.x);
  const next = filter.position(noisy, anchor.points, anchor.frame, 66);
  assert.ok(next.x > result.x && next.x < noisy.pose.x);
});

test('同一追踪帧回调/重画不重复推进滤波，新的观测留给下一帧', () => {
  const anchor = fixture(), a = new RfPositionSmoother(), b = new RfPositionSmoother();
  const updated = { ...anchor, pose: { ...anchor.pose, x: anchor.pose.x+8/anchor.frame.width }, capturedAt: 33 };
  const newer = { ...updated, pose: { ...updated.pose, x: updated.pose.x+4/anchor.frame.width } };
  for (const filter of [a, b]) { filter.position(anchor, anchor.points, anchor.frame, 0); filter.position(updated, anchor.points, anchor.frame, 33); }
  const once = a.position(updated, anchor.points, anchor.frame, 33);
  close(a.position(newer, anchor.points, anchor.frame, 33), once);
  close(a.position(newer, anchor.points, anchor.frame, 66), b.position(newer, anchor.points, anchor.frame, 66));
});

test('像素单位而非归一化数值：相同8px扰动在不同分辨率下有相同滤波步长', () => {
  const results = [];
  for (const frame of [{ width: 720, height: 960 }, { width: 1440, height: 1920 }]) {
    const anchor = fixture(frame), filter = new RfPositionSmoother();
    const first = filter.position(anchor, anchor.points, frame, 0);
    const noisy = { ...anchor, pose: { ...anchor.pose, x: anchor.pose.x+8/frame.width }, capturedAt: 33 };
    results.push((filter.position(noisy, anchor.points, frame, 33).x-first.x)*frame.width);
  }
  assert.ok(Math.abs(results[0]-results[1]) < 1e-10);
});

for (const invalidation of ['scale', 'missing', 'dimensions', 'time']) test(`无效${invalidation}隐藏并清局部历史，重获不拉回旧偏移`, () => {
  const anchor = fixture(), filter = new RfPositionSmoother();
  filter.position(anchor, anchor.points, anchor.frame, 33);
  const current = structuredClone(anchor.points);
  let frame = anchor.frame, time = 66;
  if (invalidation === 'scale') current.middle_mcp.y = current.wrist.y-1;
  if (invalidation === 'missing') delete current.index_tip;
  if (invalidation === 'dimensions') frame = { width: 1280, height: 720 };
  if (invalidation === 'time') time = 0;
  assert.equal(filter.position(anchor, current, frame, time), null);
  const reacquired = { ...anchor, pose: { ...anchor.pose, x: .45 }, capturedAt: 100 };
  close(filter.position(reacquired, anchor.points, anchor.frame, 100), reacquired.pose);
});

test('会话重置与有效新分辨率均重建参考尺度，不沿用上个会话偏移', () => {
  const anchor = fixture(), filter = new RfPositionSmoother();
  filter.position(anchor, anchor.points, anchor.frame, 0);
  filter.reset();
  const next = { ...fixture({ width: 960, height: 720 }), pose: { ...anchor.pose, x: .6 }, capturedAt: 33 };
  close(filter.position(next, next.points, next.frame, 33), next.pose);
  const other = { ...fixture({ width: 1280, height: 960 }), pose: { ...anchor.pose, x: .3 }, capturedAt: 66 };
  close(filter.position(other, other.points, other.frame, 66), other.pose);
});
