import type { PageResult } from '#/api/common';

import { requestClient } from '#/api/request';

/** Snowflake IDs serialize as strings when outside the JS safe integer range. */
type Id = number | string;

export interface NailOrder {
  id: Id;
  tenantId: string;
  consumerId: Id;
  orderNo: string;
  shortNo: string;
  orderStatus: string;
  paymentStatus: string;
  fulfillmentStatus: string;
  afterSaleStatus: string;
  quoteId: Id;
  designVersionId: Id;
  handProfileVersionId: Id;
  itemAmount: number;
  feeAmount: number;
  shippingAmount: number;
  totalAmount: number;
  currency: string;
  designSnapshot: string;
  sizeSnapshot: string;
  priceSnapshot: string;
  addressSnapshot: string;
  cancelReason: string;
  completeTime?: string;
  /** 承诺发货时间：支付成功时按当期履约 SLA 快照，或管理端人工覆盖；为空表示无承诺。 */
  promisedShipTime?: string;
  /** SLA = 自动快照；MANUAL = 管理端人工覆盖。 */
  promisedShipSource?: string;
  version: number;
  createRequestId: string;
  createTime: string;
  updateTime?: string;
}

export interface NailOrderItem {
  id: Id;
  orderId: Id;
  skuId: Id;
  productId: Id;
  name: string;
  unitAmount: number;
  quantity: number;
  amount: number;
}

export interface OrderView {
  order: NailOrder;
  items: NailOrderItem[];
}

export interface NailOrderTransition {
  id: Id;
  orderId: Id;
  requestId: string;
  requestHash: string;
  operation: string;
  orderFrom?: string;
  orderTo?: string;
  paymentFrom?: string;
  paymentTo?: string;
  fulfillmentFrom?: string;
  fulfillmentTo?: string;
  aftersaleFrom?: string;
  aftersaleTo?: string;
  reason?: string;
  operatorType: string;
  operatorId: Id;
  createTime: string;
}

export interface NailOrderMessage {
  id: Id;
  conversationId: Id;
  senderType: string;
  senderId: Id;
  clientMessageId: string;
  eventType?: string;
  body?: string;
  payload?: string;
  createTime: string;
}

export interface NailOrderQuery {
  pageNum?: number;
  pageSize?: number;
  /**
   * 只看"逾期未发货"（已支付、未发货、承诺发货日已过，口径与看板待办一致）。
   * 开启后不再叠加默认的待支付状态，可与 {@link status} 组合成 AND。
   */
  overdueUnshipped?: boolean;
  /** 为空表示不限状态；为空且未开启 overdueUnshipped 时后端仍按历史默认只看待支付。 */
  status?: string;
}

export const orderAdminApi = {
  list: (query: NailOrderQuery = {}) =>
    requestClient.get<PageResult<NailOrder>>('/nail/orders', { params: query }),
  detail: (orderId: Id) =>
    requestClient.get<OrderView>(`/nail/orders/${orderId}`),
  timeline: (orderId: Id) =>
    requestClient.get<NailOrderTransition[]>(
      `/nail/orders/${orderId}/timeline`,
    ),
  messages: (orderId: Id, afterMessageId = 0, limit = 50) =>
    requestClient.get<NailOrderMessage[]>(`/nail/orders/${orderId}/messages`, {
      params: { afterMessageId, limit },
    }),
  sendMessage: (
    orderId: Id,
    data: { clientMessageId: string; body: string; eventType?: string },
  ) =>
    requestClient.postWithMsg<NailOrderMessage>(
      `/nail/orders/${orderId}/messages`,
      data,
    ),
  closeConversation: (
    orderId: Id,
    data: { clientMessageId?: string; reason?: string },
  ) =>
    requestClient.postWithMsg<NailOrderMessage>(
      `/nail/orders/${orderId}/messages/close`,
      data,
    ),
  /**
   * 人工覆盖承诺发货时间（V065）。原因必填，会作为订单操作审计留痕（PROMISE_SHIP_OVERRIDE），
   * 并在订单时间线上可见；同一 requestId 重放不会重复改写。
   */
  overridePromisedShipTime: (
    orderId: Id,
    data: { promisedShipTime: string; reason: string },
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailOrder>(
      `/nail/orders/${orderId}/promised-ship-time`,
      data,
      { headers: { 'X-Request-Id': requestId } },
    ),
};
