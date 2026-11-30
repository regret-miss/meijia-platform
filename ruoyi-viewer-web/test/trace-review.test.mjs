import assert from 'node:assert/strict';
import { test } from 'node:test';
import { normalizeTraceReview } from '../src/tryon/traceReview.ts';

test('逐帧审查只接受固定标签并清理备注', () => {
  assert.deepEqual(normalizeTraceReview('correct', '  轮廓清楚  '), { label: 'correct', note: '轮廓清楚' });
  assert.deepEqual(normalizeTraceReview('unexpected', null), { label: 'unknown', note: '' });
});

test('逐帧备注限制长度，避免把追踪报告写成无限输入', () => {
  const review = normalizeTraceReview('false-positive', 'x'.repeat(600));
  assert.equal(review.note.length, 500);
});
