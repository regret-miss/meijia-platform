/**
 * AR 实时测量的纯逻辑（方案 §5.2 FAST 档 / §5.5 P1）：参照物校准 + 关键点尺度传播。
 *
 * <p>**口径红线（§5.3）**：这里的毫米是**端侧预估**（FAST 档口径 ±1.5~2mm 量级），只用于实时参考，
 * 不进订单、不做任何业务写入；正式尺寸仍走 `/measure` 的后端链——`pixelsPerMM` 的唯一权威来源在后端。
 * 页面必须把读数标成"参考/预估"，不能让它看起来像已确认尺寸。
 *
 * <p>为什么需要"传播"：校准只在**那一刻的物距**成立。用户把手往镜头前挪一点，同一个指甲在画面里
 * 就变大了，直接沿用旧的 pixelsPerMM 会量出偏大的毫米。手部自身是一个已知刚性的尺度参照——
 * 掌长（wrist→middle_mcp）随物距等比变化，所以用它的比例把校准值延续到当前帧。
 *
 * <p>纯函数、不碰 DOM（见 test/arMeasure.test.mjs）。
 */

export interface VideoPoint {
  x: number;
  y: number;
}

/**
 * 校准结果：校准那一刻，1mm 对应多少视频像素。
 * `referenceSpanPx` 是当时的手部跨度，用于之后按比例延续（见模块注释）。
 */
export interface ArCalibration {
  pixelsPerMm: number;
  referenceSpanPx: number;
  knownMm: number;
}

/** 尺度传播用的关键点对：掌根 → 中指掌指关节（掌长）。 */
export const SPAN_FROM = 'wrist';
export const SPAN_TO = 'middle_mcp';

/**
 * 传播比例的可信区间。超出说明跟踪跳了、手离得太远/太近，或关键点被遮挡——
 * 这时宁可不出数（返回 null 让界面显示"再稳一下"），也不要给一个看起来正常的错数。
 */
export const SPAN_RATIO_MIN = 0.5;
export const SPAN_RATIO_MAX = 2;

/** 校准线段的像素下限：太短的线段会把 pixelsPerMm 放大到不可用（分母抖动被线性放大）。 */
export const MIN_CALIBRATION_PX = 40;
/** 参照物长度的合法区间（与后端 HandProfileTypes 的 1~300mm 同口径）。 */
export const MIN_KNOWN_MM = 1;
export const MAX_KNOWN_MM = 300;

/** 两点在**视频像素**下的距离。必须乘上帧宽/帧高：归一化坐标是各向异性的（x 除以宽、y 除以高）。 */
export function spanPx(
  from: VideoPoint,
  to: VideoPoint,
  videoWidth: number,
  videoHeight: number,
): number {
  if (!(videoWidth > 0) || !(videoHeight > 0)) return 0;
  return Math.hypot((to.x - from.x) * videoWidth, (to.y - from.y) * videoHeight);
}

/** 视频像素 → 归一化坐标（x 除以帧宽、y 除以帧高）。 */
export function normalizedFromVideo(
  point: VideoPoint,
  frame: { width: number; height: number },
): VideoPoint {
  if (!(frame.width > 0) || !(frame.height > 0)) return { x: 0, y: 0 };
  return { x: point.x / frame.width, y: point.y / frame.height };
}

/**
 * 用"参照物上拖出的两点 + 已知长度"做一次校准。
 *
 * <p>**两点是归一化坐标**（与关键点同口径）——`spanPx` 会各自乘以帧宽/帧高还原成像素。
 * 而点选回调拿到的是 `overlayToVideo` 的**像素**结果，两者不能直接混用：把像素点喂进来
 * 等于又乘了一次帧尺寸（720 倍），pixelsPerMM 会大到把甲宽算成 0.04mm。
 *
 * <p>线段太短、长度非法、跨度为 0（关键点没跟上）都返回 null，由调用方提示用户重标。
 */
export function calibrate(
  from: VideoPoint,
  to: VideoPoint,
  knownMm: number,
  referenceSpanPx: number,
  videoWidth: number,
  videoHeight: number,
): ArCalibration | null {
  const lengthPx = spanPx(from, to, videoWidth, videoHeight);
  if (!(lengthPx >= MIN_CALIBRATION_PX)) return null;
  if (!(knownMm >= MIN_KNOWN_MM && knownMm <= MAX_KNOWN_MM)) return null;
  if (!(referenceSpanPx > 0)) return null;
  return {
    pixelsPerMm: lengthPx / knownMm,
    referenceSpanPx,
    knownMm,
  };
}

