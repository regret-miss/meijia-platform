import type { PageResult } from '#/api/common';

import { requestClient } from '#/api/request';

type Id = number | string;

export type AfterSaleType = 'REDO' | 'PART_REFUND' | 'FULL_REFUND';
export type AfterSaleDecision = 'APPROVE' | 'REJECT';
export type ResponsibilityType =
  | 'PLATFORM'
  | 'DESIGN_REVIEW'
  | 'ARTISAN'
  | 'LOGISTICS'
  | 'CUSTOMER_MEASURE'
  | 'FORCE_MAJEURE';

export interface NailAfterSale {
  id: Id;
  tenantId: string;
  orderId: Id;
  consumerId: Id;
  type: string;
  status: string;
  reason: string;
  expectedAmount: number;
  rulesVersion: string;
  applyRequestId: string;
  resolvedTime?: string;
  createTime: string;
  updateTime?: string;
}

export interface NailAfterSaleItem {
  id: Id;
  afterSaleId: Id;
  orderItemId: Id;
  quantity: number;
  amount: number;
}

export interface NailAfterSaleEvidence {
  id: Id;
  afterSaleId: Id;
  fileKey: string;
  mediaType: string;
  uploadedBy: Id;
  uploadedByType: string;
  createTime: string;
}

export interface AfterSaleDetail {
  afterSale: NailAfterSale;
  items: NailAfterSaleItem[];
  evidence: NailAfterSaleEvidence[];
}

export interface AfterSalePageQuery {
  pageNum?: number;
  pageSize?: number;
  status?: string;
}

export interface AfterSaleStalePageQuery {
  hours?: number;
  pageNum?: number;
  pageSize?: number;
}

const config = (requestId: string) => ({ headers: { 'X-Request-Id': requestId } });

export const aftersaleAdminApi = {
  /** 售后单分页列表：status 为空时后端不限状态。 */
  list: (params: AfterSalePageQuery = {}) =>
    requestClient.get<PageResult<NailAfterSale>>('/nail/aftersales', {
      params,
    }),
  /** 滞留看板：超时未办结的售后单（默认 48 小时），运营升级处理的数据源。 */
  stale: (params: AfterSaleStalePageQuery = {}) =>
    requestClient.get<PageResult<NailAfterSale>>('/nail/aftersales/stale', {
      params,
    }),
  detail: (afterSaleId: Id) =>
    requestClient.get<AfterSaleDetail>(`/nail/aftersales/${afterSaleId}`),
  decide: (
    afterSaleId: Id,
    data: { decision: AfterSaleDecision; note?: string },
    requestId: string,
  ) =>
    requestClient.post<AfterSaleDetail>(
      `/nail/aftersales/${afterSaleId}/decide`,
      data,
      config(requestId),
    ),
  requestEvidence: (
    afterSaleId: Id,
    data: { note?: string },
    requestId: string,
  ) =>
    requestClient.post<AfterSaleDetail>(
      `/nail/aftersales/${afterSaleId}/request-evidence`,
      data,
      config(requestId),
    ),
  resolveRefund: (
    afterSaleId: Id,
    data: {
      amountCents: number;
      responsibilityType: ResponsibilityType;
      note?: string;
    },
    requestId: string,
  ) =>
    requestClient.post<AfterSaleDetail>(
      `/nail/aftersales/${afterSaleId}/resolve-refund`,
      data,
      config(requestId),
    ),
  resolveRedo: (
    afterSaleId: Id,
    data: { responsibilityType: ResponsibilityType; note?: string },
    requestId: string,
  ) =>
    requestClient.post<AfterSaleDetail>(
      `/nail/aftersales/${afterSaleId}/resolve-redo`,
      data,
      config(requestId),
    ),
  close: (afterSaleId: Id, requestId: string) =>
    requestClient.post<AfterSaleDetail>(
      `/nail/aftersales/${afterSaleId}/close`,
      undefined,
      config(requestId),
    ),
};