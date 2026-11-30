<script setup lang="ts">
// 数字滚动 —— 进入视口后从 0 递增到 end(用于案例指标 3.5倍/113%)
import { onBeforeUnmount, onMounted, ref } from 'vue'

interface Props {
  end: number
  duration?: number
  decimals?: number
  prefix?: string
  suffix?: string
}

const props = withDefaults(defineProps<Props>(), {
  duration: 1500,
  decimals: 0,
  prefix: '',
  suffix: '',
})

const host = ref<HTMLElement | null>(null)
const display = ref('0')
let raf = 0
let io: IntersectionObserver | null = null

function run() {
  const start = performance.now()
  const tick = (now: number) => {
    const p = Math.min((now - start) / props.duration, 1)
    const eased = 1 - Math.pow(1 - p, 3) // easeOutCubic
    display.value = (props.end * eased).toFixed(props.decimals)
    if (p < 1) raf = requestAnimationFrame(tick)
  }
  raf = requestAnimationFrame(tick)
}

onMounted(() => {
  if (!host.value) return
  io = new IntersectionObserver(
    (entries) => {
      if (entries[0]?.isIntersecting) {
        run()
        io?.disconnect()
      }
    },
    { threshold: 0.4 }
  )
  io.observe(host.value)
})

onBeforeUnmount(() => {
  cancelAnimationFrame(raf)
  io?.disconnect()
})
</script>

<template>
  <span ref="host">{{ prefix }}{{ display }}{{ suffix }}</span>
</template>
