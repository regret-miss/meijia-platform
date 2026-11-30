import * as THREE from 'three';

import { NAIL_PROFILES, nailSurface, nailBacking, type NailSurface, type SurfaceOptions } from './nailShape.ts';
import { SURFACE_MESH_NAME, type BaseModel } from './types.ts';

/**
 * 把 nailShape 的纯数据塞进 BufferGeometry。
 * 网格名固定用 SURFACE_MESH_NAME —— viewer 的材质升级与质感预设都按这个名字找甲面，
 * 改名会让 12 甲型全部退回默认材质（与 GLB 路径同一个契约）。
 */
export function nailGeometry(model: BaseModel, options: SurfaceOptions = {}): THREE.BufferGeometry {
  return surfaceGeometry(modelSurface(model, options));
}

function modelSurface(model: BaseModel, options: SurfaceOptions): NailSurface {
  const profile = NAIL_PROFILES[model];
  if (!profile) throw new Error(`未知甲型：${model}`);
  return nailSurface(profile, options);
}

function surfaceGeometry(surface: Pick<NailSurface, 'positions' | 'uvs' | 'indices'>): THREE.BufferGeometry {
  const geometry = new THREE.BufferGeometry();
  geometry.setAttribute('position', new THREE.BufferAttribute(surface.positions, 3));
  geometry.setAttribute('uv', new THREE.BufferAttribute(surface.uvs, 2));
  geometry.setIndex(new THREE.BufferAttribute(surface.indices, 1));
  geometry.computeVertexNormals();
  geometry.computeBoundingBox();
  return geometry;
}

/** 建一个可直接放进场景的甲面网格（材质由调用方按质感预设设置）。 */
export function nailMesh(
  model: BaseModel,
  material: THREE.Material,
  options: SurfaceOptions = {},
): THREE.Mesh {
  const surface = modelSurface(model, options);
  const mesh = new THREE.Mesh(surfaceGeometry(surface), material);
  mesh.name = SURFACE_MESH_NAME;
  // 内侧独立材质，切换甲面质感/纹样不会把花纹重复涂到甲片背面。
  const backing = new THREE.Mesh(surfaceGeometry(nailBacking(surface)), material.clone());
  backing.name = 'NailBack';
  mesh.add(backing);
  return mesh;
}

/** 甲宽（mm）与甲长（mm），供"按真实甲宽显示"与后续 12 甲型选码用。 */
export function nailSizeMm(model: BaseModel, widthMm: number): { widthMm: number; lengthMm: number } {
  const profile = NAIL_PROFILES[model];
  if (!profile) throw new Error(`未知甲型：${model}`);
  return { widthMm, lengthMm: widthMm * profile.aspect };
}
