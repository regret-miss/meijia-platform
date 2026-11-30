// =============================================================
// 素材引用统一入口 —— 框架负责人维护
// 页面负责人在 views/<page>/data.ts 里用 asset('home/xxx.webp') 登记图片路径
// 将来接入 CDN 只需改这里,页面代码不动。
// =============================================================

const modules = import.meta.glob('@/assets/**/*.{webp,png,jpg,jpeg,svg,gif}', {
  eager: true,
  query: '?url',
  import: 'default',
}) as Record<string, string>

/**
 * 解析 src/assets 下的素材路径
 * @example asset('home/home-hero-banner-01.webp')
 */
export function asset(path: string): string {
  const cdnBase = import.meta.env.VITE_CDN_BASE as string | undefined
  if (cdnBase) return `${cdnBase.replace(/\/$/, '')}/${path}`

  const key = `/src/assets/${path}`
  const url = modules[key]
  if (!url) {
    // 开发期给出明确提示,避免图片静默 404 难以排查
    console.warn(`[asset] 未找到素材: src/assets/${path}`)
    return ''
  }
  return url
}
