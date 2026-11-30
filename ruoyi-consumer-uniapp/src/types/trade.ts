// 交易 / 支付（对应 trade、payment 域）
// 雪花 ID 超出 JS 安全整数范围时后端会序列化为字符串，统一按 number | string 处理并原样透传。

export interface QuoteLine {
  skuId: number | string
  quantity: number
}

export interface QuoteLineSnapshot {
  skuId: number | string
  name: string
  unitAmount: number
  quantity: number
  amount: number
}

export interface QuoteView {
  quoteId: number | string
  lines: QuoteLineSnapshot[]
  itemAmount: number
  feeAmount: number
  shippingAmount: number
  totalAmount: number
  currency: string
  expiresAt: string
}

export interface NailOrder {
  id: number
  tenantId: string
  consumerId: number
  orderNo: string
  shortNo: string
  orderStatus: string
  paymentStatus: string
  fulfillmentStatus: string
  afterSaleStatus: string
  quoteId: number
  designVersionId: number
  handProfileVersionId: number
  itemAmount: number
  feeAmount: number
  shippingAmount: number
  totalAmount: number
  currency: string
  cancelReason: string | null
  completeTime: string | null
  /** 承诺发货时间：支付成功时按履约 SLA 快照写入或管理端人工覆盖；null = 商家未承诺 */
  promisedShipTime: string | null
  version: number
  createTime: string
  updateTime: string
}

export interface NailOrderItem {
  id: number
  tenantId: string
  orderId: number
  skuId: number
  productId: number | null
  name: string
  unitAmount: number
  quantity: number
  amount: number
  createTime: string
}

export interface OrderView {
  order: NailOrder
  items: NailOrderItem[] | null
}

/** 订单详情（后端 ConsumerOrderDetail）：承诺发货时间与覆盖原因提到顶层，买家不必读内部来源码 */
export interface OrderDetailView extends OrderView {
  /** 承诺发货时间；null = 商家未承诺 */
  promisedShipTime: string | null
  /** 面向买家的覆盖/调整原因文案；null = 标准承诺无需解释 */
  uncoveredReason: string | null
}

export interface CreatedOrder {
  view: OrderView
  replayed: boolean
}

export interface NailOrderTransition {
  id: number
  tenantId: string
  orderId: number
  requestId: string
  operation: string
  orderFrom: string | null
  orderTo: string | null
  paymentFrom: string | null
  paymentTo: string | null
  fulfillmentFrom: string | null
  fulfillmentTo: string | null
  aftersaleFrom: string | null
  aftersaleTo: string | null
  reason: string | null
  operatorType: string | null
  operatorId: number | null
  createTime: string
}

/** 物流轨迹节点（后端 FulfillmentService.LogisticsNodeView：不含事件哈希等内部字段） */
export interface LogisticsNodeView {
  eventTime: string
  status: string
  description: string | null
}

/** 消费者可见的物流信息；订单发货前接口返回 null，页面据此渲染空态 */
export interface ConsumerShipmentView {
  carrierCode: string
  trackingNo: string
  status: string
  shippedTime: string | null
  deliveredTime: string | null
  autoConfirmDeadline: string | null
  events: LogisticsNodeView[]
}

export interface ConsumerProgressView {
  node: string
  note: string | null
  createTime: string
}

export interface ConsumerInspectionView {
  round: number
  result: string
  createTime: string
}

/** 消费者可见的制作进度；美甲师开始制作前接口返回 null */
export interface ConsumerProductionView {
  round: number
  status: string
  startedTime: string | null
  readyTime: string | null
  createTime: string
  progress: ConsumerProgressView[]
  inspections: ConsumerInspectionView[]
}

export interface PrepayView {
  paymentOrderId: number
  prepayToken: string
  amount: number
  currency: string
  expireTime: string
}

export interface PaymentStatusView {
  orderId: number
  orderStatus: string
  paymentStatus: string
  paymentOrderStatus: string | null
  amount: number | null
  prepayToken: string | null
  paidTime: string | null
}