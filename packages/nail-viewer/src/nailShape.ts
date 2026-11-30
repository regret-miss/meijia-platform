// 显式带 .ts：包入口就是源码（exports 指向 src/index.ts），Vite 直接编译；
// 带上扩展名后 Node 的 --test 也能直接跑这个纯数学模块（见 test/nailShape.test.mjs）
import { MODELS, type BaseModel } from './types.ts';

/**
 * 甲型参数化（方案 §2.7 的 12 甲型）：不依赖美术 GLB，用参数生成甲面曲面。
 *
 * <p>为什么程序化而不是等 GLB：12 甲型此前只有常量与中文标签、**零资源**，导致 3D 展示与 AR 试戴
 * 都只能拿球体占位（球体的 UV 与指甲 mask 不匹配，贴片会被 alphaTest 大面积裁掉）。
 * 甲面是规则的曲面（圆角矩形 + 双向拱度），参数化足够表达"方圆/椭圆/杏仁/棺形/尖形 + 长中短"，
 * 而且同一份几何能同时给静态展示与 AR 试戴用。
 *
 * <p>本文件是**纯数学**（不 import three）：宽度剖面、甲尖收口、采样点都可在 Node 里单测。
 * 塞进 BufferGeometry 的活留给 nailGeometry.ts。
 */

/** 甲尖形状：决定"从最宽处到甲尖"的收口曲线。 */
export type TipShape = 'SQUARE' | 'ROUND' | 'OVAL' | 'ALMOND' | 'COFFIN' | 'STILETTO';

export interface NailProfile {
  /** 甲长 ÷ 甲宽（无量纲）。长中短就是它不同。 */
  aspect: number;
  tip: TipShape;
  /** 侧壁与甲尖弧线交接处的半宽占比；不是甲尖的平截口。 */
  tipEdgeRatio: number;
  /** 横向拱度：甲面中央相对两侧抬起的高度，按甲宽的比例给。 */
  arch: number;
  /** 纵向翘度：甲尖相对甲根抬起的高度，按甲长的比例给。 */
  curve: number;
  /** 甲根半宽占最大半宽的比例（甲根比最宽处窄）。 */
  baseWidthRatio: number;
  /** 甲根边角相对中线的回退量，按甲宽归一化；未标定款沿用旧轮廓。 */
  rootInset?: number;
  /** 甲尖边角相对中线的回退量，按甲宽归一化；未标定款沿用旧轮廓。 */
  tipInset?: number;
  /** 方圆前缘从半宽的何处开始转圆角，保留中央平口。 */
  cornerStart?: number;
  /** 最宽处到甲尖的收窄节奏；杏仁甲需保留圆润肩部，避免直线收成菱形。 */
  taperExponent?: number;
}

/** 最宽处出现的位置（沿甲长的归一化位置）。当前展示模型的最宽点略偏甲根。 */
export const WIDEST_AT = 0.42;

/**
 * 12 甲型参数。aspect 按"短≈1.05 / 中≈1.35 / 长≈1.7"三档，
 * 为展示比例，尚未按供应商实物标定，不作为选码或生产尺寸依据。
 */
