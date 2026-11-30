import assert from 'node:assert/strict';
import { test } from 'node:test';
// 与被测共享包使用同一 Three 实例，保留 instanceof 的实际语义。
import * as THREE from '../../packages/nail-viewer/node_modules/three/build/three.module.js';
import { FinishAppearance, physicalSurface } from '../../packages/nail-viewer/src/finishAppearance.ts';

test('GLB 材质升级保留法线/高度强度、透明度与原设计颜色', () => {
  const source = new THREE.MeshStandardMaterial({ color: 0x834654, opacity: 0.8, transparent: true });
  source.normalMap = new THREE.Texture();
  source.normalScale.set(0.3, -0.4);
  source.displacementMap = new THREE.Texture();
  source.displacementScale = 0.002;
  source.displacementBias = -0.001;
  source.bumpScale = 0.07;
  source.aoMapIntensity = 0.6;
  const upgraded = physicalSurface(source);
  assert.equal(upgraded.isMeshPhysicalMaterial, true);
  assert.equal(upgraded.normalMap, source.normalMap);
  assert.deepEqual(upgraded.normalScale.toArray(), [0.3, -0.4]);
  for (const key of ['displacementMap', 'displacementScale', 'displacementBias', 'bumpScale', 'aoMapIntensity', 'opacity', 'transparent']) {
    assert.equal(upgraded[key], source[key], key);
  }
  assert.equal(upgraded.color.getHex(), source.color.getHex());
  const physical = new THREE.MeshPhysicalMaterial({ transmission: 0.4, thickness: 0.3 });
  assert.equal(physicalSurface(physical).transmission, 0.4);
  assert.equal(physicalSurface(physical).thickness, 0.3);
});

test('闪粉生成片状法线，切回亮面恢复原起伏并覆盖旧质感，重复切换复用纹理', () => {
  const material = new THREE.MeshPhysicalMaterial({ color: 0x834654 });
  const map = new THREE.Texture(), originalNormal = new THREE.Texture(), originalRoughness = new THREE.Texture();
  material.map = map; material.normalMap = originalNormal; material.roughnessMap = originalRoughness;
  material.normalScale.set(0.3, -0.4);
  const appearance = new FinishAppearance(material, false, 1.5);
  appearance.apply('GLITTER');
  const generated = material.normalMap;
  assert.notEqual(generated, originalNormal);
  assert.equal(new Set(generated.image.data).size > 80, true);
  assert.equal(material.map, map);
  assert.equal(material.color.getHex(), 0x834654);
  assert.equal(material.normalMapType, THREE.TangentSpaceNormalMap);
  appearance.apply('GLOSS');
  assert.equal(material.normalMap, originalNormal);
  assert.equal(material.roughnessMap, null);
  assert.deepEqual(material.normalScale.toArray(), [0.3, -0.4]);
  assert.equal(material.iridescenceThicknessMap, null);
  appearance.apply('GLITTER');
  assert.equal(material.normalMap, generated);
  let disposed = 0;
  generated.addEventListener('dispose', () => disposed++);
  appearance.dispose();
  appearance.dispose();
  assert.equal(disposed, 1);
  assert.equal(material.normalMap, originalNormal);
  assert.equal(material.roughnessMap, originalRoughness);
});

