<script setup lang="ts">
// 回到顶部按钮 —— 右下角悬浮,点击平滑滚动到页面顶部
// 用法:<BackToTop /> 或 <BackToTop :threshold="200" />
import { onBeforeUnmount, onMounted, ref } from 'vue'

interface Props {
  /** 滚动超过该距离(px)后显示按钮,0 表示始终显示 */
  threshold?: number
  /** 滚动到的目标位置(px) */
  target?: number
  /** 滚动行为 */
  behavior?: ScrollBehavior
}

const props = withDefaults(defineProps<Props>(), {
  threshold: 300,
  target: 0,
  behavior: 'smooth',
})

const visible = ref(false)

function onScroll() {
  visible.value = props.threshold === 0 || window.scrollY > props.threshold
}

function backToTop() {
  window.scrollTo({ top: props.target, behavior: props.behavior })
}

onMounted(() => {
  window.addEventListener('scroll', onScroll, { passive: true })
  onScroll()
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll)
})
</script>

<template>
  <Transition name="back-to-top">
    <button
      v-show="visible"
      class="back-to-top"
      type="button"
      aria-label="回到顶部"
      @click="backToTop"
    >
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path d="M12 19V5M5 12l7-7 7 7" />
      </svg>
    </button>
  </Transition>
</template>

<style scoped>
.back-to-top {
  position: fixed;
  right: var(--sp-6);
  bottom: var(--sp-6);
  z-index: 90;
  display: grid;
  place-items: center;
  width: 48px;
  height: 48px;
  border-radius: 50%;
  background: var(--color-bg-black);
  color: var(--color-text-inverse);
  box-shadow: var(--shadow-card);
  transition:
    background var(--dur-fast) var(--ease-out),
    transform var(--dur-fast) var(--ease-out);
}

.back-to-top svg {
  width: 22px;
  height: 22px;
  fill: none;
  stroke: currentColor;
  stroke-width: 2;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.back-to-top:hover {
  background: var(--color-text-main);
  transform: translateY(-2px);
}

.back-to-top-enter-active,
.back-to-top-leave-active {
  transition: opacity var(--dur-fast) var(--ease-out),
    transform var(--dur-fast) var(--ease-out);
}

.back-to-top-enter-from,
.back-to-top-leave-to {
  opacity: 0;
  transform: translateY(8px);
}
</style>
