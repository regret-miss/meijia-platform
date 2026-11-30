import assert from 'node:assert/strict';
import { test } from 'node:test';
import { compareTraceReviewThreshold, summarizeTraceReviews } from '../src/tryon/traceReviewMetrics.ts';

const records = [
  { coverage: .1, center: { x: 10, y: 10 }, targetCenter: { x: 12, y: 10 }, review: { label: 'correct' } },
  { coverage: .1, center: { x: 50, y: 10 }, targetCenter: { x: 12, y: 10 }, review: { label: 'false-positive' } },
  { coverage: .001, center: { x: 12, y: 10 }, targetCenter: { x: 12, y: 10 }, review: { label: 'missed' } },
  { coverage: .1, review: { label: 'unknown' } },
];

test('汇总逐帧标注并把未知标签归入待确认', () => {
  assert.deepEqual(summarizeTraceReviews(records), {
    count: 4,
    labels: { unknown: 1, correct: 1, 'false-positive': 1, missed: 1 },
  });
});

test('阈值对照只把正确贴合和误贴计入可评估集', () => {
  assert.deepEqual(compareTraceReviewThreshold(records, 16), {
    maxCenterDriftPx: 16,
    accepted: 2,
    rejected: 2,
    reviewable: 2,
    correctAccepted: 1,
    correctRejected: 0,
    falsePositiveAccepted: 0,
    falsePositiveRejected: 1,
    unscored: 2,
  });
});
