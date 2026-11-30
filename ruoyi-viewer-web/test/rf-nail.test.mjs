import assert from 'node:assert/strict';
import { test } from 'node:test';
import { decodeRfNails, rfInput } from '../src/tryon/rfNailDecode.ts';
import { associateNail, propagateRfPose } from '../src/tryon/nailAssociation.ts';
import { LANDMARK_NAMES } from '../src/tryon/contract.ts';
import { FINGERS, FINGER_LANDMARKS } from '../src/tryon/fingers.ts';

test('RF输入严格RGB/NCHW，前景sigmoid单通道，不使用softmax或NMS', () => {
  const rgba = new Uint8ClampedArray(312 * 312 * 4);
  rgba.set([255, 128, 0, 255]);
  const input = rfInput(rgba);
  assert.ok(Math.abs(input[0] - (1 - .485) / .229) < 1e-6);
  assert.ok(Math.abs(input[312 ** 2] - (128 / 255 - .456) / .224) < 1e-6);
  assert.ok(Math.abs(input[2 * 312 ** 2] - (-.406) / .225) < 1e-6);
  const boxes = new Float32Array(400), labels = new Float32Array(200).fill(-10), masks = new Float32Array(100 * 78 * 78).fill(-10);
  for (let q = 0; q < 3; q++) {
    boxes.set([.5, .5, .25, .25], q * 4);
    masks.fill(10, q * 78 * 78, (q + 1) * 78 * 78);
  }
  labels.set([0, 100, 0, -100, -2, -100]);
  const nails = decodeRfNails(boxes, labels, masks, { width: 640, height: 480 });
  assert.equal(nails.length, 2, '相同框不做NMS，低前景分query不能因另一通道而被接受');
  assert.deepEqual(nails[0].crop, { x: 240, y: 180, width: 160, height: 120 });
  assert.equal(nails[0].mask.every(Boolean), true);
  assert.throws(() => decodeRfNails(boxes, labels.subarray(1), masks, { width: 640, height: 480 }), /契约/);
});

const frame = { width: 640, height: 480 };
function points() {
  const points = Object.fromEntries(LANDMARK_NAMES.map(name => [name, { x: .5, y: .5, z: 0 }]));
  FINGERS.forEach((f, i) => {
    const names = FINGER_LANDMARKS[f], x = .1 + i * .18;
    points[names.mcp] = { x, y: .7, z: 0 };
    points[names.pip] = { x, y: .5, z: 0 };
    points[names.dip] = { x, y: .4, z: 0 };
    points[names.tip] = { x, y: .3, z: 0 };
  });
  points.wrist = { x: .46, y: .9, z: 0 };
  return points;
}
function nail(x, query = 0) {
  const mask = new Uint8Array(256 ** 2);
  for (let y = 30; y < 226; y++) for (let x = 50; x < 206; x++) mask[y * 256 + x] = 1;
  return { query, score: .95, mask, size: 256, crop: { x: x * 640 - 12, y: 145, width: 24, height: 32 } };
}

test('RF不凑五指：目标被挡只剩邻甲时隐藏，多目标归属有歧义也隐藏', () => {
  const p = points(), index = nail(.28), middle = nail(.46, 1);
  assert.equal(associateNail([index, middle], p, frame).nail.query, 0);
  assert.equal(associateNail([middle], p, frame).nail, undefined);
  assert.match(associateNail([index, { ...index, query: 2 }], p, frame).reason, /不明确/);
  const chosen = associateNail([index], p, frame);
  const anchor = { ...chosen, points: p, frame, capturedAt: 0 };
  assert.equal(associateNail([index, middle], p, frame, anchor).nail.query, 0);
  assert.equal(associateNail([nail(.28 + .06)], p, frame, anchor).nail, undefined, '不相交的同指新域不能替换旧目标');
});

test('弯指远节投影骤短不缩放甲面，取景改变作废旧RF锚点', () => {
  const p = points(), chosen = associateNail([nail(.28)], p, frame);
  const anchor = { ...chosen, points: p, frame, capturedAt: 0 };
  const next = structuredClone(p);
  next.index_dip.y = next.index_tip.y + .001;
  const propagated = propagateRfPose(anchor, next, frame);
  assert.equal(propagated.length, anchor.pose.length);
  assert.equal(propagated.width, anchor.pose.width);
  assert.equal(propagateRfPose(anchor, next, { width: 1280, height: 960 }), null);
  next.index_dip = { ...next.index_tip };
  assert.equal(propagateRfPose(anchor, next, frame), null);
});

test('掌长退化或漏点不产生巨片，其他手指漏点不抛异常', () => {
  const p = points(), chosen = associateNail([nail(.28)], p, frame);
  const anchor = { ...chosen, points: structuredClone(p), frame, capturedAt: 0 };
  anchor.points.middle_mcp.y = anchor.points.wrist.y - 1e-9;
  anchor.points.middle_mcp.x = anchor.points.wrist.x;
  assert.equal(propagateRfPose(anchor, p, frame), null, '沿用掌长可信比例拒绝巨片');
  delete p.middle_tip;
  assert.equal(associateNail([nail(.28)], p, frame).nail.query, 0);
  delete p.wrist;
  assert.equal(propagateRfPose({ ...chosen, points: points(), frame, capturedAt: 0 }, p, frame), null);
});
