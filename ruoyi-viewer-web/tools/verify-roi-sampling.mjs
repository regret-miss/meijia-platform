/** Replay exported joints through the production pure functions; no inference or UI changes. */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { resolve } from 'node:path';
import { fingerPoints, FINGERS } from '../src/tryon/fingers.ts';
import { fingerCrop, fingerRecoveryCrop } from '../src/tryon/maskPose.ts';

const audit = process.argv[2];
if (!audit) throw Error('Pass the audit directory');
const manifest = JSON.parse(readFileSync(resolve(audit, 'manifest.json'), 'utf8'));
const result = JSON.parse(readFileSync(resolve(audit, 'browser-result.json'), 'utf8'));
for (const [name, hash] of Object.entries(manifest.viewer_sources)) {
  const actual = createHash('sha256').update(readFileSync(new URL(`../${name}`, import.meta.url))).digest('hex');
  assert.equal(actual, hash, `Sampler source changed: ${name}`);
}
let count = 0;
result.records.forEach((record, index) => {
  const item = manifest.items[index];
  for (const roi of record.rois) {
    assert.ok(FINGERS.includes(roi.finger));
    const p = fingerPoints(record.hands[roi.hand].keypoints, roi.finger);
    const expected = roi.kind === 'distal'
      ? fingerCrop(p.mcp, p.tip, item.width, item.height, undefined, p.dip)
      : fingerRecoveryCrop([p.mcp, p.pip, p.dip, p.tip], item.width, item.height);
    assert.deepEqual(roi.crop, expected);
    count += 1;
  }
});
console.log(`Verified ${count} saved crops against unchanged production functions and source hashes.`);
