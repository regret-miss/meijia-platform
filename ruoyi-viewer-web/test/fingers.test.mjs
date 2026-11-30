import assert from 'node:assert/strict';
import { test } from 'node:test';

import { LANDMARK_NAMES } from '../src/tryon/contract.ts';
import {
  DEFAULT_FINGER,
  FINGER_LABELS,
  FINGER_LANDMARKS,
  FINGERS,
  MAX_SEGMENT_FAILURES,
  fingerPoints,
  hasFingerLandmarks,
  nextFingerToSegment,
  segmentAttempt,
} from '../src/tryon/fingers.ts';

function blankHand() {
  return Object.fromEntries(LANDMARK_NAMES.map((name) => [name, { x: 0, y: 0, z: 0 }]));
}

test('五指齐全：每个手指都有标签与关键点映射，且映射名都是合法关键点', () => {
  assert.equal(FINGERS.length, 5);
  const valid = new Set(LANDMARK_NAMES);
  for (const finger of FINGERS) {
    assert.ok(FINGER_LABELS[finger], `${finger} 缺中文标签`);
    const names = FINGER_LANDMARKS[finger];
    for (const key of ['mcp', 'dip', 'tip']) {
      assert.ok(valid.has(names[key]), `${finger}.${key} 不是合法关键点：${names[key]}`);
    }
    // 三点必须互不相同（复制粘贴写错时就是这么错的）
    assert.equal(new Set([names.mcp, names.dip, names.tip]).size, 3, `${finger} 的三个关键点有重复`);
  }
});

test('拇指用 thumb_ip 当甲根（它没有独立的近端指间关节名）', () => {
  assert.equal(FINGER_LANDMARKS.THUMB.mcp, 'thumb_mcp');
  assert.equal(FINGER_LANDMARKS.THUMB.dip, 'thumb_ip');
  assert.equal(FINGER_LANDMARKS.THUMB.tip, 'thumb_tip');
});

test('fingerPoints 按下标取出三点，且各指取的是自己的关键点', () => {
  const keypoints = blankHand();
  keypoints.index_mcp = { x: 0.4, y: 0.7, z: 0 };
  keypoints.index_dip = { x: 0.4, y: 0.5, z: 0 };
  keypoints.index_tip = { x: 0.4, y: 0.4, z: 0 };
  keypoints.pinky_mcp = { x: 0.6, y: 0.7, z: 0 };
  keypoints.pinky_dip = { x: 0.6, y: 0.6, z: 0 };
  keypoints.pinky_tip = { x: 0.6, y: 0.55, z: 0 };

  const index = fingerPoints(keypoints, 'INDEX');
  assert.equal(index.mcp.y, 0.7);
  assert.equal(index.tip.y, 0.4);
  const pinky = fingerPoints(keypoints, 'LITTLE');
  assert.equal(pinky.mcp.x, 0.6);
  assert.equal(pinky.tip.y, 0.55);
});

test('nextFingerToSegment：先依次填满五指，再取最久没测的那根', () => {
  // 空表：按 order 依次给
  assert.equal(nextFingerToSegment({}), 'THUMB');
  assert.equal(nextFingerToSegment({ THUMB: 100 }), 'INDEX');
  assert.equal(nextFingerToSegment({ THUMB: 100, INDEX: 200 }), 'MIDDLE');
  assert.equal(
    nextFingerToSegment({ THUMB: 100, INDEX: 200, MIDDLE: 300, RING: 400 }),
    'LITTLE',
  );
  // 全测过：取最旧的
  const all = { THUMB: 100, INDEX: 500, MIDDLE: 300, RING: 400, LITTLE: 200 };
  assert.equal(nextFingerToSegment(all), 'THUMB');
  assert.equal(nextFingerToSegment({ ...all, THUMB: 900 }), 'LITTLE');
});

