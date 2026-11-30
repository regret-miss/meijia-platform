import fs from 'node:fs';
import { compareTraceReviewThreshold, summarizeTraceReviews } from '../src/tryon/traceReviewMetrics.ts';

const input = process.argv[2];
if (!input) throw new Error('usage: node tools/trace-review-summary.mjs <trace.json>');
const trace = JSON.parse(fs.readFileSync(input, 'utf8'));
const output = {
  traceVersion: trace.traceVersion,
  reviewVersion: trace.reviewVersion ?? null,
  source: trace.source,
  model: trace.model ?? trace.candidate ?? null,
  summary: summarizeTraceReviews(trace.records ?? []),
  thresholds: [16, 24, 32, 40, 48].map(maxCenterDriftPx => compareTraceReviewThreshold(trace.records ?? [], maxCenterDriftPx)),
};
process.stdout.write(`${JSON.stringify(output, null, 2)}\n`);
