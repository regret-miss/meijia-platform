import type { RouteRecordRaw } from 'vue-router'

// ★ 本文件唯一维护人:hy(会员充值)

const routes: RouteRecordRaw[] = [
  {
    path: '/membership',
    name: 'Membership',
    component: () => import('@/views/membership/index.vue'),
    meta: { title: '会员充值', nav: true, navLabel: '会员充值', navOrder: 4 },
  },
]

export default routes
