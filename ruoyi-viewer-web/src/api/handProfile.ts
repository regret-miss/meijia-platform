import { query } from '../query';

/** 消费者会话请求头名，后端 ConsumerSessions.TOKEN_HEADER 固定为 X-Nail-Token。 */
const AUTH_HEADER = 'X-Nail-Token';

export type Side = 'LEFT' | 'RIGHT';
export type MeasurementSource = 'KIT' | 'STORE';
export type Finger =
  | 'LEFT_THUMB'
  | 'LEFT_INDEX'
  | 'LEFT_MIDDLE'
  | 'LEFT_RING'
  | 'LEFT_LITTLE'
  | 'RIGHT_THUMB'
  | 'RIGHT_INDEX'
  | 'RIGHT_MIDDLE'
  | 'RIGHT_RING'
  | 'RIGHT_LITTLE';

export interface HandSize {
  finger: Finger;
  widthMm: number;
  lengthMm: number;
}

export interface MeasurementInput {
  version: number;
  source: MeasurementSource;
  sizes: HandSize[];
}

export interface PhotoView {
  id: string;
  side: Side;
  sha256: string;
  bytes: number;
  width: number;
  height: number;
  /** 后端 HandPhotoImage 的抽样判断：LOW_LIGHT / HIGH_LIGHT / CHECK_ALL_FIVE_FINGERS */
  qualityHint: string;
}

export interface ProfileView {
  id: string;
  status: string;
  version: number;
  measurementId: string | null;
  sizes: HandSize[];
  candidateVersionId: string | null;
  confirmedVersionId: string | null;
  photos: PhotoView[];
}

export interface Snapshot {
  profileId: string;
  measurementId: string | null;
  calibrationId: string | null;
  source: string | null;
  sizes: HandSize[];
  photoIds: string[];
}

export interface VersionView {
  id: string;
  revision: number;
  confirmed: boolean;
  snapshotHash: string;
  snapshot: Snapshot;
}

/** 十指顺序与中文名（后端 Finger 枚举全部取值），录入表按这个顺序展示。 */
export const FINGERS: Array<{ finger: Finger; label: string; side: Side }> = [
  { finger: 'LEFT_THUMB', label: '左拇指', side: 'LEFT' },
  { finger: 'LEFT_INDEX', label: '左食指', side: 'LEFT' },
  { finger: 'LEFT_MIDDLE', label: '左中指', side: 'LEFT' },
  { finger: 'LEFT_RING', label: '左无名指', side: 'LEFT' },
  { finger: 'LEFT_LITTLE', label: '左小指', side: 'LEFT' },
  { finger: 'RIGHT_THUMB', label: '右拇指', side: 'RIGHT' },
  { finger: 'RIGHT_INDEX', label: '右食指', side: 'RIGHT' },
  { finger: 'RIGHT_MIDDLE', label: '右中指', side: 'RIGHT' },
  { finger: 'RIGHT_RING', label: '右无名指', side: 'RIGHT' },
  { finger: 'RIGHT_LITTLE', label: '右小指', side: 'RIGHT' },
];

interface ApiResult<T> {
  code: number;
  data: T;
  message?: string;
}

function baseUrl() {
  return import.meta.env.VITE_API_BASE || '/api';
}

/**
 * 写接口的幂等键。后端 NailRequestIds 要求 16~64 位 `[A-Za-z0-9_-]`，
 * 缺失或不合法直接判 REQUEST_ID_INVALID，所以每个写请求都要带。
 */
export function newRequestId(): string {
  const uuid =
    typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `${Date.now().toString(16)}${Math.random().toString(16).slice(2, 12)}`;
  return uuid.replace(/-/g, '');
}

function authHeaders(): Record<string, string> {
  const token = query('token');
  return token ? { [AUTH_HEADER]: token } : {};
}

function sessionExpired(): Error {
  return new Error('登录已过期，请从小程序重新进入本页');
}

/** 解析后端统一信封；失败一律抛出可直接展示给用户的错误。 */
function parseEnvelope<T>(status: number, text: string): T {
  let payload: ApiResult<T> | null = null;
  try {
    payload = text ? (JSON.parse(text) as ApiResult<T>) : null;
  } catch {
    payload = null;
  }
  if (!payload) {
    throw new Error(status >= 200 && status < 300 ? '接口响应格式异常' : `接口返回 ${status}`);
  }
  if (payload.code === 401) throw sessionExpired();
  if (payload.code !== 200) {
    throw new Error(payload.message || `接口返回 ${payload.code}`);
  }
  return payload.data;
}

