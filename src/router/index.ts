import { createRouter, createWebHistory } from 'vue-router'
import DefaultLayout from '@/layouts/DefaultLayout.vue'
import home from './routes/home'
import products from './routes/products'
import membership from './routes/membership'
import business from './routes/business'

// =============================================================
// 路由汇总入口 —— ★ 唯一维护人:框架负责人
// 页面负责人【不要】改本文件,只改 routes/<page>.ts。
// 各页面路由的 path 以 / 开头(绝对路径),统一挂在 DefaultLayout 下。
// =============================================================

const pageRoutes = [...home, ...products, ...membership, ...business]

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      component: DefaultLayout,
      children: [
        { path: '', redirect: '/home' },
        ...pageRoutes,
        {
          path: '/loading',
          name: 'Loading',
          component: () => import('@/views/common/LoadingPage.vue'),
          meta: { title: '加载中' },
        },
        {
          path: '/:pathMatch(.*)*',
          name: 'NotFound',
          component: () => import('@/views/common/NotFound.vue'),
          meta: { title: '页面不存在' },
        },
      ],
    },
  ],
  // 页内锚点(如产品页 #feature-tab)平滑滚动;普通切换回到顶部;
  // to="#" 的空 hash 不匹配选择器,回退到顶部
  scrollBehavior: (to, _from, savedPosition) => {
    if (savedPosition) return savedPosition
    if (to.hash && to.hash.length > 1) {
      return { el: to.hash, behavior: 'smooth', top: 0 }
    }
    return { top: 0 }
  },
})

// 页面标题统一在这里设置
router.afterEach((to) => {
  const base = '指尖湘韵'
  document.title = to.meta.title ? `${to.meta.title} - ${base}` : base
})

export default router