test('Worker packed 纹理不能把新预设的金属/磨砂参数再次相乘', () => {
  // 来自 2026-10-07 实际 RELIEF_ENHANCED 两档输出的中心 G/B 通道。
  const pixels = new Uint8Array([255, 77, 13, 255]);
  const packed = new THREE.DataTexture(pixels, 1, 1);
  const material = new THREE.MeshPhysicalMaterial({ roughness: 1, metalness: 1, color: 0xb66c79 });
  material.roughnessMap = packed;
  material.metalnessMap = packed;
  material.map = new THREE.Texture();
  material.normalMap = new THREE.Texture();
  material.displacementMap = new THREE.Texture();
  material.normalScale.set(0.4, -0.4);
  material.displacementScale = 0.003;
  const { map, normalMap, displacementMap } = material;
  const appearance = new FinishAppearance(material, false, 1.5);
  const effectiveMetalness = () => material.metalness * (material.metalnessMap ? material.metalnessMap.image.data[2] / 255 : 1);
  const effectiveRoughness = () => material.roughness * (material.roughnessMap ? material.roughnessMap.image.data[1] / 255 : 1);
  let originalDisposals = 0;
  packed.addEventListener('dispose', () => originalDisposals++);
  for (let round = 0; round < 2; round++) {
    appearance.apply('GOLD');
    assert.equal(effectiveMetalness(), 0.8, '金属不能被旧贴图压成约 0.041');
    assert.equal(effectiveRoughness(), 0.24);
    appearance.apply('MATTE');
    assert.equal(effectiveRoughness(), 0.68, '磨砂不能被旧贴图压成约 0.205');
    assert.equal(effectiveMetalness(), 0);
    appearance.apply('GLITTER');
    assert.equal(effectiveMetalness(), 0.4);
    assert.ok(effectiveRoughness() > 0 && effectiveRoughness() <= 0.28);
    appearance.apply('RELIEF');
    assert.equal(effectiveRoughness(), 0.36);
    assert.equal(effectiveMetalness(), 0.05);
    assert.equal(material.normalMap, normalMap);
    assert.deepEqual(material.normalScale.toArray(), [0.4, -0.4]);
    assert.equal(material.displacementMap, displacementMap);
    assert.equal(material.displacementScale, 0.003);
    appearance.apply('GLOSS');
    assert.equal(effectiveRoughness(), 0.32);
    assert.equal(effectiveMetalness(), 0);
    assert.equal(material.map, map);
    assert.equal(material.color.getHex(), 0xb66c79);
  }
  appearance.dispose();
  assert.equal(material.roughnessMap, packed);
  assert.equal(material.metalnessMap, packed);
  assert.equal(material.roughness, 1);
  assert.equal(material.metalness, 1);
  assert.deepEqual(Array.from(pixels), [255, 77, 13, 255]);
  assert.equal(originalDisposals, 0, '生成的质感纹理可以释放，原始共享 packed 纹理须交还资产所有者');
});

test('基础浮雕具备局部高度和法线，离开浮雕后不残留位移', () => {
  const material = new THREE.MeshPhysicalMaterial();
  const appearance = new FinishAppearance(material, true, 1.25);
  appearance.apply('RELIEF');
  assert.ok(material.normalMap);
  assert.ok(material.displacementMap);
  const heights = material.displacementMap.image.data.filter((_, i) => i % 4 === 0);
  assert.ok(heights.some(value => value > 200));
  assert.ok(heights.filter(value => value > 10).length < heights.length / 2);
  assert.ok(material.displacementScale > 0 && material.displacementScale < 0.05);
  appearance.apply('MATTE');
  assert.equal(material.normalMap, null);
  assert.equal(material.displacementMap, null);
  assert.equal(material.clearcoat, 0);
  appearance.dispose();
});

test('设计已有起伏纹理原样复用；缺图设计不伪造雕花', () => {
  const material = new THREE.MeshPhysicalMaterial();
  material.normalMap = new THREE.Texture();
  material.displacementMap = new THREE.Texture();
  material.displacementScale = 0.003;
  const normal = material.normalMap, displacement = material.displacementMap;
  const appearance = new FinishAppearance(material, false, 2);
  appearance.apply('RELIEF');
  assert.equal(appearance.hasRelief, true);
  assert.equal(material.normalMap, normal);
  assert.equal(material.displacementMap, displacement);
  assert.equal(material.displacementScale, 0.003);
  const plain = new THREE.MeshPhysicalMaterial();
  const plainAppearance = new FinishAppearance(plain, false, 2);
  assert.equal(plainAppearance.hasRelief, false);
  plainAppearance.apply('RELIEF');
  assert.equal(plain.normalMap, null);
  assert.equal(plain.displacementMap, null);
});
