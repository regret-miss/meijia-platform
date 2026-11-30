import { requestClient } from '#/api/request';

export type MergeRequestState = 'PENDING_REVIEW' | 'CANCELLED' | 'REJECTED' | 'EXPIRED' | 'EXECUTED' | 'ROLLED_BACK';
export type MergeRejection = 'IDENTITY_UNCLEAR' | 'DUPLICATE_NOT_CONFIRMED' | 'USER_WITHDREW';
export type MergeRollbackReason = 'INCORRECT_MATCH' | 'USER_DISPUTE';
export type MergeBlocker = 'REQUEST_NOT_PENDING' | 'VERIFICATION_EXPIRED' | 'ACCOUNT_UNAVAILABLE'
  | 'SESSION_GENERATION_CHANGED' | 'VERIFIED_IDENTITY_CHANGED' | 'PRIVACY_REQUEST_UNRESOLVED' | 'ADDRESS_CAPACITY_EXCEEDED' | 'BUSINESS_DATA_REVIEW_REQUIRED';

export interface MergeDataCounts { identities: number; addresses: number; memberships: number }
export interface ConsumerMergeAssessment {
  requestId: string;
  requestVersion: number;
  eligible: boolean;
  digest: string;
  target: MergeDataCounts;
  source: MergeDataCounts;
  blockers: MergeBlocker[];
  verifiedUntil: string;
  domainBlockers: string[];
}

export interface ConsumerMergeRequest {
  id: string;
  targetConsumerId: string;
  sourceConsumerId: string;
  status: MergeRequestState;
  version: number;
  reason: null | string;
  expiresAt: string;
  createdAt: string;
}


export const consumerMergeApi = {
  list: (status: MergeRequestState, beforeId?: string) =>
    requestClient.get<ConsumerMergeRequest[]>('/nail/consumer-merges', { params: { status, beforeId } }),
  get: (id: string) => requestClient.get<ConsumerMergeRequest>(`/nail/consumer-merges/${id}`),
  assess: (id: string) => requestClient.get<ConsumerMergeAssessment>(`/nail/consumer-merges/${id}/assessment`),
  reject: (id: string, version: number, reason: MergeRejection, requestId: string) =>
    requestClient.post<ConsumerMergeRequest>(`/nail/consumer-merges/${id}/reject`, { version, reason }, { headers: { 'X-Request-Id': requestId } }),
  execute: (id: string, version: number, digest: string, requestId: string) =>
    requestClient.post<ConsumerMergeRequest>(`/nail/consumer-merges/${id}/execute`, { version, digest }, { headers: { 'X-Request-Id': requestId } }),
  rollback: (id: string, version: number, reason: MergeRollbackReason, requestId: string) =>
    requestClient.post<ConsumerMergeRequest>(`/nail/consumer-merges/${id}/rollback`, { version, reason }, { headers: { 'X-Request-Id': requestId } }),
};
