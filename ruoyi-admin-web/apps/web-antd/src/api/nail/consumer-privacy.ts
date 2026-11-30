import { requestClient } from '#/api/request';

type Id = number | string;

export type PrivacyReviewDecision = 'APPROVE' | 'REJECT';
export type PrivacyReviewReason =
  | 'IDENTITY_UNVERIFIED'
  | 'LEGAL_RETENTION'
  | 'USER_WITHDREW_REQUEST'
  | 'VERIFIED_USER_REQUEST';
export type PrivacyRequestStatus =
  | 'APPLIED'
  | 'BLOCKED'
  | 'COMPLETED'
  | 'EXPIRED'
  | 'FAILED'
  | 'QUEUED'
  | 'REJECTED';
export type PrivacyRequestType = 'DELETE' | 'EXPORT';

export interface PrivacyRequestView {
  id: string;
  type: PrivacyRequestType;
  status: PrivacyRequestStatus;
  /** 审核后写入 ReviewReason 名；worker 会写 EXPORT_READY / PROCESSING_RETRY_REQUIRED / ACCOUNT_UNAVAILABLE 等 */
  outcome: null | string;
  downloadReady: boolean;
  requestedAt: string;
  completedAt: null | string;
  expiresAt: null | string;
}

export interface ReviewItem {
  consumerId: string;
  request: PrivacyRequestView;
}

export interface ReviewDetail {
  consumerId: string;
  /** 解密后的申请原因明文 */
  reason: string;
  request: PrivacyRequestView;
}

const config = (requestId: string) => ({
  headers: { 'X-Request-Id': requestId },
});

export const consumerPrivacyApi = {
  list: (afterId: Id = 0) =>
    requestClient.get<ReviewItem[]>('/nail/consumer-privacy', {
      params: { afterId },
    }),
  /** 详情读取会带走解密后的申请原因；X-Request-Id 可选，这里一并送审计 ID。 */
  detail: (id: Id, requestId?: string) =>
    requestClient.get<ReviewDetail>(`/nail/consumer-privacy/${id}`, {
      headers: requestId ? { 'X-Request-Id': requestId } : {},
    }),
  review: (
    id: Id,
    data: { decision: PrivacyReviewDecision; reason: PrivacyReviewReason },
    requestId: string,
  ) =>
    requestClient.post<PrivacyRequestView>(
      `/nail/consumer-privacy/${id}/review`,
      data,
      config(requestId),
    ),
};