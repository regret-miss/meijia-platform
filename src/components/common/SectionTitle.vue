<script setup lang="ts">
// 区块标题 —— 全站通用
interface Props {
  eyebrow?: string
  title: string
  subtitle?: string
  align?: 'left' | 'center'
}

withDefaults(defineProps<Props>(), {
  eyebrow: '',
  subtitle: '',
  align: 'center',
})
</script>

<template>
  <div class="section-title" :class="`is-${align}`">
    <p v-if="eyebrow" class="section-title__eyebrow">{{ eyebrow }}</p>
    <h2 class="section-title__title">{{ title }}</h2>
    <p v-if="subtitle" class="section-title__subtitle">{{ subtitle }}</p>
  </div>
</template>

<style scoped>
.section-title {
  margin-bottom: var(--sp-10);
}

.section-title.is-center {
  text-align: center;
}

.section-title__eyebrow {
  color: var(--color-primary);
  font-size: var(--fs-sm);
  font-weight: var(--fw-medium);
  letter-spacing: 0.12em;
  text-transform: uppercase;
  margin-bottom: var(--sp-2);
}

.section-title__title {
  font-size: var(--fs-h2);
  color: var(--color-text-main);
}

.section-title__subtitle {
  margin-top: var(--sp-3);
  color: var(--color-text-sub);
  font-size: var(--fs-body);
  max-width: 680px;
}

.section-title.is-center .section-title__subtitle {
  margin-inline: auto;
}
</style>
