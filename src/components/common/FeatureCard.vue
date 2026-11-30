<script setup lang="ts">
// 通用功能卡片 —— 首页 AI 方案卡 / 产品页 App 卡 / 奖项卡
import { RouterLink } from 'vue-router'
import LazyImage from '@/components/common/LazyImage.vue'

interface Props {
  image?: string
  icon?: string
  title: string
  desc?: string
  /** 传了则整卡可点击 */
  to?: string
  /** 卡片风格 */
  variant?: 'default' | 'plain'
}

withDefaults(defineProps<Props>(), {
  image: '',
  icon: '',
  desc: '',
  to: '',
  variant: 'default',
})
</script>

<template>
  <component
    :is="to ? RouterLink : 'article'"
    class="feature-card"
    :class="[`is-${variant}`]"
    v-bind="to ? { to } : {}"
  >
    <LazyImage v-if="image" :src="image" :alt="title" :ratio="16 / 9" />
    <div v-else-if="icon" class="feature-card__icon" aria-hidden="true">{{ icon }}</div>
    <h3 class="feature-card__title">{{ title }}</h3>
    <p v-if="desc" class="feature-card__desc">{{ desc }}</p>
    <span v-if="to" class="feature-card__more">了解更多 →</span>
  </component>
</template>

<style scoped>
.feature-card {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-6);
  border-radius: var(--radius-card);
  background: #fff;
  border: 1px solid var(--color-border);
  transition:
    transform var(--dur-mid) var(--ease-out),
    box-shadow var(--dur-mid) var(--ease-out);
}

.feature-card:hover {
  transform: translateY(-4px);
  box-shadow: var(--shadow-hover);
}

.feature-card.is-plain {
  background: transparent;
  border: none;
  padding: var(--sp-4);
}

.feature-card__icon {
  display: grid;
  place-items: center;
  width: 56px;
  height: 56px;
  font-size: 26px;
  border-radius: var(--radius-card);
  background: var(--color-primary-soft);
  color: var(--color-primary);
}

.feature-card__title {
  font-size: var(--fs-h3);
}

.feature-card__desc {
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
  flex: 1;
}

.feature-card__more {
  color: var(--color-primary);
  font-size: var(--fs-sm);
  font-weight: var(--fw-medium);
}
</style>
