import fs from 'node:fs';
import { evaluateMaskQuality } from '../src/tryon/maskQualityGate.ts';

const input = process.argv[2];
if (!input) throw new Error('usage: node tools/mask-quality-sweep.mjs <trace.json>');
const trace = JSON.parse(fs.readFileSync(input, 'utf8'));
const rows = trace.records.map(record => ({
  coverage: record.coverage,
  touchesBorder: false,
  center: record.center,
  predictedCenter: record.targetCenter,
}));
const result = { traceVersion: trace.traceVersion, source: trace.source, model: trace.model, count: rows.length, sweeps: [] };
for (const maxCenterDriftPx of [16, 24, 32, 40, 48]) {
  const evaluated = rows.map(row => evaluateMaskQuality(row, { maxCenterDriftPx }));
  result.sweeps.push({
    minCoverage: .005,
    maxCenterDriftPx,
    accepted: evaluated.filter(row => row.accepted).length,
    rejected: evaluated.filter(row => !row.accepted).length,
    reasons: evaluated.reduce((counts, row) => {
      for (const reason of row.reasons) counts[reason] = (counts[reason] ?? 0) + 1;
      return counts;
    }, {}),
  });
}
process.stdout.write(`${JSON.stringify(result, null, 2)}\n`);
