// 消费者商品目录（ConsumerProductCatalogController）

/**
 * 雪花 ID：后端超出 JS 安全整数范围时会序列化成字符串（BigNumberSerializer），
 * 小 ID 仍是数字，因此统一按 number | string 处理，禁止 Number() 转换。
 */
export type SnowflakeId = number | string

export interface ProductCard {
  productId: SnowflakeId
  name: string
  description: string
  skuCount: number
  minPriceCent: number
  maxPriceCent: number
}

export interface SkuCard {
  skuId: SnowflakeId
  name: string
  priceCent: number
  stockQuantity: number
}

export interface ProductDetail {
  product: ProductCard
  skus: SkuCard[]
}

export interface CatalogPage {
  items: ProductCard[]
  /** 满页时给出下一段游标，null 表示已到末页 */
  nextAfterId: string | null
}