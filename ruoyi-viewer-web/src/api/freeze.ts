import { query } from '../query';

export interface FrozenNail {
  index: number;
  score: number;
  box: [number, number, number, number];
  maskWidth: number;
  maskHeight: number;
  maskBits: string;
}
export interface FrozenResult {
  imageWidth: number;
  imageHeight: number;
  nails: FrozenNail[];
  qualityFlags: string[];
}
export interface FrozenTask {
  taskId: string;
  assetId: string;
  status: 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED_FINAL' | 'EXPIRED';
  progress: number;
  sourceSha256: string;
  expiresAt: string;
  result: FrozenResult | null;
  message: string;
}

function validResult(value: unknown): value is FrozenResult {
  if (!value || typeof value !== 'object') return false;
  const r = value as FrozenResult;
  if (![r.imageWidth, r.imageHeight].every(n => Number.isInteger(n) && n >= 128 && n <= 1920)
    || !Array.isArray(r.nails) || r.nails.length !== 5 || !Array.isArray(r.qualityFlags) || r.qualityFlags.length) return false;
  if (new Set(r.nails.map(n => n?.index)).size !== 5) return false;
  return r.nails.every(n => {
    if (!n || !Array.isArray(n.box) || n.box.length !== 4 || !n.box.every(Number.isInteger)
      || n.box[0] < 0 || n.box[1] < 0 || n.box[2] > r.imageWidth || n.box[3] > r.imageHeight
      || n.box[2] <= n.box[0] || n.box[3] <= n.box[1]
      || n.maskWidth !== 256 || n.maskHeight !== 256 || typeof n.maskBits !== 'string'
      || !Number.isFinite(n.score) || !Number.isInteger(n.index) || n.index < 0 || n.index > 4) return false;
    try { return atob(n.maskBits).length === 8192; } catch { return false; }
  });
}

async function request(method: 'GET' | 'POST', suffix: string, signal: AbortSignal, body?: FormData, key?: string): Promise<FrozenTask> {
  const token = query('token');
  if (!token) throw new Error('请从已登录的选款入口进入，再使用定格精修。');
  const headers: Record<string, string> = { 'X-Nail-Token': token };
  if (key) headers['X-Request-Id'] = key;
  const response = await fetch(`${import.meta.env.VITE_API_BASE || '/api'}/open/nail/tryon/freeze-tasks${suffix}`, {
    method, headers, body, signal, cache: 'no-store',
  });
  let envelope: { code?: number; data?: FrozenTask; msg?: string; message?: string };
  try { envelope = await response.json(); } catch {
    throw new Error('定格接口响应异常，请重试或继续实时试戴。');
  }
  if (!response.ok || envelope.code !== 200) {
    if (response.status === 401 || envelope.code === 401) throw new Error('登录已过期，请从选款页重新进入。');
    throw new Error(envelope.msg || envelope.message || '暂时无法完成精修，可继续实时试戴。');
  }
  const task = envelope.data;
  if (!task || typeof task.taskId !== 'string' || !task.taskId || typeof task.assetId !== 'string'
    || !['QUEUED', 'RUNNING', 'DONE', 'FAILED_FINAL', 'EXPIRED'].includes(task.status)
    || typeof task.message !== 'string' || !Number.isFinite(task.progress)
    || typeof task.sourceSha256 !== 'string' || !/^[a-f0-9]{64}$/.test(task.sourceSha256) || typeof task.expiresAt !== 'string'
    || (task.status === 'DONE' && !validResult(task.result))) throw new Error('定格结果格式异常，请重新定格。');
  return task;
}

/** 不设Content-Type：浏览器必须自行带上multipart boundary。 */
export function createFrozenTask(assetId: string, frame: Blob, confirmed: boolean, key: string, signal: AbortSignal): Promise<FrozenTask> {
  if (!confirmed) return Promise.reject(new Error('请先确认上传当前定格帧。'));
  const data = new FormData();
  data.append('assetId', assetId);
  data.append('confirmed', 'true');
  data.append('frame', frame, 'frame.png');
  return request('POST', '', signal, data, key);
}
export function getFrozenTask(id: string, signal: AbortSignal): Promise<FrozenTask> {
  return request('GET', `/${encodeURIComponent(id)}`, signal);
}