/**
 * 当前帧的 pixelsPerMm = 校准值 × (当前掌长 / 校准时掌长)。
 *
 * <p>比例超出可信区间时返回 null：这不是"算不出来"，而是"这一刻不该出数"。
 */
export function pixelsPerMmAt(calibration: ArCalibration, spanNowPx: number): number | null {
  const reference = calibration.referenceSpanPx;
  if (!(reference > 0) || !(spanNowPx > 0)) return null;
  const ratio = spanNowPx / reference;
  if (ratio < SPAN_RATIO_MIN || ratio > SPAN_RATIO_MAX) return null;
  return calibration.pixelsPerMm * ratio;
}

/** 像素 → 毫米。 */
export function mmFromPixels(px: number, pixelsPerMm: number | null): number | null {
  if (pixelsPerMm === null || !(pixelsPerMm > 0) || !Number.isFinite(px)) return null;
  return px / pixelsPerMm;
}

/** 甲面尺寸（毫米）。`frame` 是视频帧尺寸——maskPose 的长归一化到帧宽、宽归一化到帧高。 */
export interface NailSizeMm {
  widthMm: number | null;
  lengthMm: number | null;
}

export function nailSizeMm(
  pose: { width: number; length: number },
  frame: { width: number; height: number },
  pixelsPerMm: number | null,
): NailSizeMm {
  return {
    widthMm: mmFromPixels(pose.width * frame.height, pixelsPerMm),
    lengthMm: mmFromPixels(pose.length * frame.width, pixelsPerMm),
  };
}

/**
 * 显示坐标（相对叠加画布的 CSS 像素）→ 视频像素。
 *
 * <p>叠加画布是按 `object-fit: cover` 的换算铺在视频显示区上的（见 TryonPage.fitOverlay），
 * 所以画布内坐标与视频像素是**线性满铺**关系；镜像时 x 要翻过来——不翻的话校准点会左右反，
 * 算出来的长度虽然一样（对称），但标记会画在手外面的另一侧。
 */
export function overlayToVideo(
  point: { x: number; y: number },
  size: { width: number; height: number },
  video: { width: number; height: number },
  mirrored: boolean,
): VideoPoint | null {
  if (!(size.width > 0) || !(size.height > 0) || !(video.width > 0) || !(video.height > 0)) {
    return null;
  }
  const x = (point.x / size.width) * video.width;
  const y = (point.y / size.height) * video.height;
  return { x: mirrored ? video.width - x : x, y };
}

/** 视频像素 → 显示坐标（相对叠加画布的 CSS 像素）。`overlayToVideo` 的逆，用来把校准线画回去。 */
export function videoToOverlay(
  point: VideoPoint,
  size: { width: number; height: number },
  video: { width: number; height: number },
  mirrored: boolean,
): { x: number; y: number } | null {
  if (!(size.width > 0) || !(size.height > 0) || !(video.width > 0) || !(video.height > 0)) {
    return null;
  }
  const x = mirrored ? video.width - point.x : point.x;
  return { x: (x / video.width) * size.width, y: (point.y / video.height) * size.height };
}

export interface Stability {
  samples: number;
  /** 最近若干个读数极差（mm）。 */
  spreadMm: number;
  /** 样本够多且极差在容差内才算稳。 */
  stable: boolean;
}

/**
 * 读数稳定度：AR 读数是逐帧算的，抖动大时应当提示"再稳一下"而不是把跳动的数字当结论。
 * 用极差（max−min）而不是标准差——用户能理解"最近这几个数差多少"，而且它对单个离群值更敏感。
 */
export function stabilityOf(
  recent: number[],
  options: { toleranceMm?: number; minSamples?: number; window?: number } = {},
): Stability {
  const toleranceMm = options.toleranceMm ?? 0.3;
  const minSamples = options.minSamples ?? 5;
  const window = options.window ?? 12;
  const samples = recent.filter((value) => Number.isFinite(value)).slice(-window);
  if (samples.length < 2) {
    return { samples: samples.length, spreadMm: 0, stable: false };
  }
  const spreadMm = Math.max(...samples) - Math.min(...samples);
  return {
    samples: samples.length,
    spreadMm: Number(spreadMm.toFixed(2)),
    stable: samples.length >= minSamples && spreadMm <= toleranceMm,
  };
}

/** 稳定度提示文案（页面直接用，避免两处各写一套措辞）。 */
export function stabilityHint(stability: Stability, hasCalibration: boolean): string {
  if (!hasCalibration) return '先在银行卡/硬币上点两端做一次标定';
  if (stability.samples < 2) return '把手放稳，正在读数…';
  if (!stability.stable) return `读数还在跳（±${(stability.spreadMm / 2).toFixed(1)}mm），再稳一下`;
  return '读数已稳定';
}
