import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import ts from 'typescript';
import * as THREE from 'three';
import * as shared from '../../packages/nail-viewer/src/finishAppearance.ts';
import * as types from '../../packages/nail-viewer/src/types.ts';

const exports = {};
const source = readFileSync(new URL('../src/tryon/appearance.ts', import.meta.url), 'utf8');
vm.runInNewContext(ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 } }).outputText, { exports, Map, Set, require: id => id === 'three' ? THREE : id.endsWith('/types') ? types : shared });
const { tryonAppearance } = exports;

test('预设切换保留纹样及遮罩，真实资产无起伏时禁止浮雕', () => {
  const map = new THREE.Texture(), alpha = new THREE.Texture(), packed = new THREE.Texture();
  const original = new THREE.MeshStandardMaterial({ map, alphaMap: alpha, roughnessMap: packed, metalnessMap: packed });
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(1, 1.7), original);
  const a = tryonAppearance(mesh, false, 1.7), material = mesh.material;
  assert.equal(material.isMeshPhysicalMaterial, true); assert.equal(a.hasRelief, false);
  assert.equal(a.apply('RELIEF'), false);
  for (const [name, roughness, metalness, coat] of [['GLOSS', .32, 0, 1], ['MATTE', .68, 0, 0], ['GOLD', .24, .8, 0], ['GLITTER', .28, .4, 0]]) {
    assert.equal(a.apply(name), true);
    assert.equal(material.map, map); assert.equal(material.alphaMap, alpha);
    assert.equal(material.roughness, roughness); assert.equal(material.metalness, metalness); assert.equal(material.clearcoat, coat);
  }
  a.dispose();
  assert.equal(material.roughnessMap, packed); assert.equal(material.metalnessMap, packed);
  assert.equal(material.map, map); assert.equal(material.alphaMap, alpha);
});

test('已有physical扩展和normal不丢失，闪粉程序纹理销毁一次并恢复', () => {
  const normal = new THREE.Texture();
  const original = new THREE.MeshPhysicalMaterial({ normalMap: normal, transmission: .3, thickness: .2, ior: 1.6 });
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(1, 1.7), original);
  const a = tryonAppearance(mesh, false, 1.7);
  assert.equal(a.hasRelief, true); assert.equal(mesh.material.transmission, .3); assert.equal(mesh.material.ior, 1.6);
  a.apply('GLITTER'); const generated = mesh.material.normalMap; let disposed = 0;
  generated.addEventListener('dispose', () => disposed++);
  a.apply('GLOSS'); assert.equal(mesh.material.normalMap, normal);
  a.apply('GLITTER'); assert.equal(mesh.material.normalMap, generated);
  a.dispose(); a.dispose(); assert.equal(disposed, 1); assert.equal(mesh.material.normalMap, normal);
});

test('共享材质只升级和释放一次，基础浮雕为明确样片', () => {
  const original = new THREE.MeshStandardMaterial(); let disposed = 0;
  original.addEventListener('dispose', () => disposed++);
  const group = new THREE.Group(); const one = new THREE.Mesh(new THREE.PlaneGeometry(), original), two = one.clone(); group.add(one, two);
  const a = tryonAppearance(group, true, 1.7);
  assert.equal(one.material, two.material); assert.equal(disposed, 1);
  assert.equal(a.apply('RELIEF'), true); assert.ok(one.material.displacementMap);
  a.dispose(); assert.equal(one.material.displacementMap, null);
});

test('真实甲面有法线时，不因没有起伏的底壳误禁浮雕', () => {
  const surface = new THREE.Mesh(new THREE.PlaneGeometry(), new THREE.MeshStandardMaterial({ normalMap: new THREE.Texture() }));
  surface.name = types.SURFACE_MESH_NAME;
  const backing = new THREE.Mesh(new THREE.PlaneGeometry(), new THREE.MeshStandardMaterial());
  const object = new THREE.Group(); object.add(surface, backing);
  const a = tryonAppearance(object, false, 1.7);
  assert.equal(a.hasRelief, true); assert.equal(a.apply('RELIEF'), true);
  assert.equal(surface.material.displacementMap, null);
  a.dispose();
});
