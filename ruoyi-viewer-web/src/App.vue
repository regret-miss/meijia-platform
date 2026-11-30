<script setup lang="ts">
import GatePage from './pages/GatePage.vue';
import MeasurePage from './pages/MeasurePage.vue';
import SegmentPage from './pages/SegmentPage.vue';
import TryonPage from './pages/TryonPage.vue';
import Viewer3dPage from './pages/Viewer3dPage.vue';

// 方案 §11.7 B 只要求 /3d、/tryon、/measure 三条互不嵌套的全屏页，
// 页面数量少且无嵌套路由，因此用 pathname 直接分派，暂不引入 vue-router。
// /segment 是 §9-5 的端侧分割验证页，/gate 是 §11.5 的 S0 真机闸门页（都不属于产品页）。
const path = window.location.pathname.replace(/\/+$/, '');
</script>
<template>
  <Viewer3dPage v-if="path === '' || path === '/3d'" />
  <TryonPage v-else-if="path === '/tryon'" />
  <MeasurePage v-else-if="path === '/measure'" />
  <SegmentPage v-else-if="path === '/segment'" />
  <GatePage v-else-if="path === '/gate'" />
  <p v-else class="pending">该页面尚未实现：{{ path }}</p>
</template>
<style scoped>
.pending {
  padding: 24px;
  color: #888;
}
</style>
