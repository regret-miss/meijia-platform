// 支付（ConsumerPaymentController）：预支付 + 收银台参数 + 状态查询
import { request } from '@/utils/request'
import type { PaymentStatusView, PrepayView } from '@/types/trade'

const BASE = '/open/nail/payments'

export function prepay(orderId: number | string): Promise<PrepayView> {
  return request<PrepayView>('POST', `${BASE}/orders/${orderId}/prepay`)
}

export interface CashierView {
  orderId: number | string
  paymentOrderId: number | string
  amount: number
  currency: string
  prepayToken: string
  /** 渠道拉起参数；空对象表示渠道不支持直连收银台（如 MOCK），应改为状态轮询 */
  cashierParams: Record<string, unknown>
}

/** 拉起收银台：幂等预支付并返回渠道调用参数（wx.requestPayment 契约） */
export function paymentCashier(orderId: number | string): Promise<CashierView> {
  return request<CashierView>('POST', `${BASE}/orders/${orderId}/cashier`)
}

export function paymentStatus(orderId: number | string): Promise<PaymentStatusView> {
  return request<PaymentStatusView>('GET', `${BASE}/orders/${orderId}`)
}

/**
 * 本地联调：模拟渠道已收款（后端只在 nail.payment.mock-checkout-enabled=true
 * 且 activeProvider=MOCK 时接受），生产环境会返回 503。
 */
export function mockPaySuccess(orderId: number | string): Promise<PaymentStatusView> {
  return request<PaymentStatusView>('POST', `${BASE}/orders/${orderId}/mock-success`)
}
