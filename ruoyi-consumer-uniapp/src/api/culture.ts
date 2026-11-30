// 文化内容公开目录（ConsumerCultureController）
import { request, apiBaseUrl, getSiteKey } from '@/utils/request'
import type { CatalogPage, PublicCard } from '@/types/culture'

const BASE = '/open/nail/culture'

/** 公开接口返回 ResponseEntity<R>，信封仍是 {code,msg,data}，request() 已兼容 */
export function cultureCatalog(afterId = 0): Promise<CatalogPage> {
  return request<CatalogPage>('GET', `${BASE}/elements`, { siteKey: getSiteKey(), afterId })
}

export function cultureElement(id: string): Promise<PublicCard> {
  return request<PublicCard>('GET', `${BASE}/elements/${id}`, { siteKey: getSiteKey() })
}

/** 公开图片，无需鉴权，可直接用于 <image :src> */
export function cultureImageUrl(id: string): string {
  return `${apiBaseUrl()}${BASE}/elements/${id}/image?siteKey=${encodeURIComponent(getSiteKey())}`
}
