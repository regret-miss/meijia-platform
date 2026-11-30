import * as THREE from 'three';
import { FinishAppearance, physicalSurface } from '../../../packages/nail-viewer/src/finishAppearance';
import { SURFACE_MESH_NAME, type FinishPreset } from '../../../packages/nail-viewer/src/types';

/** 复用3D质感实现；只升级材质，纹样、UV和遮罩归属不变。 */
export function tryonAppearance(object: THREE.Object3D, builtIn: boolean, aspect: number) {
  const replacements = new Map<THREE.Material, THREE.MeshPhysicalMaterial>();
  const appearances: FinishAppearance[] = [];
  const surfaces = new Set<FinishAppearance>();
  const bySource = new Map<THREE.Material, FinishAppearance>();
  object.traverse(node => {
    const mesh = node as THREE.Mesh;
    if (!mesh.isMesh) return;
    const convert = (source: THREE.Material) => {
      const standard = source as THREE.MeshStandardMaterial;
      if (!standard.isMeshStandardMaterial) return source;
      let material = replacements.get(source);
      if (!material) {
        // 不同入口可能解析到不同Three副本，用标志判断，保留原physical扩展。
        material = (standard as THREE.MeshPhysicalMaterial).isMeshPhysicalMaterial
          ? (standard as THREE.MeshPhysicalMaterial).clone() : physicalSurface(standard);
        replacements.set(source, material);
        const appearance = new FinishAppearance(material, builtIn, aspect);
        bySource.set(source, appearance);
        appearances.push(appearance);
      }
      if (mesh.name === SURFACE_MESH_NAME) surfaces.add(bySource.get(source)!);
      return material;
    };
    mesh.material = Array.isArray(mesh.material) ? mesh.material.map(convert) : convert(mesh.material);
  });
  replacements.forEach((_material, source) => source.dispose());
  let disposed = false;
  return {
    get hasRelief() { return [...(surfaces.size ? surfaces : appearances)].some(a => a.hasRelief); },
    apply(finish: FinishPreset) {
      if (disposed || (finish === 'RELIEF' && !this.hasRelief)) return false;
      appearances.forEach(a => a.apply(finish));
      return appearances.length > 0;
    },
    dispose() {
      if (disposed) return;
      disposed = true;
      appearances.forEach(a => a.dispose());
    },
  };
}
