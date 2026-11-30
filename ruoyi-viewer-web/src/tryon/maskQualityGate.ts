/**
 * 甲面质量闸门（方案 §4 AR-2），用于实时贴合和离线回放。
 *
 * 它把现有的边缘/覆盖率与可选的目标关联检查、
 * 跨帧连续性指标做成纯函数，供离线回放比较误贴过滤规则；关联规则尚未默认启用，须用
 * 真实逐帧真值和真机验收确定参数。
 */

export interface MaskQualityObservation {
  /** mask 前景覆盖率，范围应为 0..1。 */
  coverage: number;
  /** 目标连通域是否触碰裁剪边缘。 */
  touchesBorder: boolean;
  /** 有历史目标时，候选是否与本帧传播轮廓相交；首获省略，不作为语义置信度。 */
  associated?: boolean;
  /** 当前目标连通域像素数，可选；用于跨帧面积变化。 */
  areaPixels?: number;
  /** 上一次已接受连通域像素数，可选。 */
  previousAreaPixels?: number;
  /** 当前 mask 质心（裁剪或视频像素坐标均可，但必须与 predictedCenter 同口径）。 */
  center?: { x: number; y: number };
  /** 由关键点传播得到的预期中心。 */
  predictedCenter?: { x: number; y: number };
}

export interface MaskQualityOptions {
  /** 与 TryonPage 当前闸门一致，默认 0.005。 */
  minCoverage?: number;
  /** 跨帧面积最大允许倍数；Infinity 表示关闭此项。 */
  maxAreaRatio?: number;
  /** 跨帧中心最大允许像素距离；Infinity 表示关闭此项。 */
  maxCenterDriftPx?: number;
}

export type MaskQualityReason =
  | 'invalid-metrics'
  | 'border'
  | 'coverage'
  | 'area-jump'
  | 'center-drift'
  | 'target-lost';

export interface MaskQualityResult {
  accepted: boolean;
  reasons: MaskQualityReason[];
  areaRatio?: number;
  centerDriftPx?: number;
}

const DEFAULT_MIN_COVERAGE = 0.005;

function finitePoint(point: { x: number; y: number } | undefined): boolean {
  return Boolean(point) && Number.isFinite(point!.x) && Number.isFinite(point!.y);
}

/**
 * 评估一份 mask 是否可以进入离线位姿/alpha 对拍。
 * 不做阈值猜测：跨帧阈值必须由调用方显式传入，默认只复现当前线上检查。
 */
export function evaluateMaskQuality(
  observation: MaskQualityObservation,
  options: MaskQualityOptions = {},
): MaskQualityResult {
  const minCoverage = options.minCoverage ?? DEFAULT_MIN_COVERAGE;
  const maxAreaRatio = options.maxAreaRatio ?? Infinity;
  const maxCenterDriftPx = options.maxCenterDriftPx ?? Infinity;
  const reasons: MaskQualityReason[] = [];
  let areaRatio: number | undefined;
  let centerDriftPx: number | undefined;

  if (!Number.isFinite(observation.coverage) || observation.coverage < 0 || observation.coverage > 1) {
    reasons.push('invalid-metrics');
  }
  if (observation.touchesBorder) reasons.push('border');
  if (observation.associated === false) reasons.push('target-lost');
  if (Number.isFinite(observation.coverage) && observation.coverage < minCoverage) reasons.push('coverage');

  if (observation.areaPixels !== undefined || observation.previousAreaPixels !== undefined) {
    if (!(Number.isFinite(observation.areaPixels) && Number.isFinite(observation.previousAreaPixels)) || observation.previousAreaPixels! <= 0 || observation.areaPixels! <= 0) {
      reasons.push('invalid-metrics');
    } else {
      areaRatio = observation.areaPixels! / observation.previousAreaPixels!;
      if (Number.isFinite(maxAreaRatio)) {
        const reciprocal = 1 / maxAreaRatio;
        if (areaRatio > maxAreaRatio || areaRatio < reciprocal) reasons.push('area-jump');
      }
    }
  }

  if (observation.center !== undefined || observation.predictedCenter !== undefined) {
    if (!finitePoint(observation.center) || !finitePoint(observation.predictedCenter)) {
      reasons.push('invalid-metrics');
    } else {
      const dx = observation.center!.x - observation.predictedCenter!.x;
      const dy = observation.center!.y - observation.predictedCenter!.y;
      centerDriftPx = Math.hypot(dx, dy);
      if (Number.isFinite(maxCenterDriftPx) && centerDriftPx > maxCenterDriftPx) reasons.push('center-drift');
    }
  }

  return { accepted: reasons.length === 0, reasons, areaRatio, centerDriftPx };
}
