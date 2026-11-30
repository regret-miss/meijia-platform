/**
 * 手部照片的前端归一化（方案 §5.4）：应用 EXIF 方向 → 画布重绘 → JPEG 重编码。
 * 画布输出天然不带 EXIF（含 GPS），与后端"重编码去元数据"是同一口径的两道保险。
 */

/** §5.4 压缩红线：长边 ≥2000px、quality ≥0.85（这里 0.9，给二次压缩留余量）。 */
export const MIN_LONG_EDGE = 2000;
export const JPEG_QUALITY = 0.9;
/**
 * 重编码时的长边上限。手机直出常见 3000~4000px，原尺寸重编码后单张常 3~6MB：
 * 移动网络下要传十几秒，离后端 10MB 上限也不远。等比缩到 2400 既不踩 §5.4 的 2000px 红线，
 * 又能在"像素面积减半以上"的同时保住指甲边缘（RF-DETR 推理侧另有 312×312 缩放，2000px 以上足够）。
 */
export const MAX_LONG_EDGE = 2400;
/** 后端 HandPhotoImage.MAX_BYTES，超了会被判 HAND_PROFILE_INPUT_INVALID。 */
export const MAX_UPLOAD_BYTES = 10 * 1024 * 1024;

/** 模糊检测在缩略图上做（长图逐像素太慢，降采样后梯度方差仍能区分清晰/糊）。 */
export const SHARPNESS_SAMPLE_EDGE = 320;
/**
 * 梯度方差下限。数量级来自"清晰手部特写 vs 运动模糊"的经验差距，
 * 具体阈值等 §5.4 真机标定后回填——现在只做"偏模糊"提示，不阻断上传。
 */
export const SHARPNESS_FLOOR = 40;

export interface PreparedPhoto {
  blob: Blob;
  width: number;
  height: number;
  longEdge: number;
  /** 上传体的长边是否被缩过（缩过就在页面上说明，用户才不会以为照片被"弄糊了"）。 */
  scaled: boolean;
  /** 原图长边（缩放前的），用于提示"原图太小"这类结论。 */
  sourceLongEdge: number;
  /** 梯度方差，越大越清晰；仅用于给用户提示 */
  sharpness: number;
  /** 建议性提示（不阻断）：长边不足 / 偏模糊 */
  warnings: string[];
  /** 结论：OK=可以直接用；CHECK=能用但建议重拍（对应 warnings 非空）。 */
  verdict: 'OK' | 'CHECK';
}

/**
 * 重编码用的目标尺寸：只缩不放（放大会糊且没有信息量），且只在超过 MAX_LONG_EDGE 时缩。
 * 纯函数，便于单测；canvas 侧的 drawImage 按它给的尺寸绘制。
 */
export function targetSize(
  width: number,
  height: number,
): { width: number; height: number; scaled: boolean } {
  const longEdge = Math.max(width, height);
  if (!(longEdge > MAX_LONG_EDGE)) return { width, height, scaled: false };
  const scale = MAX_LONG_EDGE / longEdge;
  return {
    width: Math.max(1, Math.round(width * scale)),
    height: Math.max(1, Math.round(height * scale)),
    scaled: true,
  };
}

/**
 * 梯度方差（Tenengrad 的简化版）：一阶中心差分绝对值的方差。
 * 平坦区域趋近 0，边缘越多越强，越大越清晰。
 */
export function sharpnessOf(
  gray: Uint8ClampedArray,
  width: number,
  height: number,
): number {
  if (width < 3 || height < 3) return 0;
  let sum = 0;
  let sumSquares = 0;
  let count = 0;
  for (let y = 1; y < height - 1; y += 1) {
    for (let x = 1; x < width - 1; x += 1) {
      const index = y * width + x;
      const dx = gray[index + 1] - gray[index - 1];
      const dy = gray[index + width] - gray[index - width];
      const magnitude = Math.abs(dx) + Math.abs(dy);
      sum += magnitude;
      sumSquares += magnitude * magnitude;
      count += 1;
    }
  }
  if (!count) return 0;
  const mean = sum / count;
  return sumSquares / count - mean * mean;
}

interface Decoded {
  source: CanvasImageSource;
  width: number;
  height: number;
  dispose(): void;
}

function loadImage(url: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error('照片解码失败，请改用相机直出的 JPEG'));
    image.src = url;
  });
}

