import { requestClient } from '#/api/request';

export interface CultureIpInput {
  name: string;
  rightsHolder: string;
  description: string;
}

export interface CultureIp extends CultureIpInput { id: string }
export type CultureChannel = 'H5' | 'WECHAT_MINI' | 'STORE';
export type CultureSubject = 'ELEMENT' | 'DESIGN' | 'ORDER' | 'TRAINING_TASK';
export type CulturePurpose = 'DISPLAY' | 'SELL' | 'AI_ADAPT' | 'TRAIN';
export type RevocationReason = 'RIGHTS_HOLDER_REQUEST' | 'CONTRACT_TERMINATED' | 'EVIDENCE_INVALID';

export interface CultureLicenseTerms {
  contractReference: string;
  evidenceSha256: string;
  validFrom: string;
  validUntil: string;
  allowSale: boolean;
  allowAiAdaptation: boolean;
  allowTraining: boolean;
  allowCrossBorder: boolean;
  attributionRule: string;
  royaltyBasisPoints: number;
  regions: string[];
  channels: CultureChannel[];
}

export interface CultureLicense {
  id: string;
  ipId: string;
  version: number;
  status: 'ACTIVE' | 'REVOKED';
  terms: CultureLicenseTerms;
  termsHash: string;
}

export interface CultureUsage {
  id: string;
  licenseId: string;
  subjectType: CultureSubject;
  subjectId: string;
  purpose: CulturePurpose;
  region: string;
  channel: CultureChannel;
  termsHash: string;
  usedAt: string;
}

export type CultureRevisionState = 'DRAFT' | 'PUBLISHED' | 'REJECTED' | 'RETIRED' | 'REVIEW';
export type CultureRevisionDecision = 'APPROVE' | 'REJECT';
export type CultureAssetKind = 'IMAGE' | 'LICENSE_FILE';
export type CultureAssetStatus = 'APPROVED' | 'PENDING' | 'REJECTED';

export interface CultureElement {
  id: string;
  ipId: string;
  code: string;
}

export interface CultureElementInput {
  ipId: string;
  code: string;
}

export interface CultureStoryInput {
  title: string;
  body: string;
  sourceReference: string;
  attribution: string;
}

/**
 * 后端 RevisionInput 的 licenseId / assetId / evidenceAssetId 为 Long 主键（雪花 ID）。
 * 项目约定超出 JS 安全整数的 Long 以 JSON 字符串收发（见 BigNumberSerializer），
 * 前端必须原样回传字符串，否则会丢精度导致后端查不到记录。
 */
export interface CultureRevisionInput {
  name: string;
  description: string;
  craftNotes: string;
  licenseId: string;
  assetId: string;
  evidenceAssetId: string;
  region: string;
  channel: CultureChannel;
  story: CultureStoryInput;
}

export interface CultureRevision {
  /** 业务版本号，用于展示与分页游标。 */
  revision: number;
  /** 乐观锁版本，提交/审核/下架请求体必须回传该字段。 */
  version: number;
  id: string;
  elementId: string;
  state: CultureRevisionState;
  content: CultureRevisionInput;
  contentHash: string;
  reviewReason: null | string;
}

export interface CultureRevisionCommand {
  version: number;
  reason: string;
}

export interface CultureRevisionReview extends CultureRevisionCommand {
  decision: CultureRevisionDecision;
}

export interface CultureAsset {
  id: string;
  ipId: string;
  kind: CultureAssetKind;
  sha256: string;
  bytes: number;
  mimeType: string;
  status: CultureAssetStatus;
  reviewReason: null | string;
}

export interface CultureAssetUpload {
  ipId: string;
  kind: CultureAssetKind;
  file: File;
}

export interface CultureAssetReview {
  decision: CultureRevisionDecision;
  reason: string;
}

const config = (requestId: string) => ({ headers: { 'X-Request-Id': requestId } });
export const cultureApi = {
  ips: (afterId = '0') => requestClient.get<CultureIp[]>('/nail/culture/ips', { params: { afterId } }),
  registerIp: (input: CultureIpInput, requestId: string) =>
    requestClient.post<string>('/nail/culture/ips', input, config(requestId)),
  licenses: (ipId: string, beforeVersion?: number) =>
    requestClient.get<CultureLicense[]>(`/nail/culture/ips/${ipId}/licenses`, { params: { beforeVersion } }),
  registerLicense: (ipId: string, terms: CultureLicenseTerms, requestId: string) =>
    requestClient.post<CultureLicense>(`/nail/culture/ips/${ipId}/licenses`, terms, config(requestId)),
  revoke: (id: string, reason: RevocationReason, requestId: string) =>
    requestClient.post<CultureLicense>(`/nail/culture/licenses/${id}/revoke`, { reason }, config(requestId)),
  expiring: (days: number) => requestClient.get<CultureLicense[]>('/nail/culture/licenses/expiring', { params: { days } }),
  usage: (subject: CultureSubject, subjectId: string) =>
    requestClient.get<CultureUsage[]>('/nail/culture/usage', { params: { subject, subjectId } }),
  elements: (ipId: string, afterId = '0') =>
    requestClient.get<CultureElement[]>('/nail/culture/elements', { params: { ipId, afterId } }),
  registerElement: (input: CultureElementInput, requestId: string) =>
    requestClient.post<CultureElement>('/nail/culture/elements', input, config(requestId)),
  versions: (elementId: string, beforeVersion?: number) =>
    requestClient.get<CultureRevision[]>(`/nail/culture/elements/${elementId}/versions`, { params: { beforeVersion } }),
  elementVersion: (versionId: string) =>
    requestClient.get<CultureRevision>(`/nail/culture/element-versions/${versionId}`),
  createVersion: (elementId: string, input: CultureRevisionInput, requestId: string) =>
    requestClient.post<CultureRevision>(`/nail/culture/elements/${elementId}/versions`, input, config(requestId)),
  submitVersion: (versionId: string, input: CultureRevisionCommand, requestId: string) =>
    requestClient.post<CultureRevision>(`/nail/culture/element-versions/${versionId}/submit`, input, config(requestId)),
  reviewVersion: (versionId: string, input: CultureRevisionReview, requestId: string) =>
    requestClient.post<CultureRevision>(`/nail/culture/element-versions/${versionId}/review`, input, config(requestId)),
  retireVersion: (versionId: string, input: CultureRevisionCommand, requestId: string) =>
    requestClient.post<CultureRevision>(`/nail/culture/element-versions/${versionId}/retire`, input, config(requestId)),
  assets: (ipId: string, afterId = '0') =>
    requestClient.get<CultureAsset[]>('/nail/culture/assets', { params: { ipId, afterId } }),
  uploadAsset: (input: CultureAssetUpload, requestId: string) => {
    const formData = new FormData();
    formData.append('file', input.file, input.file.name);
    return requestClient.post<CultureAsset>('/nail/culture/assets', formData, {
      params: { ipId: input.ipId, kind: input.kind },
      headers: { 'X-Request-Id': requestId },
      timeout: 60 * 1000,
    });
  },
  reviewAsset: (assetId: string, input: CultureAssetReview, requestId: string) =>
    requestClient.post<CultureAsset>(`/nail/culture/assets/${assetId}/review`, input, config(requestId)),
  downloadOriginal: (assetId: string, requestId: string) =>
    requestClient.get<Blob>(`/nail/culture/assets/${assetId}/original`, {
      headers: { 'X-Request-Id': requestId },
      responseType: 'blob',
      isTransformResponse: false,
      timeout: 60 * 1000,
    }),
};
