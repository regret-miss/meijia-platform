// 隐私与数据（ConsumerPrivacyController）+ 协议同意（ConsumerConsentController）
import { downloadAuthedFile, request } from '@/utils/request'
import type { ConsentReceipt, ConsentState, PrivacyRequestView, PrivacySubmission, PublicAgreement } from '@/types/consumer'

const PRIVACY_BASE = '/open/nail/privacy'

export function submitExportRequest(reason: string): Promise<PrivacySubmission> {
  return request<PrivacySubmission>('POST', `${PRIVACY_BASE}/export-requests`, { reason })
}

export function submitDeletionRequest(reason: string): Promise<PrivacySubmission> {
  return request<PrivacySubmission>('POST', `${PRIVACY_BASE}/deletion-requests`, { reason })
}

export function getPrivacyRequest(id: string): Promise<PrivacyRequestView> {
  return request<PrivacyRequestView>('GET', `${PRIVACY_BASE}/requests/${id}`)
}

/** 本人隐私申请列表（不含原因/结果内容） */
export function listPrivacyRequests(limit = 20): Promise<PrivacyRequestView[]> {
  return request<PrivacyRequestView[]>('GET', `${PRIVACY_BASE}/requests`, { limit })
}

export function getPrivacyReceipt(id: string, receiptToken?: string): Promise<PrivacyRequestView> {
  return request<PrivacyRequestView>('GET', `${PRIVACY_BASE}/receipts/${id}`, undefined, receiptToken ? { header: { 'X-Nail-Privacy-Receipt': receiptToken } } : undefined)
}

/** 导出文件下载（需鉴权），返回本地临时文件路径 */
export function downloadPrivacyExport(id: string): Promise<string> {
  return downloadAuthedFile(`${PRIVACY_BASE}/requests/${id}/download`)
}

// ---- 协议与同意 ----

export function listCurrentAgreements(): Promise<PublicAgreement[]> {
  return request<PublicAgreement[]>('GET', '/open/nail/agreements/current')
}

export function listConsentStates(): Promise<ConsentState[]> {
  return request<ConsentState[]>('GET', '/open/nail/consents')
}

export function acceptConsent(type: string, agreementId: string): Promise<ConsentReceipt> {
  return request<ConsentReceipt>('POST', '/open/nail/consents', { type, agreementId: Number(agreementId) })
}

export function withdrawConsent(type: string): Promise<ConsentReceipt> {
  return request<ConsentReceipt>('POST', `/open/nail/consents/${type}/withdraw`)
}