export const NAIL_PROFILES: Record<BaseModel, NailProfile> = {
  // §2.7 实物参考修订：保留宽平口和近直侧壁；比例是外观拟合，不是照片测量值。
  SQUARE_SHORT: { aspect: 1.25, tip: 'SQUARE', tipEdgeRatio: 0.92, arch: 0.16, curve: 0.04, baseWidthRatio: 0.88, rootInset: 0.14, tipInset: 0.09, cornerStart: 0.6 },
  SQUARE_MEDIUM: { aspect: 1.35, tip: 'SQUARE', tipEdgeRatio: 0.78, arch: 0.17, curve: 0.05, baseWidthRatio: 0.7 },
  SQUARE_LONG: { aspect: 1.7, tip: 'SQUARE', tipEdgeRatio: 0.88, arch: 0.18, curve: 0.06, baseWidthRatio: 0.84, rootInset: 0.11, tipInset: 0.04 },
  OVAL_SHORT: { aspect: 1.05, tip: 'OVAL', tipEdgeRatio: 0.64, arch: 0.18, curve: 0.05, baseWidthRatio: 0.7 },
  OVAL_MEDIUM: { aspect: 1.4, tip: 'OVAL', tipEdgeRatio: 0.72, arch: 0.19, curve: 0.06, baseWidthRatio: 0.86, rootInset: 0.1, tipInset: 0.18 },
  OVAL_LONG: { aspect: 1.75, tip: 'OVAL', tipEdgeRatio: 0.68, arch: 0.2, curve: 0.07, baseWidthRatio: 0.84, rootInset: 0.11, tipInset: 0.19 },
  ALMOND_SHORT: { aspect: 1.05, tip: 'ALMOND', tipEdgeRatio: 0.22, arch: 0.2, curve: 0.06, baseWidthRatio: 0.68 },
  ALMOND_MEDIUM: { aspect: 1.5, tip: 'ALMOND', tipEdgeRatio: 0.34, arch: 0.21, curve: 0.07, baseWidthRatio: 0.84, rootInset: 0.11, tipInset: 0.035, taperExponent: 2.7 },
  ALMOND_LONG: { aspect: 1.8, tip: 'ALMOND', tipEdgeRatio: 0.26, arch: 0.22, curve: 0.08, baseWidthRatio: 0.82, rootInset: 0.12, tipInset: 0.025, taperExponent: 3.2 },
  COFFIN_MEDIUM: { aspect: 1.55, tip: 'COFFIN', tipEdgeRatio: 0.6, arch: 0.17, curve: 0.05, baseWidthRatio: 0.7 },
  STILETTO_LONG: { aspect: 1.95, tip: 'STILETTO', tipEdgeRatio: 0.04, arch: 0.22, curve: 0.09, baseWidthRatio: 0.66 },
  ROUND_SHORT: { aspect: 1.08, tip: 'ROUND', tipEdgeRatio: 0.78, arch: 0.19, curve: 0.04, baseWidthRatio: 0.86, rootInset: 0.1, tipInset: 0.2 },
  // 细长款独立保留，不覆盖普通长甲；比例仅用于视觉展示。
  SQUARE_SLENDER_LONG: { aspect: 3.0, tip: 'SQUARE', tipEdgeRatio: 0.84, arch: 0.18, curve: 0.034, baseWidthRatio: 0.84, rootInset: 0.11, tipInset: 0.055 },
  OVAL_SLENDER_LONG: { aspect: 2.8, tip: 'OVAL', tipEdgeRatio: 0.68, arch: 0.2, curve: 0.044, baseWidthRatio: 0.84, rootInset: 0.11, tipInset: 0.24, taperExponent: 2.2 },
};

/**
 * 甲尖收口系数：t=0 是最宽处、t=1 是甲尖，返回该处半宽占最大半宽的比例。
 *
 * <p>各甲型的差别就在这里：方形几乎保持满宽再切角，圆形早收，杏仁/尖形一路收到近点。
 * 所有形状都单调不增且终值等于 tipEdgeRatio（由单测钉住）。
 */
export function tipFactor(tip: TipShape, t: number, tipEdgeRatio: number): number {
  const x = Math.min(Math.max(t, 0), 1);
  const drop = 1 - tipEdgeRatio;
  switch (tip) {
    case 'SQUARE':
      // 保持满宽，靠最后一段切角——"方圆"的手感就在这个 6 次方上
      return 1 - drop * x ** 6;
    case 'COFFIN':
      // 侧壁缓慢收窄，甲尖保留平口
      return 1 - drop * x ** 1.3;
    case 'ROUND':
      // 宽度逐渐收窄，再与横向圆弧相接
      return 1 - drop * x ** 2;
    case 'OVAL':
      return 1 - drop * x ** 1.5;
    case 'ALMOND':
      // 一路收到近点，肩部平滑
      return 1 - drop * x ** 1.15;
    case 'STILETTO':
      // 更接近线性，收到极细的点
      return 1 - drop * x;
    default:
      return 1 - drop * x;
  }
}

/**
 * 沿甲长的半宽（归一化到最大半宽）。
 * u=0 是甲根、u=1 是甲尖；先由 baseWidthRatio 平滑加宽到 WIDEST_AT，再按甲尖形状收口。
 */
export function halfWidthAt(profile: NailProfile, u: number): number {
  const x = Math.min(Math.max(u, 0), 1);
  if (x === 0) return profile.baseWidthRatio;
  if (x <= WIDEST_AT) {
    // WIDEST_AT 是固定的非零常量（0.42），不必防 0 除
    return Math.sqrt(1 - (1 - profile.baseWidthRatio ** 2) * (1 - x / WIDEST_AT) ** 2);
  }
  const t = (x - WIDEST_AT) / (1 - WIDEST_AT);
  if (profile.taperExponent) return 1 - (1 - profile.tipEdgeRatio) * t ** profile.taperExponent;
  return tipFactor(profile.tip, t, profile.tipEdgeRatio);
}

