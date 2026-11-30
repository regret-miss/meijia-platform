import * as THREE from 'three';
import { FINISH_PRESETS, type FinishPreset } from './types.ts';

/** §2.6：升级时保留贴图的强度、坐标约定和已有物理材质扩展。 */
export function physicalSurface(source: THREE.MeshStandardMaterial): THREE.MeshPhysicalMaterial {
  if (source instanceof THREE.MeshPhysicalMaterial) return source.clone();
  const material = new THREE.MeshPhysicalMaterial();
  THREE.MeshStandardMaterial.prototype.copy.call(material, source);
  // Standard.copy 会重置 defines；补回 Physical 的着色器标识（Three 内部字段）。
  Object.assign(material, { defines: { STANDARD: '', PHYSICAL: '' } });
  return material;
}

const WIDTH = 256;
const HEIGHT = 512;

function dataTexture(data: Uint8Array): THREE.DataTexture {
  const texture = new THREE.DataTexture(data, WIDTH, HEIGHT);
  texture.magFilter = THREE.LinearFilter;
  texture.minFilter = THREE.LinearMipmapLinearFilter;
  texture.generateMipmaps = true;
  // 数值贴图使用线性空间；与程序化甲面的 0..1 UV 同向。
  texture.colorSpace = THREE.NoColorSpace;
  texture.needsUpdate = true;
  return texture;
}

function pixel(data: Uint8Array, i: number, r: number, g = r, b = r) {
  data.set([r, g, b, 255], i * 4);
}

