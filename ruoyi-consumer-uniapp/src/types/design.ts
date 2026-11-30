// AI 设计（对应 creation.consumer 域 ConsumerDesignTypes）

export interface DesignCreate {
  handProfileVersionId: number | string
  /** 非遗元素版本 ID：取自公开目录卡片 PublicCard.id（雪花 ID 以字符串传递，避免精度丢失） */
  cultureElementVersionId?: number | string
  prompt: string
  creativeMode: 'DESIGN_BOARD' | 'ON_HAND' | 'SINGLE_NAIL'
  nailShape: string
  aspectRatio: string
  resolution: string
  finish?: string
  designStyle?: string
  palette?: string
}

export interface DesignRevision {
  version: number
  input: DesignCreate
  reason: string
}

export interface Candidate {
  id: string
  version: number
  cultureReview: string | null
  craftReview: string | null
  confirmable: boolean
  confirmed: boolean
  previewUrl: string | null
  availability: string | null
}

export interface SessionView {
  id: string
  status: string
  version: number
  prompt: string
  handProfileVersionId: number | string
  cultureElementVersionId: number | string | null
  taskId: number | string | null
  taskStatus: string | null
  failureHint: string | null
  candidates: Candidate[]
  attemptsRemaining: number
  history: TaskView[]
}

export interface TaskView {
  sessionId: string
  taskId: string
  attemptNumber: number
  current: boolean
  status: string
  prompt: string
  reason: string | null
  handProfileVersionId: number | string | null
  cultureElementVersionId: number | string | null
  failureHint: string | null
  candidates: Candidate[]
  handoffState: string | null
  handoffReason: string | null
}