export interface SurfaceOptions {
  /** 甲宽（mm）：决定物理尺寸，甲长按 aspect 推出来。 */
  widthMm?: number;
  /** 沿甲长的分段数（越大越圆滑）。 */
  lengthSegments?: number;
  /** 沿甲宽的分段数（偶数，才能保证中线两侧对称）。 */
  widthSegments?: number;
}

export interface NailSurface {
  /** 顶点位置，xyz 交错；x 横向（±半宽）、y 沿甲长、z 拱度。 */
  positions: Float32Array;
  /** UV：u 沿甲宽（0→1）、v 沿甲长（0→1，甲根到甲尖）。 */
  uvs: Float32Array;
  indices: Uint32Array;
  /** 从 +Z 看逆时针排列的外边界，供薄边与内侧封口复用。 */
  perimeter: Uint32Array;
  /** 物理尺寸（mm），供"按真实甲宽显示"用。 */
  widthMm: number;
  lengthMm: number;
}

export const DEFAULT_LENGTH_SEGMENTS = 32;
export const DEFAULT_WIDTH_SEGMENTS = 24;

/** 圆头用连续弧线封口，方圆/棺形保留中央平口，只柔化两角。 */
function tipInset(profile: NailProfile, across: number): number {
  const x = Math.abs(across);
  const arc = (value: number) => value * value;
  if (profile.tip === 'SQUARE' || profile.tip === 'COFFIN') {
    const cornerStart = profile.cornerStart ?? .72;
    return (profile.tipInset ?? (profile.tip === 'SQUARE' ? .035 : .018)) * arc(Math.max(0, (x - cornerStart) / (1 - cornerStart)));
  }
  const depth = profile.tipInset ?? { ROUND: .2, OVAL: .18, ALMOND: .025, STILETTO: .012 }[profile.tip];
  return depth * arc(x);
}

/** 甲宽 → 甲长（mm）。 */
export function nailLengthMm(profile: NailProfile, widthMm: number): number {
  return widthMm * profile.aspect;
}

/**
 * 生成甲面采样点。
 *
 * <p>坐标口径（**归一化网格，且以甲面中心为原点**）：甲宽恒为 1（x ∈ [−0.5, 0.5]）、
 * 甲长 = aspect（y ∈ [−aspect/2, aspect/2]，甲根在 −、甲尖在 +），z 是拱度。
 * 这样 12 甲型的长短差异直接体现在网格上，调用方按同一个包围盒归一即可；
 * 真实毫米尺寸另由 widthMm/lengthMm 带出（供"按真实甲宽显示"用）。
 *
 * <p>**原点必须在中心**：AR 试戴拿到的位置是"可见指甲的质心"（分割 mask 的质心），
 * 把原点留在甲根就等于把整片甲面沿长轴推出去半张——实测症状就是"甲面伸到指尖外面"。
 *
 * <p>UV 特意让 **u 沿甲宽、v 沿甲长**——AR 试戴要把指甲 mask 当 alphaMap 贴上来，
 * mask 的位图方向必须与 UV 对得上，否则贴片会转 90°。
 */
