import type { HandKeypoints } from './contract';
import type { MaskPose } from './maskPose';
import type { NailPlacement } from './nailPlacement';
import type { RfNail } from './rfNailDecode';

export interface CoverageFrame {
  capturedAt: number;
  mediaTime: number;
  frame: { width: number; height: number };
  points: HandKeypoints;
}

export interface CoverageMesh {
  name: string;
  positions: number[];
  uv1: number[];
  indices: number[];
  matrix: number[];
  sides: number[];
}

interface CoverageTraceInput {
  capture: CoverageFrame & { imagePng: string; matrix: number[] };
  nail: RfNail;
  pose: MaskPose;
  alpha: Uint8Array;
  display: CoverageFrame & {
    imagePng: string;
    overlayPng: string;
    renderedAt: number;
    matrix: number[];
    unfilteredMatrix: number[];
    visible: boolean;
    placement: NailPlacement;
    rendererSize: { width: number; height: number };
  };
  meshes: CoverageMesh[];
  aspect: number;
  mirrored: boolean;
}

/** 诊断只允许显式开启的录制视频；不会随普通 probe 或摄像头会话自动保存。 */
export function coverageTraceEnabled(probe: boolean, enabled: string, video: string): boolean {
  return probe && enabled === '1' && Boolean(video);
}

/** 单次下载的不可变快照；拒绝帧错配，不能把捕获帧关键点当成显示帧关键点。 */
export function makeCoverageTrace(input: CoverageTraceInput) {
  const { capture, display, nail } = input;
  const finite = (values: number[]) => values.every(Number.isFinite);
  const matrix = (values: number[]) => values.length === 16 && finite(values);
  const validFrame = (value: CoverageFrame) => value.frame.width > 0 && value.frame.height > 0
    && finite([value.capturedAt, value.mediaTime, value.frame.width, value.frame.height])
    && Object.values(value.points).every(point => finite([point.x, point.y, point.z]));
  if (!validFrame(capture) || !validFrame(display) || display.capturedAt < capture.capturedAt
    || capture.frame.width !== display.frame.width || capture.frame.height !== display.frame.height
    || !Number.isFinite(display.renderedAt) || display.renderedAt < display.capturedAt) throw new Error('诊断帧配对无效');
  if (![capture.imagePng, display.imagePng, display.overlayPng].every(image => image.startsWith('data:image/png;base64,'))) throw new Error('诊断画面缺失');
  if (!display.visible || !matrix(display.matrix) || !matrix(display.unfilteredMatrix) || !matrix(capture.matrix)
    || !(input.aspect > 0) || !Number.isFinite(input.aspect)) throw new Error('诊断甲片未有效显示');
  if (!Number.isInteger(nail.size) || nail.size <= 0 || nail.mask.length !== nail.size ** 2 || input.alpha.length !== nail.mask.length
    || !nail.mask.every(value => value === 0 || value === 1) || !input.alpha.every(value => value === 0 || value === 1)) throw new Error('诊断遮罩无效');
  if (!input.meshes.length || input.meshes.some(mesh => !mesh.positions.length || mesh.positions.length % 3 !== 0
    || !finite(mesh.positions) || mesh.uv1.length !== mesh.positions.length / 3 * 2 || !finite(mesh.uv1)
    || !matrix(mesh.matrix) || mesh.indices.length % 3 !== 0
    || !mesh.indices.every(index => Number.isInteger(index) && index >= 0 && index < mesh.positions.length / 3))) throw new Error('诊断网格无效');
  return JSON.parse(JSON.stringify({
    version: 1,
    source: 'recorded-video',
    coordinates: 'raw video pixels; model matrix is column-major; screen y = 1 - world y; alpha flipY=true/channel=1',
    capture,
    localization: { ...nail, mask: Array.from(nail.mask), pose: input.pose },
    alpha: { size: nail.size, mask: Array.from(input.alpha), flipY: true, channel: 1 },
    display,
    meshes: input.meshes,
    aspect: input.aspect,
    mirrored: input.mirrored,
    warning: 'RF mask is a prediction, not pixel ground truth. Capture/export overhead excludes this record from performance benchmarks.',
  }));
}
