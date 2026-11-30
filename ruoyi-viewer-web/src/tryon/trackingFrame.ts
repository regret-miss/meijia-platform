/** §4 AR-2：关键点和分割必须来自同一图像，不能在 await detect 后再裁已前进的视频。 */
export function createTrackingFrame() {
  const canvas = document.createElement('canvas');
  const context = canvas.getContext('2d');
  if (!context) throw new Error('无法创建追踪帧画布');
  return {
    capture(video: HTMLVideoElement): HTMLCanvasElement {
      if (!(video.videoWidth > 0) || !(video.videoHeight > 0)) throw new Error('视频帧尚未就绪');
      if (canvas.width !== video.videoWidth) canvas.width = video.videoWidth;
      if (canvas.height !== video.videoHeight) canvas.height = video.videoHeight;
      context.drawImage(video, 0, 0);
      return canvas;
    },
  };
}
