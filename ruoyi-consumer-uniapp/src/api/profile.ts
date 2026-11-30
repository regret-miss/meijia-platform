import { request } from '@/utils/request'

export interface ConsumerProfileExt {
  consumerId: string
  nickname: string
  avatarUrl: string
  gender: string
  bio: string
  nailSize: string
  preferredShape: string
  skinTone: string
}

export interface UpdateProfilePayload {
  nickname?: string
  avatarUrl?: string
  gender?: string
  bio?: string
  nailSize?: string
  preferredShape?: string
  skinTone?: string
}

export function getProfileExt(): Promise<ConsumerProfileExt> {
  return request<ConsumerProfileExt>('GET', '/open/nail/me/profile')
}

export function updateProfileExt(payload: UpdateProfilePayload): Promise<ConsumerProfileExt> {
  return request<ConsumerProfileExt>('PUT', '/open/nail/me/profile', payload)
}
