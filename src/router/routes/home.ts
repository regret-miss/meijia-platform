import type { RouteRecordRaw } from 'vue-router'

// ★ 本文件唯一维护人:stt(首页)
// 其他人只读;新增首页子路由(如 /home/news)也在此文件内完成。

const routes: RouteRecordRaw[] = [
  {
    path: '/home',
    name: 'Home',
    component: () => import('@/views/home/index.vue'),
    // overlayHeader:首页首屏是整屏 Hero,顶栏在页面顶部时透明叠在其上
    meta: { title: '首页', nav: true, navLabel: '首页', navOrder: 1, overlayHeader: true },
  },
]

export default routes
