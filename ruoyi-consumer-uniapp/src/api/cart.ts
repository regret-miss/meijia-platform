import { request } from '@/utils/request'

export interface CartItem {
  id: string
  productId: string
  skuId: string
  productName: string
  skuName: string
  priceCent: number
  imageUrl: string
  qty: number
  checked: boolean
}

export interface CartSummary {
  items: CartItem[]
  totalQty: number
  checkedQty: number
  checkedAmountCent: number
  allChecked: boolean
}

export function getCart(): Promise<CartSummary> {
  return request<CartSummary>('GET', '/open/nail/cart')
}

export function addToCart(payload: {
  productId: string | number
  skuId?: string | number
  qty?: number
  imageUrl?: string
}): Promise<CartSummary> {
  return request<CartSummary>('POST', '/open/nail/cart/items', payload)
}

export function updateCartItem(id: string, qty: number, checked: boolean): Promise<CartSummary> {
  return request<CartSummary>('PUT', `/open/nail/cart/items/${id}`, { qty, checked })
}

export function checkAllCart(checked: boolean): Promise<CartSummary> {
  return request<CartSummary>('PUT', '/open/nail/cart/check-all', { checked })
}

export function removeCartItem(id: string): Promise<CartSummary> {
  return request<CartSummary>('DELETE', `/open/nail/cart/items/${id}`)
}

export function clearCart(): Promise<CartSummary> {
  return request<CartSummary>('DELETE', '/open/nail/cart')
}
