import * as THREE from 'three';
import { SURFACE_MESH_NAME } from '@nail/experience-viewer';
import type { MaskPose } from './maskPose';
import { maskRenderSpans } from './maskPose.ts';
import type { CropRect } from './segmenter';

/** §2.7：Worker 甲面 +Y 为甲尖、+Z 为正面。纹样 UV 保留，遮罩独用 uv1。 */
export function prepareTryonModel(object: THREE.Object3D): { object: THREE.Object3D; aspect: number } {
  object.updateMatrixWorld(true);
  const meshes: THREE.Mesh[] = [];
  object.traverse((node) => {
    const mesh = node as THREE.Mesh;
    if (mesh.isMesh) meshes.push(mesh);
  });
  const surfaces = meshes.filter((mesh) => mesh.name === SURFACE_MESH_NAME);
  if (!surfaces.length) throw new Error('设计模型缺少可识别甲面，请使用 3D 展示');
  const bounds = new THREE.Box3();
  for (const mesh of surfaces) bounds.union(new THREE.Box3().setFromObject(mesh));
  const size = bounds.getSize(new THREE.Vector3());
  const center = bounds.getCenter(new THREE.Vector3());
  if (!(size.x > 0 && size.y > 0) || ![...size.toArray(), ...center.toArray()].every(Number.isFinite)) {
    throw new Error('设计甲面尺寸无效，请使用 3D 展示');
  }
  for (const mesh of meshes) {
    if ((mesh as THREE.SkinnedMesh).isSkinnedMesh || mesh.morphTargetInfluences?.length) {
      throw new Error('动态模型暂不支持 AR 贴合，请使用 3D 展示');
    }
    const materials = Array.isArray(mesh.material) ? mesh.material : [mesh.material];
    if (materials.some((mat) => Object.values(mat).some((v) => v instanceof THREE.Texture && v.channel === 1))) {
      throw new Error('设计模型的遮罩通道已占用，请使用 3D 展示');
    }
  }
  const aspect = size.y / size.x;
  const oldGeometries = new Set<THREE.BufferGeometry>();
  // 烘入节点变换后按甲面宽度归一，避免 GLB 原始单位/中心影响 AR 缩放。
  for (const mesh of meshes) {
    oldGeometries.add(mesh.geometry);
    mesh.geometry = mesh.geometry.clone().applyMatrix4(mesh.matrixWorld)
      .translate(-center.x, -center.y, -center.z).scale(1 / size.x, 1 / size.x, 1 / size.x);
    const positions = mesh.geometry.getAttribute('position');
    const uv = new Float32Array(positions.count * 2);
    for (let i = 0; i < positions.count; i++) {
      uv[i * 2] = positions.getX(i) + .5;
      uv[i * 2 + 1] = positions.getY(i) / aspect + .5;
    }
    mesh.geometry.setAttribute('uv1', new THREE.BufferAttribute(uv, 2));
  }
  oldGeometries.forEach((geometry) => geometry.dispose());
  for (const mesh of meshes) {
    mesh.removeFromParent();
    mesh.position.set(0, 0, 0);
    mesh.quaternion.identity();
    mesh.scale.set(1, 1, 1);
    mesh.updateMatrix();
  }
  const normalized = new THREE.Group();
  normalized.add(...meshes);
  return { object: normalized, aspect };
}

/** ROI 中的 mask 转成甲面坐标，方向与 nailPlacement 的 PCA 歧义消解一致。 */
export function alignNailMask(
  mask: Uint8Array, size: number, pose: MaskPose, crop: CropRect,
  frame: { width: number; height: number }, tip: { x: number; y: number },
): Uint8Array {
  let angle = pose.angle;
  const cx = pose.x * frame.width, cy = pose.y * frame.height;
  if (Math.cos(angle) * (tip.x * frame.width - cx) + Math.sin(angle) * (tip.y * frame.height - cy) < 0) angle += Math.PI;
  const ux = Math.cos(angle), uy = Math.sin(angle);
  const renderSpans = maskRenderSpans(pose);
  const width = renderSpans.width * frame.height, length = renderSpans.length * frame.width;
  const aligned = new Uint8Array(size * size);
  for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) {
    const across = ((x + .5) / size - .5) * width;
    // CanvasTexture flipY=true：图片顶部对应局部 +Y（甲尖）。
    const along = (.5 - (y + .5) / size) * length;
    // maskPose 的质心按整数像素坐标计算，逆采样取最近像素，不能向下取整偏半格。
    const sx = Math.round((cx - uy * across + ux * along - crop.x) / crop.width * size);
    const sy = Math.round((cy + ux * across + uy * along - crop.y) / crop.height * size);
    if (sx >= 0 && sx < size && sy >= 0 && sy < size) aligned[y * size + x] = mask[sy * size + sx]!;
  }
  return aligned;
}
