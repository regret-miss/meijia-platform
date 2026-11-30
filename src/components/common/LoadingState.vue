<script setup lang="ts">
// =============================================================
// 全站通用「服务加载中」状态组件
// 原会员充值页 Loading 态抽离(动画与失败卡片样式 1:1 保留):
//   · 进入后转 50 秒显示加载失败卡片(1s 轮询计时,避免定时器节流误差)
//   · 「返回」向父级抛出 back 事件(由使用方决定回退/重置)
//   · 失败卡片「重试」在组件内部重新计时;「返回」同样抛出 back
// =============================================================
import { onBeforeUnmount, onMounted, ref } from 'vue'

const emit = defineEmits<{
  (e: 'back'): void
}>()

const LOAD_WAIT = 50_000

const failed = ref(false)
let tickTimer: ReturnType<typeof setInterval> | null = null
let loadStartTs = 0

function stopTimer() {
  if (tickTimer) {
    clearInterval(tickTimer)
    tickTimer = null
  }
}

function startTimer() {
  failed.value = false
  stopTimer()
  loadStartTs = Date.now()
  tickTimer = setInterval(() => {
    if (Date.now() - loadStartTs >= LOAD_WAIT) {
      stopTimer()
      failed.value = true
    }
  }, 1000)
}

onMounted(startTimer)
onBeforeUnmount(stopTimer)
</script>

<template>
  <div class="loading-state mem-panel mem-loading">
    <div class="mem-loading__anim" aria-hidden="true">
      <span v-for="(ch, i) in ['L', 'O', 'A', 'D', 'I', 'N', 'G', '.', '.']" :key="i" class="mem-loading__char">{{ ch }}</span>
    </div>
    <h2 class="mem-loading__title">Loading, please wait...</h2>
    <p class="mem-loading__desc">Preparing your service, please do not close this page.</p>
    <div class="mem-loading__actions">
      <button class="btn btn--outline" type="button" @click="emit('back')">返回</button>
    </div>

    <!-- 加载失败弹窗卡片(From Uiverse.io by vaibhavchandranv) -->
    <div v-if="failed" class="mem-fail-overlay" role="dialog" aria-modal="true" aria-label="Loading failed">
      <div class="mem-fail-card">
        <div class="mem-fail-card__head">⚠ Loading Failed</div>
        <div class="mem-fail-card__content">
          Failed to connect to server. This may be caused by unstable network or request timeout. Please check network and retry.
          <div class="mem-fail-card__btns">
            <button type="button" class="mem-fail-card__button" @click="emit('back')">返回</button>
            <button type="button" class="mem-fail-card__button" @click="startTimer">重试</button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.loading-state {
  --fs-load-anim: 28px; // 加载动画字号
  --fs-card: 18px; // 失败弹窗卡片字号
  --mem-load-shadow: #919191; // 加载动画文字投影
  --mem-overlay: #d4d7de; // 弹窗遮罩(不透明灰,完全遮住背后内容)
  --mem-z-overlay: 1000; // 弹窗层级
  --mem-card-bg: #ff66a3; // 失败弹窗卡片
  --mem-card-ink: #000000;
  --mem-card-head: #ffffff;
  --mem-btn-ok: #4ade80; // 弹窗按钮
  --mem-btn-hover: #1ac2ff;
}

.mem-panel {
  max-width: 720px;
  margin: 0 auto;
}

.mem-loading {
  text-align: center;
  padding: var(--sp-16) 0;
}

// 逐字淡入淡出加载动画(From Uiverse.io by Praashoo7)
.mem-loading__anim {
  display: inline-flex;
  font-size: var(--fs-load-anim);
  font-weight: 700;
  letter-spacing: 0.5em;
  color: var(--color-text-primary);
  text-shadow: 2px 2px 3px var(--mem-load-shadow);
}

.mem-loading__char {
  opacity: 0;
  animation: mem-pass 2s ease-in-out infinite;

  @for $i from 1 through 9 {
    &:nth-child(#{$i}) {
      animation-delay: #{0.2 * $i}s;
    }
  }
}

@keyframes mem-pass {
  0% {
    opacity: 1;
  }

  50% {
    opacity: 0;
  }

  100% {
    opacity: 1;
  }
}

// ---------- 加载失败弹窗卡片(From Uiverse.io by vaibhavchandranv) ----------
.mem-fail-overlay {
  position: fixed;
  inset: 0;
  z-index: var(--mem-z-overlay);
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--mem-overlay);
}

.mem-fail-card {
  // 整体为视口宽度的 25%,上下左右居中,字号随 --fs-card 放大
  width: 25vw;
  min-width: 320px;
  max-width: 640px;
  translate: -6px -6px;
  background: var(--mem-card-bg);
  border: 3px solid var(--mem-card-ink);
  box-shadow: 12px 12px 0 var(--mem-card-ink);
  overflow: hidden;
  transition: all 0.3s ease;

  &:hover {
    translate: -6px;
  }
}

.mem-fail-card__head {
  font-size: var(--fs-card);
  font-weight: 900;
  width: 100%;
  background: var(--mem-card-head);
  padding: 10px 16px;
  color: var(--mem-card-ink);
  border-bottom: 3px solid var(--mem-card-ink);
}

.mem-fail-card__content {
  padding: 16px;
  font-size: var(--fs-card);
  font-weight: 600;
  color: var(--mem-card-ink);
}

.mem-fail-card__btns {
  display: flex;
  justify-content: flex-end;
  gap: var(--sp-3);
  margin-top: var(--sp-4);
}

.mem-fail-card__button {
  padding: 8px 16px;
  font-size: var(--fs-card);
  white-space: nowrap;
  border: 3px solid var(--mem-card-ink);
  box-shadow: 3px 3px 0 var(--mem-card-ink);
  font-weight: 750;
  font-family: inherit;
  background: var(--mem-btn-ok);
  transition: all 0.3s ease;
  cursor: pointer;

  &:hover {
    translate: 1.5px 1.5px;
    box-shadow: 1.5px 1.5px 0 var(--mem-card-ink);
    background: var(--mem-btn-hover);
  }

  &:active {
    translate: 3px 3px;
    box-shadow: 0 0 0 var(--mem-card-ink);
  }
}

.mem-loading__title {
  font-size: var(--fs-h2);
  margin: var(--sp-6) 0 var(--sp-2);
}

.mem-loading__desc {
  color: var(--color-text-sub);
}

.mem-loading__actions {
  display: flex;
  justify-content: center;
  gap: var(--sp-4);
  margin-top: var(--sp-8);
}
</style>
