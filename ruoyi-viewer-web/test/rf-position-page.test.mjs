import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import ts from 'typescript';
import { parse } from 'vue/compiler-sfc';
import { ONE_EURO } from '../src/tryon/anchor.ts';
import { OneEuroFilter, OneEuroAngleFilter } from '../src/tryon/oneEuro.ts';
import { propagateRfPose } from '../src/tryon/nailAssociation.ts';
import { nailPlacement, nailScreenMatrix } from '../src/tryon/nailPlacement.ts';
import { LANDMARK_NAMES } from '../src/tryon/contract.ts';
import { RfPositionSmoother } from '../src/tryon/rfPosition.ts';

const script = parse(readFileSync(new URL('../src/pages/TryonPage.vue', import.meta.url), 'utf8')).descriptor.scriptSetup.content;
const ast = ts.createSourceFile('page.ts', script, ts.ScriptTarget.Latest, true);
const code = ts.transpileModule(ast.statements.find(n => ts.isFunctionDeclaration(n) && n.name?.text === 'applyAnchor').getText(ast), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;

test('RF刚体平移使用当前显示帧位置，不能被绝对屏幕低通再次拖后', () => {
  const frame = { width: 720, height: 960 };
  const points = Object.fromEntries(LANDMARK_NAMES.map(name => [name, { x: .4, y: .5, z: 0 }]));
  points.wrist = { x: .5, y: .85, z: 0 };
  points.middle_mcp = { x: .5, y: .6, z: 0 };
  points.index_dip = { x: .4, y: .45, z: 0 };
  points.index_tip = { x: .4, y: .3, z: 0 };
  const pose = { x: .41, y: .34, length: .08, width: .035, angle: -Math.PI/2 };
  const anchor = { points, pose, capturedAt: 0, frame };
  const c = vm.createContext({
    camera: { video: { videoWidth: frame.width, videoHeight: frame.height } }, nail: { matrix: { fromArray(value) { c.matrix = value; } } },
    fingerState: { INDEX: { pose, rfAnchor: anchor } }, DEFAULT_FINGER: 'INDEX', RF_FRAME_MAX_AGE_MS: 500, MAX_SEGMENT_FAILURES: 3,
    performance: { now: () => c.time }, frozen: { value: false }, performanceState: { quality: 'segmented' },
    propagateRfPose, nailPlacement, nailScreenMatrix, nailAspect: 1.7, lastPlacement: null,
    nailX: new OneEuroFilter(ONE_EURO), nailY: new OneEuroFilter(ONE_EURO), angleFilter: new OneEuroAngleFilter(ONE_EURO),
    rfPosition: new RfPositionSmoother(), latestTrackedAt: 0,
  });
  vm.runInContext(code, c);
  for (let i = 0; i < 20; i++) {
    const current = structuredClone(points);
    for (const point of Object.values(current)) { point.x += i*.012; point.y += i*.006; }
    c.time = i*1000/30;
    c.latestTrackedAt = c.time;
    c.applyAnchor(current, {});
    assert.equal(c.nail.visible, true);
    assert.ok(Math.abs(c.matrix[12] - (pose.x+i*.012)) < 1e-12, `第${i}帧位置不可拖后`);
    assert.ok(Math.abs((1-c.matrix[13]) - (pose.y+i*.006)) < 1e-12);
  }
});

test('普通模式沿用原绝对像素位置滤波，不进入RF局部通道', () => {
  const pose = { x: .5, y: .4, length: .1, width: .05, angle: -Math.PI/2 };
  const c = vm.createContext({
    camera: { video: { videoWidth: 640, videoHeight: 480 } }, nail: { matrix: { fromArray(value) { c.matrix = value; } } },
    fingerState: { INDEX: { pose } }, DEFAULT_FINGER: 'INDEX', RF_FRAME_MAX_AGE_MS: 500, MAX_SEGMENT_FAILURES: 3,
    frozen: { value: false }, performanceState: { quality: 'segmented' }, nailPlacement, nailScreenMatrix, nailAspect: 1.7, lastPlacement: null,
    nailX: { filter: value => value+8 }, nailY: { filter: value => value+4 }, angleFilter: { filter: value => value },
    rfPosition: { position() { assert.fail('普通模式不能调用RF滤波'); } },
  });
  vm.runInContext(code, c);
  c.applyAnchor({ index_tip: { x: .5, y: .3 } }, {});
  assert.equal(c.matrix[12], .5+8/640);
  assert.ok(Math.abs(1-c.matrix[13]-(.4+4/480)) < 1e-12);
});
