<script setup lang="ts">
// 默认布局:Header + 页面内容 + Footer —— 框架负责人维护
// 四个页面都走这个布局;若将来某页需要全屏布局,再新增 layouts/BlankLayout.vue
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import AppHeader from '@/components/common/AppHeader.vue'
import AppFooter from '@/components/common/AppFooter.vue'
import BackToTop from '@/components/common/BackToTop.vue'

const route = useRoute()
// 路由标记了 overlayHeader 的页面(首页),首屏 Hero 需铺到页面最顶部,
// 由顶栏透明叠在其上,因此这里不再用 Header 高度顶开内容
const overlayHeader = computed(() => route.meta.overlayHeader === true)
</script>

<template>
  <div class="default-layout">
    <AppHeader />
    <main
      class="default-layout__main"
      :class="{ 'default-layout__main--overlay': overlayHeader }"
    >
      <RouterView />
    </main>
    <AppFooter />

    <!-- 右下角悬浮按钮:回到顶部(抽为公共组件,其他页面可直接复用) -->
    <BackToTop />
  </div>
</template>

<style scoped>
.default-layout {
  display: flex;
  min-height: 100vh;
  flex-direction: column;
}

.default-layout__main {
  flex: 1;
  /* 顶开 Header 的固定高度 */
  padding-top: var(--header-h);
}

/* 首屏 Hero 铺满整屏,顶栏透明叠在其上 */
.default-layout__main--overlay {
  padding-top: 0;
}
</style>
