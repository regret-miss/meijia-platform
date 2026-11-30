<script setup lang="ts">
// 404 —— 框架负责人维护
import { RouterLink } from 'vue-router'
</script>

<template>
  <section class="notfound">
    <div class="container">
      <h1>404</h1>
      <p>页面不存在或已迁移</p>
      <RouterLink class="btn btn--primary" to="/home">返回首页</RouterLink>
    </div>
  </section>
</template>

<style scoped>
.notfound {
  padding: var(--sp-16) 0;
  text-align: center;
}

.notfound h1 {
  font-size: 96px;
  color: var(--color-primary);
  line-height: 1;
}

.notfound p {
  margin: var(--sp-4) 0 var(--sp-8);
  color: var(--color-text-sub);
}
</style>
