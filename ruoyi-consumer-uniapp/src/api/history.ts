import { request } from '@/utils/request'

export interface HistoryItem {
  id: string
  historyType: string
  productId: string
  title: string
  coverUrl: string
  priceCent: number
  shapeLabel: string
  lastViewedAt: string
}

export function listHistory(historyType?: string): Promise<HistoryItem[]> {
  return request<HistoryItem[]>('GET', '/open/nail/history', historyType ? { historyType } : undefined)
}

export function recordHistory(payload: {
  historyType?: 'VIEW' | 'TRYON'
  productId: string | number
  title?: string
  coverUrl?: string
  priceCent?: number
  shapeLabel?: string
}): Promise<void> {
  return request<void>('POST', '/open/nail/history', payload)
}

export function clearHistory(): Promise<void> {
  return request<void>('DELETE', '/open/nail/history')
}
