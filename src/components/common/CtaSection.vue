<script setup lang="ts">
// 底部 CTA 区块 —— 全站通用
import { RouterLink } from 'vue-router'
import type { CtaButton } from '@/api/types'

interface Props {
  title: string
  desc?: string
  buttons: CtaButton[]
  /** 深色底(默认) */
  dark?: boolean
}

withDefaults(defineProps<Props>(), {
  desc: '',
  dark: true,
})
</script>

<template>
  <section class="cta" :class="{ 'is-light': !dark }">
    <div class="container cta__inner">
      <h2 class="cta__title">{{ title }}</h2>
      <p v-if="desc" class="cta__desc">{{ desc }}</p>
      <div class="cta__buttons">
        <RouterLink
          v-for="b in buttons"
          :key="b.label"
          :to="b.to"
          class="btn"
          :class="`btn--${b.variant ?? (dark ? 'accent' : 'primary')}`"
        >
          {{ b.label }}
        </RouterLink>
      </div>
    </div>
  </section>
</template>

<style scoped>
.cta {
  background: radial-gradient(800px 400px at 30% 0%, var(--color-brand-deep) 0%, var(--color-bg-dark) 70%);
  color: #fff;
  padding: var(--sp-16) 0;
}

.cta.is-light {
  background: var(--color-bg-gray);
  color: var(--color-text-main);
}

.cta__inner {
  text-align: center;
}

.cta__title {
  font-size: var(--fs-h2);
  margin-bottom: var(--sp-3);
}

.cta__desc {
  color: rgba(255, 255, 255, 0.75);
  font-size: var(--fs-h3);
  margin-bottom: var(--sp-8);
}

.cta.is-light .cta__desc {
  color: var(--color-text-sub);
}

.cta__buttons {
  display: flex;
  justify-content: center;
  gap: var(--sp-4);
  flex-wrap: wrap;
}
</style>
