// 售后（ConsumerAfterSaleController）：申请 / 凭证上传 / 凭证登记 / 详情 / 列表
import { request, uploadFile } from '@/utils/request'
import type { AfterSale, AfterSaleApplyItem, AfterSaleDetail } from '@/types/communication'

const BASE = '/open/nail/aftersales'

export interface EvidenceFileView {
  fileKey: string
  mediaType: string
  sizeBytes: number
  sha256: string
}

/** 上传售后凭证文件（≤5MB JPEG/PNG），返回 fileKey 供 addAfterSaleEvidence 登记 */
export function uploadEvidenceFile(filePath: string): Promise<EvidenceFileView> {
  return uploadFile<EvidenceFileView>(`${BASE}/evidence-files`, filePath, 'file')
}

export function applyAfterSale(body: {
  orderId: number | string
  type: string
  reason: string
  items?: AfterSaleApplyItem[]
}): Promise<AfterSale> {
  return request<AfterSale>('POST', BASE, body)
}

export function addAfterSaleEvidence(afterSaleId: number | string, fileKey: string, mediaType: string): Promise<unknown> {
  return request<unknown>('POST', `${BASE}/${afterSaleId}/evidence`, { fileKey, mediaType })
}

export function getAfterSaleDetail(afterSaleId: number | string): Promise<AfterSaleDetail> {
  return request<AfterSaleDetail>('GET', `${BASE}/${afterSaleId}`)
}

export function listAfterSales(limit = 20): Promise<AfterSale[]> {
  return request<AfterSale[]>('GET', BASE, { limit })
}