export function nailSurface(profile: NailProfile, options: SurfaceOptions = {}): NailSurface {
  const widthMm = options.widthMm ?? 12;
  const lengthMm = nailLengthMm(profile, widthMm);
  const lengthSegments = Math.max(2, options.lengthSegments ?? DEFAULT_LENGTH_SEGMENTS);
  // 宽度分段取偶数：奇数会让采样点落不到中线上，两侧不对称
  const rawWidthSegments = Math.max(2, options.widthSegments ?? DEFAULT_WIDTH_SEGMENTS);
  const widthSegments = rawWidthSegments % 2 === 0 ? rawWidthSegments : rawWidthSegments + 1;

  const rows = lengthSegments + 1;
  const columns = widthSegments + 1;
  const positions = new Float32Array(rows * columns * 3);
  const uvs = new Float32Array(rows * columns * 2);
  const aspect = profile.aspect;

  for (let row = 0; row < rows; row += 1) {
    const v = row / lengthSegments;
    const half = halfWidthAt(profile, v);
    for (let column = 0; column < columns; column += 1) {
      const s = column / widthSegments; // 0→1 横向
      const across = s * 2 - 1; // −1→1
      const index = row * columns + column;
      // 横向拱度：中央抬起、两侧落下（抛物线足够像甲面）
      const arch = profile.arch * (1 - across * across);
      // 纵向翘度：甲尖上翘，按甲长比例给，所以也要乘 aspect
      const curve = profile.curve * aspect * v * v;
      positions[index * 3] = across * half * 0.5;
      // 沿长轴以中心为原点：v=0（甲根）落在 −aspect/2
      // 网格两端沿横向弯成弧，消除旧版甲根/圆甲尖的平截口；UV 仍保持原来的 s/v。
      const rootInset = (profile.rootInset ?? .16) * across * across;
      positions[index * 3 + 1] = (v - 0.5) * aspect + rootInset * (1 - v) - tipInset(profile, across) * v;
      positions[index * 3 + 2] = (arch + curve) * 0.5;
      uvs[index * 2] = s;
      uvs[index * 2 + 1] = v;
    }
  }

  const indices = new Uint32Array(lengthSegments * widthSegments * 6);
  let cursor = 0;
  for (let row = 0; row < lengthSegments; row += 1) {
    for (let column = 0; column < widthSegments; column += 1) {
      const a = row * columns + column;
      const b = a + 1;
      const c = a + columns;
      const d = c + 1;
      // 从 +Z 看为逆时针，使正面与甲面拱起方向一致。
      indices[cursor] = a;
      indices[cursor + 1] = b;
      indices[cursor + 2] = c;
      indices[cursor + 3] = b;
      indices[cursor + 4] = d;
      indices[cursor + 5] = c;
      cursor += 6;
    }
  }

  const perimeter = [];
  for (let column = 0; column < widthSegments; column++) perimeter.push(column);
  for (let row = 0; row < lengthSegments; row++) perimeter.push(row * columns + widthSegments);
  for (let column = widthSegments; column > 0; column--) perimeter.push(lengthSegments * columns + column);
  for (let row = lengthSegments; row > 0; row--) perimeter.push(row * columns);
  return { positions, uvs, indices, perimeter: new Uint32Array(perimeter), widthMm, lengthMm };
}

/** 复用正面边界生成内侧与薄边；不改变正面顶点、UV 或 NailSurface 材质契约。 */
export function nailBacking(surface: NailSurface): Pick<NailSurface, 'positions' | 'uvs' | 'indices'> {
  const count = surface.positions.length / 3;
  const edgeCount = surface.perimeter.length;
  const positions = new Float32Array((count + edgeCount * 2) * 3);
  const uvs = new Float32Array((count + edgeCount * 2) * 2);
  positions.set(surface.positions);
  uvs.set(surface.uvs);
  for (let i = 0; i < count; i++) {
    // 展示用相对厚度，甲根更薄；真实规格需要供应商标定。
    const zIndex = i * 3 + 2;
    positions[zIndex] = positions[zIndex]! - (.012 + .01 * surface.uvs[i * 2 + 1]!);
  }
  const indices: number[] = [];
  for (let i = 0; i < surface.indices.length; i += 3) {
    indices.push(surface.indices[i]!, surface.indices[i + 2]!, surface.indices[i + 1]!);
  }
  for (let i = 0; i < edgeCount; i++) {
    const source = surface.perimeter[i]!;
    const top = count + i * 2;
    const bottom = top + 1;
    positions.set(surface.positions.subarray(source * 3, source * 3 + 3), top * 3);
    positions.set(positions.subarray(source * 3, source * 3 + 3), bottom * 3);
    uvs.set(surface.uvs.subarray(source * 2, source * 2 + 2), top * 2);
    uvs.set(surface.uvs.subarray(source * 2, source * 2 + 2), bottom * 2);
    const next = count + ((i + 1) % edgeCount) * 2;
    indices.push(top, bottom, next, next, bottom, next + 1);
  }
  return { positions, uvs, indices: new Uint32Array(indices) };
}

/** 全部甲型都有的合法参数（单测与 UI 都据此断言，避免出现"看起来能用"的错配置）。 */
export function assertProfilesValid(): void {
  for (const model of MODELS) {
    const profile = NAIL_PROFILES[model];
    if (!profile) throw new Error(`甲型 ${model} 缺少参数`);
    if (!(profile.aspect > 0)) throw new Error(`甲型 ${model} 的长宽比非法`);
    if (!(profile.tipEdgeRatio >= 0 && profile.tipEdgeRatio < 1)) {
      throw new Error(`甲型 ${model} 的甲尖收口比例非法`);
    }
    if (!(profile.baseWidthRatio > 0 && profile.baseWidthRatio <= 1)) {
      throw new Error(`甲型 ${model} 的甲根宽度比例非法`);
    }
    if (profile.arch < 0 || profile.curve < 0) throw new Error(`甲型 ${model} 的拱度不能为负`);
    if (profile.taperExponent !== undefined && !(profile.taperExponent > 0)) {
      throw new Error(`甲型 ${model} 的收窄曲线非法`);
    }
  }
}
