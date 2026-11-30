// AI 设计（ConsumerAiArtworkController 灵感工坊异步渐进出图 + ConsumerDesignController 合规高定会话）
import { request, uploadFile } from '@/utils/request'
import type { DesignCreate, SessionView, TaskView } from '@/types/design'

const BASE = '/open/nail'

// ---------- AI 灵感工坊（异步渐进双图 + 提示词润色 + 3 场景图生图 + 真手试戴 + 一句话微调） ----------

export interface AiQuota {
  dailyLimit: number
  usedToday: number
  remaining: number
  cooldownSeconds: number
}

export interface AiArtwork {
  id: string
  prompt: string
  refImageUrl: string
  resultImageUrl: string
  modelUsed: string
  shape: string
  status: string
  featured: boolean
  createTime: string
  boardImageUrl?: string
  candidateImageUrls?: string[]
  pipelineMode?: string
  qualityScore?: number | null
}

export type RefScene = 'STYLE_REMIX' | 'OOTD_MATCH' | 'TRY_ON_HAND'
export type ModelTier = 'SEEDREAM_5_5' | 'SEEDREAM_5_0_PRO' | 'HYBRID_PRO_55'

export interface AiGeneratePayload {
  prompt?: string
  refImageUrl?: string
  shape?: string
  creativeMode?: 'ON_HAND' | 'DESIGN_BOARD' | 'SINGLE_NAIL' | 'TRANSPARENT_BOARD' | 'XHS_POSTER'
  aspectRatio?: '3:4' | '1:1' | '9:16'
  finish?: string
  designStyle?: string
  skinTone?: string
  refStrategy?: 'KEEP_PALETTE' | 'KEEP_LAYOUT' | 'KEEP_TEXTURE' | 'REINTERPRET'
  pipelineMode?: 'FAST' | 'STUDIO_2STAGE' | 'BEST_OF_N'
  preferredProvider?: string
  candidateCount?: number
  refScene?: RefScene
  handImageUrl?: string
  baseBoardImageUrl?: string
  refineNote?: string
  modelTier?: ModelTier
  transparentBackground?: boolean
  posterTitle?: string
  posterSubtitle?: string
}

export interface DecomposedLayerItem {
  zIndex: number
  name: string
  description: string
  background: string
  width: number
  height: number
  imageUrl: string
  bboxAbsolute: number[]
  bboxNormalized: number[]
  recognizedText?: string
}

export interface DecomposeLayersResponse {
  modelUsed: string
  mode: string
  totalLayers: number
  layers: DecomposedLayerItem[]
}

export interface AiJobView {
  jobId: string
  status: 'RUNNING' | 'DONE' | 'FAILED'
  stage: string
  stageLabel: string
  progress: number
  boardImageUrl: string
  resultImageUrl: string
  candidateImageUrls: string[]
  artwork?: AiArtwork | null
  errorMsg?: string
}

export interface EnhancePromptResponse {
  enhancedPrompt: string
  llmEnhanced: boolean
}

export function getAiQuota(): Promise<AiQuota> {
  return request<AiQuota>('GET', `${BASE}/ai/quota`)
}

export function listAiArtworks(): Promise<AiArtwork[]> {
  return request<AiArtwork[]>('GET', `${BASE}/ai/artworks`)
}

export function enhanceAiPrompt(payload: {
  prompt: string
  shape?: string
  finish?: string
  designStyle?: string
  refScene?: RefScene
  skinTone?: string
}): Promise<EnhancePromptResponse> {
  return request<EnhancePromptResponse>('POST', `${BASE}/ai/enhance-prompt`, payload, {
    timeout: 20000
  })
}

export function createAiJob(payload: AiGeneratePayload): Promise<AiJobView> {
  return request<AiJobView>('POST', `${BASE}/ai/jobs`, payload, {
    timeout: 20000
  })
}

export function getAiJob(jobId: string): Promise<AiJobView> {
  return request<AiJobView>('GET', `${BASE}/ai/jobs/${encodeURIComponent(jobId)}`, undefined, {
    timeout: 15000
  })
}

export function generateAiNail(payload: AiGeneratePayload): Promise<AiArtwork> {
  return request<AiArtwork>('POST', `${BASE}/ai/generate`, payload, {
    timeout: 180000
  })
}

export function uploadAiReference(filePath: string): Promise<{ filename: string; url: string }> {
  return uploadFile<{ filename: string; url: string }>(`${BASE}/media/upload`, filePath, 'file')
}

export function decomposeAiLayers(payload: {
  imageUrl: string
  mode?: 'NAIL_SPLIT' | 'POSTER_LAYERS'
  prompt?: string
  maxImages?: number
  textRecognition?: boolean
}): Promise<DecomposeLayersResponse> {
  return request<DecomposeLayersResponse>('POST', `${BASE}/ai/decompose-layers`, payload, {
    timeout: 180000
  })
}

// ---------- 合规高定设计会话（关联手部档案、非遗授权与人工双审下单） ----------

export function createDesignSession(input: DesignCreate): Promise<SessionView> {
  return request<SessionView>('POST', `${BASE}/design-sessions`, input)
}

export function getDesignSession(id: string): Promise<SessionView> {
  return request<SessionView>('GET', `${BASE}/design-sessions/${id}`)
}

export interface DesignSessionListItem {
  id: string
  status: string
  taskId?: number | string | null
  taskStatus?: string | null
  confirmedVersionId?: number | string | null
  prompt: string
  updateTime?: string | null
}

/** 本人设计会话列表（轻量投影，不含候选图） */
export function listDesignSessions(limit = 20): Promise<DesignSessionListItem[]> {
  return request<DesignSessionListItem[]>('GET', `${BASE}/design-sessions`, { limit })
}

export function requestDesignRevision(id: string, input: DesignCreate, reason: string, version: number): Promise<SessionView> {
  return request<SessionView>('POST', `${BASE}/design-sessions/${id}/revision-requests`, { version, input, reason })
}

export function createCreationTask(input: DesignCreate): Promise<TaskView> {
  return request<TaskView>('POST', `${BASE}/creation/tasks`, input)
}

export function getCreationTask(id: string): Promise<TaskView> {
  return request<TaskView>('GET', `${BASE}/creation/tasks/${id}`)
}

export function confirmDesignVersion(versionId: string, version: number): Promise<SessionView> {
  return request<SessionView>('POST', `${BASE}/design-versions/${versionId}/confirm`, { version })
}
