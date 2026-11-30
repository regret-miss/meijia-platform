export const TRACE_REVIEW_LABELS = ['unknown', 'correct', 'false-positive', 'missed'] as const;

export type TraceReviewLabel = (typeof TRACE_REVIEW_LABELS)[number];

export interface TraceReview {
  label: TraceReviewLabel;
  note: string;
}

export function normalizeTraceReview(label: unknown, note: unknown): TraceReview {
  const normalizedLabel = TRACE_REVIEW_LABELS.includes(label as TraceReviewLabel)
    ? (label as TraceReviewLabel)
    : 'unknown';
  const normalizedNote = typeof note === 'string' ? note.trim().slice(0, 500) : '';
  return { label: normalizedLabel, note: normalizedNote };
}
