// 交易（ConsumerTradeController）：报价 / 下单 / 订单列表详情 / 取消 / 时间线 / 制作进度 / 物流轨迹
import { request } from '@/utils/request'
import type {
  ConsumerProductionView,
  ConsumerShipmentView,
  CreatedOrder,
  NailOrderTransition,
  OrderDetailView,
  OrderView,
  QuoteLine,
  QuoteView
} from '@/types/trade'

export function createQuote(items: QuoteLine[]): Promise<QuoteView> {
  return request<QuoteView>('POST', '/open/nail/quotes', { items })
}

export interface CreateOrderBody {
  quoteId: number | string
  designVersionId: number | string
  handProfileVersionId: number | string
  addressId: string
}

export function createOrder(body: CreateOrderBody): Promise<CreatedOrder> {
  return request<CreatedOrder>('POST', '/open/nail/orders', body)
}

export function listOrders(limit = 20): Promise<OrderView[]> {
  return request<OrderView[]>('GET', '/open/nail/orders', { limit })
}

export function getOrder(orderId: number | string): Promise<OrderDetailView> {
  return request<OrderDetailView>('GET', `/open/nail/orders/${orderId}`)
}

export function cancelOrder(orderId: number | string, reason?: string): Promise<{ orderId: number; orderStatus: string }> {
  return request<{ orderId: number; orderStatus: string }>('POST', `/open/nail/orders/${orderId}/cancel`, reason ? { reason } : {})
}

export function getOrderTimeline(orderId: number | string): Promise<NailOrderTransition[]> {
  return request<NailOrderTransition[]>('GET', `/open/nail/orders/${orderId}/timeline`)
}

export interface ShipmentView {
  id: number | string
  orderId: number | string
  carrierCode?: string
  trackingNo?: string
  status?: string
}

/** 消费者确认收货（SHIPPED 后可用） */
export function confirmReceive(orderId: number | string): Promise<ShipmentView> {
  return request<ShipmentView>('POST', `/open/nail/orders/${orderId}/confirm-receive`)
}

/** 制作进度：美甲师开始制作前后端返回 null（空态），不是错误 */
export function getOrderProduction(orderId: number | string): Promise<ConsumerProductionView | null> {
  return request<ConsumerProductionView | null>('GET', `/open/nail/orders/${orderId}/production`)
}

/** 物流轨迹：发货前后端返回 null（空态），不是错误 */
export function getOrderShipment(orderId: number | string): Promise<ConsumerShipmentView | null> {
  return request<ConsumerShipmentView | null>('GET', `/open/nail/orders/${orderId}/shipment`)
}
