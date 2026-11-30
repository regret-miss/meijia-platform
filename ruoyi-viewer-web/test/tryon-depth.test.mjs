import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import { parse } from 'vue/compiler-sfc';
import ts from 'typescript';
import * as THREE from 'three';
import { nailPlacement, nailScreenMatrix } from '../src/tryon/nailPlacement.ts';

const { descriptor } = parse(readFileSync(new URL('../src/pages/TryonPage.vue', import.meta.url), 'utf8'));
const ast = ts.createSourceFile('TryonPage.ts', descriptor.scriptSetup.content, ts.ScriptTarget.Latest, true);
const fn = ast.statements.find((n) => ts.isFunctionDeclaration(n) && n.name?.text === 'applyAnchor');
const compiled = ts.transpileModule(fn.getText(ast), { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText;

test('AR缩小甲面时保持相对薄壳，纹样材质不被厚度修正替换', () => {
  const texture = new THREE.Texture();
  const material = new THREE.MeshStandardMaterial({ map: texture });
  const nail = new THREE.Mesh(new THREE.BoxGeometry(1, 1.7, .04), material);
  const filter = { filter: (v) => v };
  const keypoints = { index_tip: { x: .5, y: .3 }, index_mcp: { x: .5, y: .7 }, index_dip: { x: .5, y: .45 } };
  const c = vm.createContext({ nail, camera: { video: { videoWidth: 960, videoHeight: 960 } }, frozen: { value: false }, performanceState: { quality: 'keypoints' }, fingerState: { INDEX: {} }, DEFAULT_FINGER: 'INDEX', nailAspect: 1.7, nailPlacement, nailScreenMatrix, nailX: filter, nailY: filter, angleFilter: filter, lastPlacement: null });
  vm.runInContext(compiled, c);
  c.applyAnchor(keypoints, { x: .5, y: .3 });
  const size = new THREE.Box3().setFromObject(nail).getSize(new THREE.Vector3());
  assert.ok(size.z / Math.max(size.x, size.y) <= .04, `曲面深度不应相对甲面膨胀：${size.toArray()}`);
  assert.equal(nail.visible, true);
  assert.equal(nail.material, material);
  assert.equal(material.map, texture);
});

test('分割连续失效后不回退为悬浮的关键点甲片', () => {
  const material = new THREE.MeshStandardMaterial();
  const nail = new THREE.Mesh(new THREE.BoxGeometry(1, 1.7, .04), material);
  const filter = { filter: (v) => v };
  const keypoints = { index_tip: { x: .5, y: .3 }, index_mcp: { x: .5, y: .7 }, index_dip: { x: .5, y: .45 } };
  const c = vm.createContext({
    nail,
    camera: { video: { videoWidth: 960, videoHeight: 960 } },
    frozen: { value: false },
    performanceState: { quality: 'segmented' },
    fingerState: { INDEX: { failures: 3, pose: undefined, offset: undefined } },
    DEFAULT_FINGER: 'INDEX',
    MAX_SEGMENT_FAILURES: 3,
    nailAspect: 1.7,
    nailPlacement,
    nailScreenMatrix,
    nailX: filter,
    nailY: filter,
    angleFilter: filter,
    lastPlacement: null,
  });
  vm.runInContext(compiled, c);
  c.applyAnchor(keypoints, { x: .5, y: .3 });
  assert.equal(nail.visible, false);
});

test('精确贴合首帧、手重新入镜和继续后，没有确认甲面就不显示估算甲片', () => {
  const nail = new THREE.Mesh(new THREE.BoxGeometry(1, 1.7, .04));
  const filter = { filter: v => v };
  const keypoints = { index_tip: { x: .5, y: .3 }, index_mcp: { x: .5, y: .7 }, index_dip: { x: .5, y: .45 } };
  const c = vm.createContext({
    nail, camera: { video: { videoWidth: 720, videoHeight: 960 } }, frozen: { value: false },
    performanceState: { quality: 'segmented' }, fingerState: { INDEX: {} }, DEFAULT_FINGER: 'INDEX',
    MAX_SEGMENT_FAILURES: 3, nailAspect: 1.7, nailPlacement, nailScreenMatrix,
    nailX: filter, nailY: filter, angleFilter: filter, lastPlacement: null,
  });
  vm.runInContext(compiled, c);
  for (const failures of [undefined, 0, 1, 2]) {
    c.fingerState.INDEX = { failures };
    nail.visible = true;
    c.applyAnchor(keypoints, { x: .5, y: .3 });
    assert.equal(nail.visible, false);
  }
  c.fingerState.INDEX = { failures: 1, pose: { x: .5, y: .38, angle: -Math.PI / 2, width: .04, length: .08 } };
  c.applyAnchor(keypoints, { x: .5, y: .3 });
  assert.equal(nail.visible, true, '已确认甲面仍容忍既有的一次失败');
  c.fingerState.INDEX = {};
  c.performanceState.quality = 'keypoints';
  c.applyAnchor(keypoints, { x: .5, y: .3 });
  assert.equal(nail.visible, true, '明确降级后保留关键点预览');
});
