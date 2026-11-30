// 站内通知（ConsumerNotificationController）
import { request } from '@/utils/request'
import type { Notification } from '@/types/communication'

const BASE = '/open/nail/notifications'

export function listNotifications(limit = 20): Promise<Notification[]> {
  return request<Notification[]>('GET', BASE, { limit })
}

export function unreadNotificationCount(): Promise<number> {
  return request<{ unread: number }>('GET', `${BASE}/unread-count`).then((res) => res.unread)
}

export function markNotificationsRead(ids: number[]): Promise<number> {
  return request<{ updated: number }>('POST', `${BASE}/read`, { notificationIds: ids }).then((res) => res.updated)
}
