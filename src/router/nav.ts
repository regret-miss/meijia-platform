import type { RouteRecordRaw } from 'vue-router'
import home from './routes/home'
import products from './routes/products'
import membership from './routes/membership'
import business from './routes/business'

// =============================================================
// 路由导航助手 —— 框架负责人维护
// 依据技术方案 §7:AppHeader / AppFooter 内部读路由配置生成导航
// 这里只负责从各页面 routes/<page>.ts 的 meta 派生一级导航;
// 跨页共享的菜单/页脚文案配置统一放 src/mock/nav.ts(§10)
// =============================================================

export interface NavItem {
  path: string
  label: string
}

const allRoutes: RouteRecordRaw[] = [...home, ...products, ...membership, ...business]

export const navItems: NavItem[] = allRoutes
  .filter((r) => r.meta?.nav)
  .sort((a, b) => ((a.meta?.navOrder as number) ?? 99) - ((b.meta?.navOrder as number) ?? 99))
  .map((r) => ({ path: r.path, label: r.meta?.navLabel as string }))