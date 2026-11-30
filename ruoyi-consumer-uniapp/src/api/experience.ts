// 3D 体验（ConsumerExperienceController）
import { request } from '@/utils/request'
import { apiBaseUrl, getSiteKey, getToken } from '@/utils/request'
import type { SourceRegion } from '../../../packages/nail-source-region/src/index'

export type { SourceRegion } from '../../../packages/nail-source-region/src/index'

const BASE = '/open/nail'

export interface ExperienceCreate {
  designId: string
  baseModel: string
  material: string
  enhancementPolicy: string
  sourceRegion?: SourceRegion
}

export interface ExperienceConfiguration {
  designId: string
  baseModel: string
  material: string
  enhancementPolicy: string
  sourceRegion?: SourceRegion
}

export interface ExperienceTaskView {
  taskId: string
  designId: string
  status: string
  progress: number
  quickAssetId: string | null
  enhancedAssetId: string | null
  fallbackPosterUrl: string | null
  message: string | null
  canRetry: boolean
  configuration: ExperienceConfiguration | null
  createdAt: string | null
}

export interface ExperienceDesign {
  designId: string
  title: string
  posterUrl: string | null
  nailShape: string
  finish: string
}

export function listExperienceDesigns(): Promise<ExperienceDesign[]> {
  return request<ExperienceDesign[]>('GET', `${BASE}/experience-3d-designs`)
}

export function listExperienceTasks(): Promise<ExperienceTaskView[]> {
  return request<ExperienceTaskView[]>('GET', `${BASE}/experience-3d-tasks`)
}

export function createExperienceTask(input: ExperienceCreate, requestId: string): Promise<ExperienceTaskView> {
  return request<ExperienceTaskView>('POST', `${BASE}/experience-3d-tasks`, input, { header: { 'X-Request-Id': requestId } })
}

export function getExperienceTask(id: string): Promise<ExperienceTaskView> {
  return request<ExperienceTaskView>('GET', `${BASE}/experience-3d-tasks/${id}`)
}

export function retryExperienceTask(id: string, reason: string): Promise<ExperienceTaskView> {
  return request<ExperienceTaskView>('POST', `${BASE}/experience-3d-tasks/${id}/retry`, { reason })
}

/** 播放行为埋点（可选上报） */
export function postExperienceEvent(
  assetId: string,
  input: { eventType: string; mode: string; qualityTier: string; durationMs: number }
): Promise<void> {
  return request<void>('POST', `${BASE}/experience-3d-assets/${assetId}/events`, input)
}

/**
 * 查看器页面地址：VITE_VIEWER_URL 配置的入口，拼 assetId / designId / manifest / siteKey / token。
 * 方案 §11.7 E 规定小程序 → H5 只能走 URL query；manifest 接口在 /open/nail 下需要消费者会话，
 * 因此 token 必须一并带上（后端头部名为 X-Nail-Token）。
 */
export function experienceViewerUrl(assetId: string, designId?: string): string {
  // 兼容旧的仅含资产链接；新入口的 Long 编号必须全程保留字符串。
  if (designId !== undefined && (typeof designId !== 'string' || !/^[1-9]\d*$/.test(designId))) return ''
  const viewer = (import.meta.env.VITE_VIEWER_URL || '').trim()
  if (!viewer) return ''
  const manifest = `${apiBaseUrl()}${BASE}/experience-3d-assets/${assetId}/viewer-manifest`
  const joiner = viewer.indexOf('?') >= 0 ? '&' : '?'
  const query = [
    `assetId=${encodeURIComponent(assetId)}`,
    ...(designId === undefined ? [] : [`designId=${encodeURIComponent(designId)}`]),
    `manifest=${encodeURIComponent(manifest)}`,
    `siteKey=${encodeURIComponent(getSiteKey())}`,
    `token=${encodeURIComponent(getToken())}`
  ].join('&')
  return `${viewer}${joiner}${query}`
}
