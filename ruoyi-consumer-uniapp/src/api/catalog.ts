// 消费者商品目录（ConsumerProductCatalogController）：只读，租户由服务端会话决定
import { request } from '@/utils/request'
import type { CatalogPage, ProductDetail, SnowflakeId } from '@/types/catalog'

const BASE = '/open/nail/products'

export function listProducts(afterId: string | number = '0'): Promise<CatalogPage> {
  return request<CatalogPage>('GET', BASE, { afterId })
}

export function getProduct(productId: SnowflakeId): Promise<ProductDetail> {
  return request<ProductDetail>('GET', `${BASE}/${productId}`)
}