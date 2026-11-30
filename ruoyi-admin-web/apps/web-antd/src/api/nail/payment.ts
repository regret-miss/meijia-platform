import { requestClient } from '#/api/request';

type Id = number | string;

export interface RefundView {
  refundId: Id;
  refundNo: string;
  amount: number;
  status: string;
  settledTime?: string;
  replayed: boolean;
}

export interface ProviderQueryView {
  paymentOrderId: Id;
  orderId: Id;
  providerState: string;
  localStatus: string;
  orderStatus: string;
  paymentStatus: string;
  settled: boolean;
  providerTxnId?: string;
}

/** 收款流水：到账事实（含已退金额），providerTxnId 用于与渠道账单核对。 */
export interface TransactionView {
  transactionId: Id;
  orderId: Id;
  paymentOrderId: Id;
  provider: string;
  providerTxnId: string;
  amount: number;
  refundedAmount: number;
  status: string;
  paidTime?: string;
}

export interface NailReconciliationRecord {
  id: Id;
  tenantId: string;
  bizDate: string;
  provider: string;
  expectedAmount: number;
  actualAmount: number;
  diffAmount: number;
  status: string;
  detail?: string;
  resolvedBy?: Id;
  resolvedTime?: string;
  createTime: string;
}

const config = (requestId: string) => ({ headers: { 'X-Request-Id': requestId } });

export const paymentAdminApi = {
  refund: (
    orderId: Id,
    data: { amountCents: number; reason?: string },
    requestId: string,
  ) =>
    requestClient.post<RefundView>(
      `/nail/payments/orders/${orderId}/refunds`,
      data,
      config(requestId),
    ),
  reconciliations: (bizDate: string) =>
    requestClient.get<NailReconciliationRecord[]>(
      `/nail/payments/reconciliation/${bizDate}`,
    ),
  reconcile: (bizDate: string, data: { actualCents: number }) =>
    requestClient.post<NailReconciliationRecord>(
      `/nail/payments/reconciliation/${bizDate}`,
      data,
    ),
  queryProvider: (paymentOrderId: Id) =>
    requestClient.post<ProviderQueryView>(
      `/nail/payments/${paymentOrderId}/query-provider`,
    ),
  /** 退款审计：按订单过滤或租户级最近流水（saga 受理/结算/失败状态）。 */
  listRefunds: (orderId?: Id, limit = 20) =>
    requestClient.get<RefundView[]>(`/nail/payments/refunds`, {
      params: { orderId, limit },
    }),
  /** 收款流水审计：按订单过滤或租户级最近到账事实。 */
  listTransactions: (orderId?: Id, limit = 20) =>
    requestClient.get<TransactionView[]>(`/nail/payments/transactions`, {
      params: { orderId, limit },
    }),
};