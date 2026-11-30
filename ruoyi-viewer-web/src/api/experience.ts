import type { ViewerManifest } from '@nail/experience-viewer';

import { query } from '../query.ts';

/** 消费者会话请求头名，后端 ConsumerSessions.TOKEN_HEADER 固定为 X-Nail-Token。 */
const AUTH_HEADER = 'X-Nail-Token';

interface ApiResult<T> {
  code: number;
  data: T;
  msg?: string;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** 校验 §6.2 的必需字段，避免把错误响应当作清单交给渲染器。 */
function isManifest(value: unknown): value is ViewerManifest {
  if (!isRecord(value) || !isRecord(value.modes)) return false;
  return typeof value.schemaVersion === 'string' && typeof value.assetId === 'string'
    && ['QUICK_TEXTURED', 'RELIEF_ENHANCED', 'TRIPO_HERO', 'FIXED_FALLBACK'].includes(String(value.assetType))
    && typeof value.posterUrl === 'string' && typeof value.disclaimer === 'string'
    && ['orbit', 'gyro', 'webxr'].every((key) => typeof (value.modes as Record<string, unknown>)[key] === 'boolean')
    && ['standard', 'lite'].every((tier) => {
      const resource = value[tier];
      return isRecord(resource) && typeof resource.url === 'string' && resource.url.trim().length > 0;
    });
}

function statusMessage(code: number): string {
  if (code === 401) return '登录状态已失效，请从选款页重新进入';
  if (code === 403) return '当前账号无权查看该设计';
  if (code === 404) return '设计资产不存在，请从选款页重新选择';
  return `设计接口暂不可用（${code}），请稍后重试`;
}

/**
 * 拉取 Viewer Manifest。manifest 内是 MinIO 预签名私有 URL（10 分钟有效，方案 §11.7 H3），
 * 因此进页面现取、禁用缓存。
 *
 * 地址优先取壳页经 URL 传进来的 `manifest`（方案 §11.7 E）——这样 API 基址由小程序侧配置决定，
 * 站点不必再持有一份；缺省时回退到本站 VITE_API_BASE。
 */
export async function fetchManifest(assetId: string, signal?: AbortSignal): Promise<ViewerManifest> {
  const token = query('token');
  const base = import.meta.env?.VITE_API_BASE || '/api';
  const endpoint =
    query('manifest') ||
    `${base}/open/nail/experience-3d-assets/${encodeURIComponent(assetId)}/viewer-manifest`;
  const response = await fetch(endpoint, {
    cache: 'no-store',
    signal,
    headers: token ? { [AUTH_HEADER]: token } : {},
  });
  let body: unknown;
  try {
    body = await response.json();
  } catch (error) {
    if (signal?.aborted) throw error;
    throw new Error(response.ok ? '设计接口响应格式异常，请重试' : statusMessage(response.status));
  }
  if (!response.ok) {
    throw new Error(isRecord(body) && typeof body.msg === 'string' && body.msg.trim()
      ? body.msg : statusMessage(response.status));
  }
  if (!isRecord(body) || typeof body.code !== 'number') throw new Error('设计接口响应格式异常，请重试');
  const result = body as unknown as ApiResult<unknown>;
  if (result.code !== 200) throw new Error(typeof result.msg === 'string' && result.msg.trim() ? result.msg : statusMessage(result.code));
  if (!isManifest(result.data)) throw new Error('设计资产清单不完整，请重试或重新生成');
  return result.data;
}
