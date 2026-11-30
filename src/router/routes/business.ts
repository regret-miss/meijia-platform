import type { RouteRecordRaw } from 'vue-router'

// ★ 本文件唯一维护人:lqy(B 端企业方案介绍)

const routes: RouteRecordRaw[] = [
  {
    path: '/business',
    name: 'Business',
    component: () => import('@/views/business/index.vue'),
    meta: { title: 'B端企业方案', nav: true, navLabel: '企业方案', navOrder: 2 },
  },
  {
    path: '/business/solutions/:id',
    name: 'BusinessSolutionDetail',
    component: () => import('@/views/business/solution.vue'),
    meta: { title: '方案详情' },
  },
  {
    path: '/business/contact',
    name: 'BusinessContact',
    component: () => import('@/views/business/contact.vue'),
    meta: { title: '联系我们' },
  },
]

export default routes
