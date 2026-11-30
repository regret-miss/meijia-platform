import { newRequestId, type Finger, type Side } from './handProfile';
import { query } from '../query';

/** 消费者会话请求头名，后端 ConsumerSessions.TOKEN_HEADER 固定为 X-Nail-Token。 */
const AUTH_HEADER = 'X-Nail-Token';

/** 测量模式（后端 MeasureTypes.Mode）。端侧页只用得到 MANUAL 与 HIGH_PRECISION。 */
export type MeasureMode = 'MANUAL' | 'HIGH_PRECISION' | 'FAST';
export type MeasureStatus = 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED_FINAL';

/**
 * 用户拖出的已知长度线段，坐标是**应用 EXIF 方向后的原图像素坐标**（§5.4 坐标契约）。
 * 后端拿它算 pixelsPerMM——换算唯一入口在后端，前端只提交坐标。
 */
export interface Calibration {
  x1: number;
  y1: number;
  x2: number;
  y2: number;
  knownMm: number;
}

export interface SizeInput {
  finger: Finger;
  widthMm: number;
  lengthMm: number;
}

export interface NailView {
  index: number;
  score: number;
  /** 原图像素 xyxy。 */
  box: [number, number, number, number];
  widthPx: number;
  lengthPx: number;
  angleDeg: number;
  /** 未标定时为 null——后端不给毫米。 */
  widthMm: number | null;
  lengthMm: number | null;
  maskWidth: number;
  maskHeight: number;
  /** 框内 mask 的行优先位图，base64（每字节 8 像素，低位在前）。 */
  maskBits: string;
  maskAreaPx: number;
}

export interface MeasureResult {
  imageWidth: number;
  imageHeight: number;
  pixelsPerMm: number | null;
  needsCalibration: boolean;
  flags: string[];
  nails: NailView[];
}

export interface MeasureTaskView {
  taskId: string;
  /** 字符串：后端把 Long 序列化成字符串就是为了避开 JS 精度（见 requireNumericId）。 */
  photoId: string;
  mode: MeasureMode;
  status: MeasureStatus;
  progress: number;
  /** 完成任务时是 MeasureResult 的 JSON 字符串，否则 null。 */
  resultJson: string | null;
  confirmedJson: string | null;
  confirmedAt: string | null;
  canRetry: boolean;
  message: string;
  createdAt: string | null;
}

interface ApiResult<T> {
  code: number;
  data: T;
  message?: string;
  requestId?: string;
}

function baseUrl() {
  return import.meta.env.VITE_API_BASE || '/api';
}

function authHeaders(requestId?: string): Record<string, string> {
  const token = query('token');
  const headers: Record<string, string> = { 'X-Request-Id': requestId ?? newRequestId() };
  if (token) headers[AUTH_HEADER] = token;
  return headers;
}

function sessionExpired(): Error {
  return new Error('登录已过期，请从小程序重新进入本页');
}

async function call<T>(
  method: 'GET' | 'POST',
  path: string,
  body?: unknown,
  requestId?: string,
): Promise<T> {
  const headers = authHeaders(requestId);
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  let response: Response;
  try {
    response = await fetch(`${baseUrl()}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      cache: 'no-store',
    });
  } catch (error) {
    throw new Error(`网络请求失败（${error instanceof Error ? error.message : String(error)}）`);
  }
  if (response.status === 401) throw sessionExpired();
  const text = await response.text();
  let payload: ApiResult<T> | null = null;
  try {
    payload = text ? (JSON.parse(text) as ApiResult<T>) : null;
  } catch {
    payload = null;
  }
  if (!payload) {
    throw new Error(response.ok ? '接口响应格式异常' : `接口返回 ${response.status}`);
  }
  if (payload.code === 401) throw sessionExpired();
  if (payload.code !== 200) throw new Error(payload.message || `接口返回 ${payload.code}`);
  return payload.data;
}

/** 建测量任务（异步）。同一 X-Request-Id 幂等：重复调用返回同一任务。 */
export function createMeasureTask(
  photoId: string,
  mode: MeasureMode,
  calibration: Calibration | null,
  requestId?: string,
): Promise<MeasureTaskView> {
  return call<MeasureTaskView>('POST', '/open/nail/tryon/measure', { photoId, mode, calibration }, requestId);
}

export function getMeasureTask(taskId: string): Promise<MeasureTaskView> {
  return call<MeasureTaskView>('GET', `/open/nail/tryon/measure/${encodeURIComponent(taskId)}`);
}

/** 确认：advisory → 用户确认态。确认后才算"这组尺寸被用户认可过"。 */
export function confirmMeasureTask(
  taskId: string,
  sizes: SizeInput[],
  requestId?: string,
): Promise<MeasureTaskView> {
  return call<MeasureTaskView>('POST', '/open/nail/tryon/measure/confirm', { taskId, sizes }, requestId);
}

/** 解析 resultJson；后端契约变化时这里会抛错，让页面显式看到而不是静默空白。 */
export function parseResult(task: MeasureTaskView): MeasureResult | null {
  if (!task.resultJson) return null;
  const parsed = JSON.parse(task.resultJson) as MeasureResult;
  return parsed;
}

/** 轮询到终态（DONE / FAILED_FINAL）。后端是 500ms 轮询的异步任务，UI 侧放宽到 1s。 */
export async function waitForMeasure(
  taskId: string,
  options: { intervalMs?: number; timeoutMs?: number; signal?: AbortSignal } = {},
): Promise<MeasureTaskView> {
  const interval = options.intervalMs ?? 1000;
  const deadline = Date.now() + (options.timeoutMs ?? 60000);
  for (;;) {
    if (options.signal?.aborted) throw new Error('已取消');
    const task = await getMeasureTask(taskId);
    if (task.status === 'DONE' || task.status === 'FAILED_FINAL') return task;
    if (Date.now() > deadline) throw new Error('测量超时，请稍后在档案里查看结果');
    await new Promise((resolve) => setTimeout(resolve, interval));
  }
}

/** 测量用的照片来源：手部档案里已上传的某一侧照片。 */
export type MeasureSide = Side;