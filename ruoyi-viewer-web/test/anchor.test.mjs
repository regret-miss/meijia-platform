import assert from 'node:assert/strict';
import { test } from 'node:test';

import { indexAnchor, toVideoPixels } from '../src/tryon/anchor.ts';
import { LANDMARK_NAMES } from '../src/tryon/contract.ts';

/** 用给定的 index_mcp / index_tip 造一只手的 21 点，其余点填原点。 */
function handWith(mcp, tip) {
  const keypoints = Object.fromEntries(
    LANDMARK_NAMES.map((name) => [name, { x: 0, y: 0, z: 0 }]),
  );
  keypoints.index_mcp = { ...mcp, z: 0 };
  keypoints.index_tip = { ...tip, z: 0 };
  return keypoints;
}

test('indexAnchor 取指尖为锚点，朝向取自 mcp→tip 连线', () => {
  const anchor = indexAnchor(
    handWith({ x: 0.4, y: 0.5 }, { x: 0.4, y: 0.3 }),
  );
  assert.equal(anchor.x, 0.4);
  assert.equal(anchor.y, 0.3);
  assert.equal(anchor.fingerLength, 0.2);
  assert.ok(Math.abs(anchor.angle - -Math.PI / 2) < 1e-9);
});

test('indexAnchor 手指横放时朝向为 0', () => {
  const anchor = indexAnchor(
    handWith({ x: 0.2, y: 0.5 }, { x: 0.5, y: 0.5 }),
  );
  assert.equal(anchor.angle, 0);
  assert.ok(Math.abs(anchor.fingerLength - 0.3) < 1e-9);
});

test('toVideoPixels 按分辨率换算归一化坐标', () => {
  const anchor = indexAnchor(
    handWith({ x: 0.4, y: 0.5 }, { x: 0.4, y: 0.3 }),
  );
  assert.deepEqual(toVideoPixels(anchor, 1280, 720), { x: 512, y: 216 });
});

test('indexAnchor 指节退化（两点重合）时 fingerLength 为 0，不产生 NaN', () => {
  const degenerate = indexAnchor(
    handWith({ x: 0.5, y: 0.5 }, { x: 0.5, y: 0.5 }),
  );
  assert.equal(degenerate.fingerLength, 0);
  assert.ok(Number.isFinite(degenerate.angle));
});
