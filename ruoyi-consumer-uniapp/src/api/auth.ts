// 认证 / 账号绑定 / 账号合并（ConsumerAuthController + ConsumerMergeController）
import { request } from '@/utils/request'
import { getSiteKey } from '@/utils/request'
import type { ConsumerProfile, MergeRequestView, SessionToken } from '@/types/consumer'

export function wechatMiniLogin(code: string): Promise<SessionToken> {
  return request<SessionToken>('POST', '/open/nail/auth/wechat-mini/login', { siteKey: getSiteKey(), code })
}

/** 验证码发送结果；devCode 仅在本地联调（后端 DEV 回显通道）时存在。 */
export interface SmsSendResult {
  devCode?: string
}

export function sendSmsCode(phone: string): Promise<SmsSendResult> {
  return request<SmsSendResult>('POST', '/open/nail/auth/sms/send', { siteKey: getSiteKey(), phone })
}

export function smsLogin(phone: string, code: string): Promise<SessionToken> {
  return request<SessionToken>('POST', '/open/nail/auth/sms/login', { siteKey: getSiteKey(), phone, code })
}

export function fetchMe(): Promise<ConsumerProfile> {
  return request<ConsumerProfile>('GET', '/open/nail/me')
}

export function refreshSession(): Promise<SessionToken> {
  return request<SessionToken>('POST', '/open/nail/auth/refresh')
}

export function logout(): Promise<void> {
  return request<void>('POST', '/open/nail/auth/logout')
}

export function sendBindingSms(phone: string): Promise<void> {
  return request<void>('POST', '/open/nail/me/identity-bindings/sms/send', { phone })
}

export function bindPhone(phone: string, code: string): Promise<ConsumerProfile> {
  return request<ConsumerProfile>('POST', '/open/nail/me/identity-bindings', { phone, code })
}

export function bindWechatMini(code: string): Promise<ConsumerProfile> {
  return request<ConsumerProfile>('POST', '/open/nail/me/identity-bindings/wechat-mini', { siteKey: getSiteKey(), code })
}

// ---- 账号合并 ----

export interface MergeTicketView {
  proofToken: string
  currentAccount: boolean
  expiresAt: string
}

export function sendMergeSms(phone: string): Promise<void> {
  return request<void>('POST', '/open/nail/me/identity-merges/proofs/sms/send', { phone })
}

export function verifyMergeSms(phone: string, code: string): Promise<MergeTicketView> {
  return request<MergeTicketView>('POST', '/open/nail/me/identity-merges/proofs/sms', { phone, code })
}

export function verifyMergeWechat(code: string): Promise<MergeTicketView> {
  return request<MergeTicketView>('POST', '/open/nail/me/identity-merges/proofs/wechat-mini', { siteKey: getSiteKey(), code })
}

export function openMerge(targetProof: string, sourceProof: string): Promise<MergeRequestView> {
  return request<MergeRequestView>('POST', '/open/nail/me/identity-merges', { targetProof, sourceProof })
}

export function listMergeRequests(beforeId?: number): Promise<MergeRequestView[]> {
  return request<MergeRequestView[]>('GET', '/open/nail/me/identity-merges', beforeId ? { beforeId } : undefined)
}

export function getMergeRequest(id: string): Promise<MergeRequestView> {
  return request<MergeRequestView>('GET', `/open/nail/me/identity-merges/${id}`)
}

export function cancelMergeRequest(id: string, version: number): Promise<MergeRequestView> {
  return request<MergeRequestView>('POST', `/open/nail/me/identity-merges/${id}/cancel`, { version })
}