test('nextFingerToSegment：从头开始填时不会反复测同一根（这就是"轮转"的实质）', () => {
  const marked = {};
  const visited = [];
  let clock = 0;
  for (let step = 0; step < 10; step += 1) {
    const finger = nextFingerToSegment(marked);
    visited.push(finger);
    clock += 10;
    marked[finger] = clock;
  }
  // 前五步必须把五指各测一次（不重不漏）
  assert.deepEqual([...new Set(visited.slice(0, 5))].length, 5, `前五步应覆盖五指：${visited.join(',')}`);
  // 之后每根手指都在按顺序被刷新，不会有人被饿死
  const later = new Set(visited.slice(5));
  assert.equal(later.size, 5, `后续轮转应覆盖五指：${visited.slice(5).join(',')}`);
  // 同一根手指不会连续被选两次（连续两次说明时间戳没被正确记录）
  for (let i = 1; i < visited.length; i += 1) {
    assert.notEqual(visited[i], visited[i - 1], `第 ${i} 步重复选了 ${visited[i]}`);
  }
});

test('nextFingerToSegment：时间戳打平时取 order 靠前的（结果稳定可测）', () => {
  const tie = { THUMB: 500, INDEX: 500, MIDDLE: 500, RING: 500, LITTLE: 500 };
  assert.equal(nextFingerToSegment(tie), 'THUMB');
});

test('nextFingerToSegment：支持自定义顺序（子集轮转）', () => {
  // 只给食指与无名指做增强时，不该轮到别的指
  const order = ['INDEX', 'RING'];
  assert.equal(nextFingerToSegment({}, order), 'INDEX');
  assert.equal(nextFingerToSegment({ INDEX: 100 }, order), 'RING');
  assert.equal(nextFingerToSegment({ INDEX: 100, RING: 200 }, order), 'INDEX');
});

test('hasFingerLandmarks：缺关键点或缺坐标时判为不可用（不该对没点的指头跑分割）', () => {
  const keypoints = blankHand();
  assert.equal(hasFingerLandmarks(keypoints, 'INDEX'), true, '全 0 坐标也是合法坐标');
  delete keypoints.index_tip;
  assert.equal(hasFingerLandmarks(keypoints, 'INDEX'), false);
  keypoints.index_tip = { x: Number.NaN, y: 0.5, z: 0 };
  assert.equal(hasFingerLandmarks(keypoints, 'INDEX'), false);
  // 别的指头不受影响
  assert.equal(hasFingerLandmarks(keypoints, 'MIDDLE'), true);
});

test('DEFAULT_FINGER 是食指（渲染甲片一直跟的那根）', () => {
  assert.equal(DEFAULT_FINGER, 'INDEX');
});

test('segmentAttempt：连败到上限才判过期，中间不清（单帧抖动要能容忍）', () => {
  let state = { failures: 0, expired: false };
  for (let attempt = 1; attempt < MAX_SEGMENT_FAILURES; attempt += 1) {
    state = segmentAttempt(state.failures, false);
    assert.equal(state.failures, attempt, `第 ${attempt} 次失败应当只记数`);
    assert.equal(state.expired, false, `第 ${attempt} 次失败不该判过期`);
  }
  state = segmentAttempt(state.failures, false);
  assert.equal(state.failures, MAX_SEGMENT_FAILURES);
  assert.equal(state.expired, true, `第 ${MAX_SEGMENT_FAILURES} 次失败应当判过期`);
  // 过期之后继续失败只累加，不再改变判定（页面据此重复作废是幂等的）
  const more = segmentAttempt(state.failures, false);
  assert.equal(more.expired, true);
});

test('segmentAttempt：一次成功就清零（挡住的手指回来时立刻恢复出数）', () => {
  assert.deepEqual(segmentAttempt(2, true), { failures: 0, expired: false });
  assert.deepEqual(segmentAttempt(MAX_SEGMENT_FAILURES + 5, true), { failures: 0, expired: false });
  // 失败→成功→失败：计数从 0 重新开始，不会攒够就误判过期
  const first = segmentAttempt(0, false);
  const recovered = segmentAttempt(first.failures, true);
  assert.equal(recovered.failures, 0);
  assert.equal(segmentAttempt(recovered.failures, false).expired, false);
});

test('segmentAttempt：阈值可传（便于按档位调），limit=1 时一次失败即过期', () => {
  assert.deepEqual(segmentAttempt(0, false, 1), { failures: 1, expired: true });
  assert.deepEqual(segmentAttempt(0, false, 2), { failures: 1, expired: false });
  assert.deepEqual(segmentAttempt(1, false, 2), { failures: 2, expired: true });
  assert.equal(segmentAttempt(1, false, 1).expired, true);
});