/** 固定种子、一次生成：不同朝向的微小片状法线随光线闪烁，不用逐帧随机噪点。 */
function glitterTextures() {
  const normal = new Uint8Array(WIDTH * HEIGHT * 4);
  const roughness = new Uint8Array(normal.length);
  const thickness = new Uint8Array(normal.length);
  for (let i = 0; i < WIDTH * HEIGHT; i++) {
    pixel(normal, i, 128, 128, 255);
    pixel(roughness, i, 245);
    pixel(thickness, i, 110);
  }
  let seed = 71237;
  const random = () => ((seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296);
  for (let flake = 0; flake < 2400; flake++) {
    const cx = random() * WIDTH, cy = random() * HEIGHT;
    const radius = 0.8 + random() * 2.1;
    const angle = random() * Math.PI * 2, slope = 0.25 + random() * 1.4;
    const nx = Math.cos(angle) * slope, ny = Math.sin(angle) * slope;
    const length = Math.hypot(nx, ny, 1);
    const film = 30 + random() * 225;
    for (let y = Math.max(0, Math.floor(cy - radius)); y <= Math.min(HEIGHT - 1, cy + radius); y++) {
      for (let x = Math.max(0, Math.floor(cx - radius)); x <= Math.min(WIDTH - 1, cx + radius); x++) {
        if (((x - cx) / radius) ** 2 + ((y - cy) / (radius * 0.75)) ** 2 > 1) continue;
        const i = y * WIDTH + x;
        pixel(normal, i, 128 + 127 * nx / length, 128 + 127 * ny / length, 128 + 127 / length);
        pixel(roughness, i, 65);
        pixel(thickness, i, film);
      }
    }
  }
  return { normal: dataTexture(normal), roughness: dataTexture(roughness), thickness: dataTexture(thickness) };
}

/** 仅供基础甲型的雕花样片；真实设计优先使用资产自带的法线/高度图。 */
function reliefTextures(aspect: number) {
  const heights = new Float32Array(WIDTH * HEIGHT);
  const normal = new Uint8Array(WIDTH * HEIGHT * 4);
  const height = new Uint8Array(normal.length);
  for (let y = 0; y < HEIGHT; y++) for (let x = 0; x < WIDTH; x++) {
    const u = x / (WIDTH - 1), v = y / (HEIGHT - 1);
    let h = 0;
    for (const [cx, cy, size] of [[0.52, 0.62, 0.19], [0.37, 0.34, 0.125]] as const) {
      for (let petal = 0; petal < 5; petal++) {
        const angle = petal * Math.PI * 2 / 5 + 0.3;
        const dx = u - cx, dy = (v - cy) * aspect;
        const along = (dx * Math.cos(angle) + dy * Math.sin(angle) - size * 0.55) / (size * 0.63);
        const across = (-dx * Math.sin(angle) + dy * Math.cos(angle)) / (size * 0.3);
        h = Math.max(h, 0.8 * Math.exp(-2.4 * (along * along + across * across)));
      }
      h = Math.max(h, Math.exp(-((u - cx) ** 2 + ((v - cy) * aspect) ** 2) / (size * 0.18) ** 2));
    }
    const stemX = 0.46 + 0.065 * Math.sin(v * 9);
    const stem = Math.exp(-(((u - stemX) / 0.012) ** 2)) * 0.24;
    if (v > 0.19 && v < 0.67) h = Math.max(h, stem * Math.min(1, (v - 0.19) * 30, (0.67 - v) * 30));
    heights[y * WIDTH + x] = h;
    pixel(height, y * WIDTH + x, h * 255);
  }
  // 调用方传整数像素坐标；边界夹取后只读上方已逐像素初始化的高度。
  const sample = (x: number, y: number) => heights[Math.max(0, Math.min(HEIGHT - 1, y)) * WIDTH + Math.max(0, Math.min(WIDTH - 1, x))]!;
  for (let y = 0; y < HEIGHT; y++) for (let x = 0; x < WIDTH; x++) {
    const nx = -(sample(x + 1, y) - sample(x - 1, y)) * WIDTH * 0.045 / 2;
    const ny = -(sample(x, y + 1) - sample(x, y - 1)) * HEIGHT * 0.045 / (2 * aspect);
    const length = Math.hypot(nx, ny, 1);
    pixel(normal, y * WIDTH + x, 128 + nx / length * 127, 128 + ny / length * 127, 128 + 127 / length);
  }
  return { normal: dataTexture(normal), height: dataTexture(height) };
}

/** 每个甲面独立保存原始贴图；切换、换模型和销毁时不污染/泄漏设计资产。 */
export class FinishAppearance {
  private readonly original;
  private glitter?: ReturnType<typeof glitterTextures>;
  private relief?: ReturnType<typeof reliefTextures>;
  private readonly material: THREE.MeshPhysicalMaterial;
  private readonly builtIn: boolean;
  private readonly aspect: number;

  constructor(material: THREE.MeshPhysicalMaterial, builtIn: boolean, aspect: number) {
    this.material = material;
    this.builtIn = builtIn;
    this.aspect = aspect;
    this.original = {
      roughness: material.roughness, metalness: material.metalness,
      normalMap: material.normalMap, normalScale: material.normalScale.clone(), normalMapType: material.normalMapType,
      roughnessMap: material.roughnessMap, metalnessMap: material.metalnessMap,
      bumpMap: material.bumpMap, bumpScale: material.bumpScale,
      displacementMap: material.displacementMap, displacementScale: material.displacementScale, displacementBias: material.displacementBias,
      iridescenceThicknessMap: material.iridescenceThicknessMap,
    };
  }

  get hasRelief() { return this.builtIn || !!(this.original.normalMap || this.original.bumpMap || this.original.displacementMap); }

  private restore() {
    Object.assign(this.material, this.original, { normalScale: this.original.normalScale.clone() });
  }

  apply(name: FinishPreset) {
    this.restore();
    const material = this.material, preset = FINISH_PRESETS[name];
    material.roughness = preset.roughness;
    material.metalness = preset.metallic;
    // 预设是目标质感，不是叠加倍率。成品 packed 图已写入旧质感的绝对值，
    // 再乘一次会使金属 0.8 变成约 0.04；保留原引用供退出时恢复，不修改/释放资产贴图。
    material.roughnessMap = null;
    material.metalnessMap = null;
    material.clearcoat = preset.clearcoat;
    material.clearcoatRoughness = preset.clearcoatRoughness;
    material.iridescence = preset.iridescence ?? 0;
    material.iridescenceIOR = preset.iridescenceIOR ?? 1.3;
    material.anisotropy = preset.anisotropy ?? 0;
    if (name === 'GLITTER') {
      this.glitter ??= glitterTextures();
      material.normalMap = this.glitter.normal;
      material.normalMapType = THREE.TangentSpaceNormalMap;
      material.normalScale.set(1, 1);
      material.roughnessMap = this.glitter.roughness;
      material.iridescenceThicknessMap = this.glitter.thickness;
    } else if (name === 'RELIEF' && this.builtIn && !this.original.normalMap && !this.original.displacementMap && !this.original.bumpMap) {
      this.relief ??= reliefTextures(this.aspect);
      material.normalMap = this.relief.normal;
      material.normalMapType = THREE.TangentSpaceNormalMap;
      material.normalScale.set(1, 1);
      material.displacementMap = this.relief.height;
      material.displacementScale = 0.045;
      material.displacementBias = 0;
    }
    // 贴图有无及 physical 特性跨 0 都改变着色器宏，不能只更改数值。
    material.needsUpdate = true;
  }

  dispose() {
    this.restore();
    for (const texture of [...Object.values(this.glitter ?? {}), ...Object.values(this.relief ?? {})]) texture.dispose();
    this.glitter = undefined;
    this.relief = undefined;
  }
}
