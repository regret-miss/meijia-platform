import { request } from '@/utils/request'

export interface FavoriteItem {
  id: string
  targetType: string
  targetId: string
  title: string
  subtitle: string
  coverUrl: string
  priceCent: number
  createTime: string
}

export function listFavorites(targetType?: string): Promise<FavoriteItem[]> {
  return request<FavoriteItem[]>('GET', '/open/nail/favorites', targetType ? { targetType } : undefined)
}

export function checkFavorite(targetId: string | number, targetType = 'PRODUCT'): Promise<{ favored: boolean }> {
  return request<{ favored: boolean }>('GET', '/open/nail/favorites/check', { targetType, targetId })
}

export function toggleFavorite(payload: {
  targetType?: string
  targetId: string | number
  title?: string
  subtitle?: string
  coverUrl?: string
  priceCent?: number
}): Promise<{ favored: boolean }> {
  return request<{ favored: boolean }>('POST', '/open/nail/favorites/toggle', payload)
}
