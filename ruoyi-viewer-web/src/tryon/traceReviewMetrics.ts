import { evaluateMaskQuality } from './maskQualityGate.ts';
import { TRACE_REVIEW_LABELS, type TraceReviewLabel } from './traceReview.ts';

export interface TraceReviewRecord {
  coverage: number;
  center?: { x: number; y: number } | null;
  targetCenter?: { x: number; y: number } | null;
  review?: { label?: unknown };
}

export interface TraceReviewSummary {
  count: number;
  labels: Record<TraceReviewLabel, number>;
}

export interface ThresholdReviewResult {
  maxCenterDriftPx: number;
  accepted: number;
  rejected: number;
  reviewable: number;
  correctAccepted: number;
  correctRejected: number;
  falsePositiveAccepted: number;
  falsePositiveRejected: number;
  unscored: number;
}

export function reviewLabel(value: unknown): TraceReviewLabel {
  return TRACE_REVIEW_LABELS.includes(value as TraceReviewLabel) ? (value as TraceReviewLabel) : 'unknown';
}

export function summarizeTraceReviews(records: TraceReviewRecord[]): TraceReviewSummary {
  const labels = Object.fromEntries(TRACE_REVIEW_LABELS.map(label => [label, 0])) as Record<TraceReviewLabel, number>;
  for (const record of records) labels[reviewLabel(record.review?.label)] += 1;
  return { count: records.length, labels };
}

export function compareTraceReviewThreshold(records: TraceReviewRecord[], maxCenterDriftPx: number): ThresholdReviewResult {
  const result: ThresholdReviewResult = {
    maxCenterDriftPx,
    accepted: 0,
    rejected: 0,
    reviewable: 0,
    correctAccepted: 0,
    correctRejected: 0,
    falsePositiveAccepted: 0,
    falsePositiveRejected: 0,
    unscored: 0,
  };
  for (const record of records) {
    const quality = evaluateMaskQuality({
      coverage: record.coverage,
      touchesBorder: false,
      center: record.center ?? undefined,
      predictedCenter: record.targetCenter ?? undefined,
    }, { maxCenterDriftPx });
    if (quality.accepted) result.accepted += 1;
    else result.rejected += 1;
    const label = reviewLabel(record.review?.label);
    if (label === 'correct') {
      result.reviewable += 1;
      if (quality.accepted) result.correctAccepted += 1;
      else result.correctRejected += 1;
    } else if (label === 'false-positive') {
      result.reviewable += 1;
      if (quality.accepted) result.falsePositiveAccepted += 1;
      else result.falsePositiveRejected += 1;
    } else {
      result.unscored += 1;
    }
  }
  return result;
}