async function decode(file: File): Promise<Decoded> {
  if (typeof createImageBitmap === 'function') {
    try {
      const bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' });
      return {
        source: bitmap,
        width: bitmap.width,
        height: bitmap.height,
        dispose: () => bitmap.close(),
      };
    } catch {
      // 旧 WebView 不认 imageOrientation 选项，退回 <img>（现代内核同样自动应用方向）
    }
  }
  const url = URL.createObjectURL(file);
  try {
    const image = await loadImage(url);
    return {
      source: image,
      width: image.naturalWidth,
      height: image.naturalHeight,
      dispose: () => URL.revokeObjectURL(url),
    };
  } catch (error) {
    URL.revokeObjectURL(url);
    throw error;
  }
}

function context2d(canvas: HTMLCanvasElement): CanvasRenderingContext2D {
  const context = canvas.getContext('2d');
  if (!context) throw new Error('当前环境不支持画布，无法处理照片');
  return context;
}

function grayOf(
  context: CanvasRenderingContext2D,
  width: number,
  height: number,
): Uint8ClampedArray {
  const { data } = context.getImageData(0, 0, width, height);
  const gray = new Uint8ClampedArray(width * height);
  for (let index = 0; index < gray.length; index += 1) {
    const base = index * 4;
    gray[index] = 0.299 * data[base] + 0.587 * data[base + 1] + 0.114 * data[base + 2];
  }
  return gray;
}

function toJpeg(canvas: HTMLCanvasElement): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (blob) => (blob ? resolve(blob) : reject(new Error('JPEG 导出失败'))),
      'image/jpeg',
      JPEG_QUALITY,
    );
  });
}

/** 读入用户选的照片，输出可直接上传的 JPEG blob 与拍摄提示。 */
export async function prepareHandPhoto(file: File): Promise<PreparedPhoto> {
  const decoded = await decode(file);
  try {
    if (!decoded.width || !decoded.height) throw new Error('照片尺寸异常，请重新拍摄');

    const sourceLongEdge = Math.max(decoded.width, decoded.height);
    const target = targetSize(decoded.width, decoded.height);
    const canvas = document.createElement('canvas');
    canvas.width = target.width;
    canvas.height = target.height;
    const context = context2d(canvas);
    if (target.scaled) context.imageSmoothingQuality = 'high';
    context.drawImage(decoded.source, 0, 0, target.width, target.height);
    const blob = await toJpeg(canvas);

    // 模糊检测：缩略图上取灰度，成本与照片分辨率无关
    const longEdge = Math.max(target.width, target.height);
    const scale = Math.min(1, SHARPNESS_SAMPLE_EDGE / longEdge);
    const sampleWidth = Math.max(3, Math.round(target.width * scale));
    const sampleHeight = Math.max(3, Math.round(target.height * scale));
    const sample = document.createElement('canvas');
    sample.width = sampleWidth;
    sample.height = sampleHeight;
    const sampleContext = context2d(sample);
    sampleContext.drawImage(decoded.source, 0, 0, sampleWidth, sampleHeight);
    const sharpness = sharpnessOf(
      grayOf(sampleContext, sampleWidth, sampleHeight),
      sampleWidth,
      sampleHeight,
    );

    const warnings: string[] = [];
    // "建议重拍"只由真会影响测量的两条决定；压缩说明是"我们做了什么"，不是用户的错
    let retake = false;
    // 判据看原图：缩到 2400 是正常的，拿缩放后的尺寸判"太小"会误报
    if (sourceLongEdge < MIN_LONG_EDGE) {
      warnings.push(`长边 ${sourceLongEdge}px 低于 ${MIN_LONG_EDGE}px 红线，建议用相机原图重拍`);
      retake = true;
    }
    if (sharpness < SHARPNESS_FLOOR) {
      warnings.push('画面偏模糊，建议在自然光下放稳手机重拍');
      retake = true;
    }
    if (target.scaled) {
      warnings.push(`已按长边 ${MAX_LONG_EDGE}px 压缩后上传（原图 ${sourceLongEdge}px）`);
    }
    return {
      blob,
      width: target.width,
      height: target.height,
      longEdge,
      scaled: target.scaled,
      sourceLongEdge,
      sharpness,
      warnings,
      verdict: retake ? 'CHECK' : 'OK',
    };
  } finally {
    decoded.dispose();
  }
}