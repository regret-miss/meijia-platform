import type { RouteRecordRaw } from 'vue-router'

// ★ 本文件唯一维护人:zyf(C 端产品功能介绍)

const routes: RouteRecordRaw[] = [
  {
    path: '/products',
    name: 'Products',
    component: () => import('@/views/products/index.vue'),
    meta: { title: '产品功能', nav: true, navLabel: '产品功能', navOrder: 3 },
  },
]

export default routes
