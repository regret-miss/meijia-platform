export interface ImageSize { width: number; height: number }

/** 与 CSS object-fit:cover 一致，在源图像素中取当前可见区域。 */
export function coverCrop(source: ImageSize, viewport: ImageSize) {
  if (![source.width, source.height, viewport.width, viewport.height].every(v => Number.isFinite(v) && v > 0)) {
    throw new Error('画面尚未就绪，请稍后再保存。');
  }
  const aspect = viewport.width / viewport.height;
  const width = Math.min(source.width, source.height * aspect);
  const height = width / aspect;
  return { x: (source.width - width) / 2, y: (source.height - height) / 2, width, height };
}

/** 只组合画面到本地Canvas，不包含界面控件或测量读数。 */
export function composeTryonFrame(video: HTMLVideoElement | HTMLCanvasElement, overlay: HTMLCanvasElement, viewport: ImageSize, mirror: boolean, overlayFraction = 1): HTMLCanvasElement {
  const sourceSize = 'videoWidth' in video ? { width: video.videoWidth, height: video.videoHeight } : video;
  const visible = coverCrop(sourceSize, viewport);
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.round(visible.width));
  canvas.height = Math.max(1, Math.round(visible.height));
  const context = canvas.getContext('2d');
  if (!context) throw new Error('当前设备无法保存画面，请尝试系统截图。');
  const draw = (source: CanvasImageSource, crop: ReturnType<typeof coverCrop>) => {
    context.save();
    if (mirror) { context.translate(canvas.width, 0); context.scale(-1, 1); }
    context.drawImage(source, crop.x, crop.y, crop.width, crop.height, 0, 0, canvas.width, canvas.height);
    context.restore();
  };
  draw(video, visible);
  context.save();
  context.beginPath();
  context.rect(0, 0, canvas.width * Math.max(0, Math.min(1, overlayFraction)), canvas.height);
  context.clip();
  draw(overlay, coverCrop(overlay, viewport));
  context.restore();
  return canvas;
}
