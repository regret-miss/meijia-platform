<script setup lang="ts">
// 懒加载图片 —— 用 aspect-ratio 占位防布局抖动(CLS)
interface Props {
  src: string
  alt?: string
  /** 宽高比,如 16 / 9 或 1.5;不传则不占位 */
  ratio?: number
  /** 首屏图传 true:关闭懒加载并提升加载优先级 */
  eager?: boolean
}

withDefaults(defineProps<Props>(), {
  alt: '',
  ratio: undefined,
  eager: false,
})
</script>

<template>
  <div class="lazy-image" :style="ratio ? { aspectRatio: String(ratio) } : undefined">
    <img
      v-if="src"
      :src="src"
      :alt="alt"
      :loading="eager ? 'eager' : 'lazy'"
      :fetchpriority="eager ? 'high' : 'auto'"
      decoding="async"
    />
    <div v-else class="lazy-image__placeholder" aria-hidden="true"></div>
  </div>
</template>

<style scoped>
.lazy-image {
  position: relative;
  overflow: hidden;
  width: 100%;
  background: var(--color-bg-gray);
  border-radius: var(--radius-card);
}

.lazy-image img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.lazy-image__placeholder {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    100deg,
    var(--color-bg-gray) 30%,
    #eef0f4 50%,
    var(--color-bg-gray) 70%
  );
  background-size: 200% 100%;
  animation: shimmer 1.4s infinite;
}

@keyframes shimmer {
  to {
    background-position: -200% 0;
  }
}
</style>