async function call<T>(
  method: 'GET' | 'POST' | 'DELETE',
  path: string,
  options: { body?: unknown; requestId?: string } = {},
): Promise<T> {
  const headers = authHeaders();
  // 后端拦截器：GET/HEAD/OPTIONS 缺 X-Request-Id 时会自动补一个，写方法则直接拒绝
  if (method !== 'GET') headers['X-Request-Id'] = options.requestId ?? newRequestId();
  let body: BodyInit | undefined;
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(options.body);
  }

  let response: Response;
  try {
    response = await fetch(`${baseUrl()}${path}`, {
      method,
      headers,
      body,
      cache: 'no-store',
    });
  } catch (error) {
    throw new Error(`网络请求失败（${error instanceof Error ? error.message : String(error)}）`);
  }
  if (response.status === 401) throw sessionExpired();
  return parseEnvelope<T>(response.status, await response.text());
}

/**
 * 表单上传单独走 XHR：`fetch` 至今没有上传进度事件，而手机照片是这条链上最大的一次请求
 * （真机 4G 下几 MB 常要十几秒），没有进度用户会以为卡死。其余接口继续用 fetch。
 */
function upload<T>(
  path: string,
  form: FormData,
  requestId: string | undefined,
  onProgress?: (fraction: number) => void,
): Promise<T> {
  const headers = authHeaders();
  headers['X-Request-Id'] = requestId ?? newRequestId();
  return new Promise<T>((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open('POST', `${baseUrl()}${path}`);
    for (const [key, value] of Object.entries(headers)) xhr.setRequestHeader(key, value);
    xhr.upload.onprogress = (event) => {
      if (onProgress && event.lengthComputable && event.total > 0) {
        onProgress(event.loaded / event.total);
      }
    };
    xhr.onerror = () => reject(new Error('上传中断（网络不稳定），可再试一次'));
    xhr.ontimeout = () => reject(new Error('上传超时，可再试一次'));
    xhr.onload = () => {
      try {
        resolve(parseEnvelope<T>(xhr.status, xhr.responseText ?? ''));
      } catch (error) {
        reject(error);
      }
    };
    xhr.send(form);
  });
}

/** 当前消费者档案；从未建过档时后端返回 data=null。 */
export function currentProfile(): Promise<ProfileView | null> {
  return call<ProfileView | null>('GET', '/open/nail/hand-profiles/current');
}

/** 建档是幂等的：重复调用只会返回既有档案（后端按 requestId 去重）。 */
export function createProfile(requestId?: string): Promise<ProfileView> {
  return call<ProfileView>('POST', '/open/nail/hand-profiles', { requestId });
}

/** 上传手部照片：side/version 走 query，文件字段名 file（后端会重编码剥离 EXIF）。 */
export function uploadHandPhoto(
  profileId: string,
  side: Side,
  version: number,
  photo: Blob,
  requestId?: string,
  onProgress?: (fraction: number) => void,
): Promise<ProfileView> {
  const form = new FormData();
  form.append('file', photo, `hand-${side.toLowerCase()}.jpg`);
  return upload<ProfileView>(
    `/open/nail/hand-profiles/${profileId}/photos?side=${side}&version=${version}`,
    form,
    requestId,
    onProgress,
  );
}

export function deleteHandPhoto(
  profileId: string,
  side: Side,
  version: number,
  requestId?: string,
): Promise<ProfileView> {
  return call<ProfileView>(
    'DELETE',
    `/open/nail/hand-profiles/${profileId}/photos/${side}`,
    { body: { version }, requestId },
  );
}

export function submitMeasurement(
  profileId: string,
  input: MeasurementInput,
  requestId?: string,
): Promise<ProfileView> {
  return call<ProfileView>('POST', `/open/nail/hand-profiles/${profileId}/measurements`, {
    body: input,
    requestId,
  });
}

export function submitProfile(
  profileId: string,
  version: number,
  requestId?: string,
): Promise<ProfileView> {
  return call<ProfileView>('POST', `/open/nail/hand-profiles/${profileId}/submit`, {
    body: { version },
    requestId,
  });
}

export function getProfileVersion(versionId: string): Promise<VersionView> {
  return call<VersionView>(
    'GET',
    `/open/nail/hand-profile-versions/${encodeURIComponent(versionId)}`,
  );
}

export function confirmProfileVersion(
  versionId: string,
  version: number,
  requestId?: string,
): Promise<VersionView> {
  return call<VersionView>(
    'POST',
    `/open/nail/hand-profile-versions/${encodeURIComponent(versionId)}/confirm`,
    { body: { version }, requestId },
  );
}

/**
 * 手部照片是私有对象（GET /hand-photos/{id} 要会话头），<img> 带不了自定义头，
 * 只能 fetch 成 blob 再转 object URL；调用方负责 revokeObjectURL。
 */
export async function fetchHandPhoto(photoId: string): Promise<string> {
  const response = await fetch(
    `${baseUrl()}/open/nail/hand-photos/${encodeURIComponent(photoId)}`,
    { cache: 'no-store', headers: authHeaders() },
  );
  if (response.status === 401) throw sessionExpired();
  if (!response.ok) throw new Error(`照片加载失败（${response.status}）`);
  return URL.createObjectURL(await response.blob());
}