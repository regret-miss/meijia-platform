<script setup lang="ts">
// =============================================================
// C 端产品功能介绍 —— ★ 唯一维护人:zyf
// 参考: https://www.perfectcorp.com/zh-cn/business/solutions/online-service/makeup
// 视觉:黑白灰极简 + 粉色 #EC0066 强调
// =============================================================
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import SectionTitle from '@/components/common/SectionTitle.vue'
import LazyImage from '@/components/common/LazyImage.vue'
import CountUp from '@/components/common/CountUp.vue'
import SuccessStoryCarousel from '@/components/common/SuccessStoryCarousel.vue'
import CtaSection from '@/components/common/CtaSection.vue'
import { asset } from '@/utils/assets'
import {
  hero,
  stats,
  featureTabs,
  featureTabBg,
  valueCards,
  topCta,
  advantages,
  platforms,
  stories,
  bottomCta,
} from './data'

// Tab 切换逻辑(支持箭头 + dots + nav 点击)
const activeTab = ref(featureTabs[0].key)
const currentIdx = computed(() => featureTabs.findIndex((t) => t.key === activeTab.value))
const currentTab = computed(() => featureTabs[currentIdx.value])

// ---------- 自动轮播(模拟参考页"变妆容"视频的自动播放) ----------
const AUTO_MS = 4000
const isPaused = ref(false)   // 鼠标悬停在区域上时暂停
let autoTimer: number | undefined

function advance(step: number) {
  const idx = currentIdx.value
  activeTab.value = featureTabs[(idx + step + featureTabs.length) % featureTabs.length].key
}
function stopAuto() {
  if (autoTimer !== undefined) {
    clearInterval(autoTimer)
    autoTimer = undefined
  }
}
function startAuto() {
  stopAuto()
  autoTimer = window.setInterval(() => {
    if (!isPaused.value) advance(1)
  }, AUTO_MS)
}
// 手动切换后重新计时,避免刚点完就自动跳走
function selectTab(key: string) {
  activeTab.value = key
  startAuto()
}

// 统计数字:每次滚动进入视口时重新挂载 CountUp,重播一次计数动画
const statsEl = ref<HTMLElement | null>(null)
const statsRound = ref(0)
let statsIO: IntersectionObserver | null = null

onMounted(() => {
  startAuto()
  if (!statsEl.value) return
  let wasIn = false
  statsIO = new IntersectionObserver(
    (entries) => {
      const isIn = entries[0]?.isIntersecting ?? false
      if (isIn && !wasIn) statsRound.value += 1
      wasIn = isIn
    },
    { threshold: 0.3 }
  )
  statsIO.observe(statsEl.value)
})

onBeforeUnmount(() => {
  stopAuto()
  statsIO?.disconnect()
})
</script>

<template>
  <!-- ★ 页面级覆盖 tokens:黑白灰 + 粉色强调 -->
  <div class="page-products" id="top">

    <!-- ========== 1. Hero:白底左文右媒体 ========== -->
    <section class="prod-hero" :style="{ backgroundImage: `url(${hero.bg})` }">
      <div class="container prod-hero__grid">
        <div class="prod-hero__text">
          <h1 class="prod-hero__title">{{ hero.title }}</h1>
          <p class="prod-hero__desc">{{ hero.desc }}</p>
          <div class="prod-hero__ctas">
            <RouterLink
              v-for="b in hero.ctas"
              :key="b.label"
              :to="b.to"
              class="btn"
              :class="`btn--${b.variant}`"
            >
              {{ b.label }}
            </RouterLink>
          </div>
        </div>
        <div class="prod-hero__media">
          <div class="prod-hero__media-frame">
            <LazyImage :src="hero.media" alt="AI 虚拟试甲效果" :ratio="16 / 9" />
          </div>
        </div>
      </div>
    </section>

    <!-- ========== 2. Tab 链接行 ========== -->
    <nav class="prod-links">
      <div class="container">
        <RouterLink to="#feature-tab" class="prod-links__item is-active">功能特色</RouterLink>
        <RouterLink to="/membership" class="prod-links__item">服务计划 & 价格</RouterLink>
      </div>
    </nav>

    <!-- ========== 3. 统计数据(黑白灰) ========== -->
    <section class="prod-stats">
      <div class="container">
        <p class="prod-stats__eyebrow">Results</p>
        <h2 class="prod-stats__title">科技赋能 × 创意生产 × 体验升级</h2>
        <div class="prod-stat-grid" ref="statsEl">
          <div v-for="(s, i) in stats" :key="i" class="prod-stat">
            <p class="prod-stat__value">
              <CountUp
                :key="`${statsRound}-${i}`"
                :end="s.value"
                :decimals="(s as any).decimals ?? (Number.isInteger(s.value) ? 0 : 1)"
              />
              <span class="prod-stat__suffix">{{ s.suffix }}</span>
            </p>
            <p class="prod-stat__label">{{ s.label }}</p>
          </div>
        </div>
        <p class="prod-stats__foot" v-if="stats[0]?.foot">{{ stats[0].foot }}</p>
      </div>
    </section>

    <!-- ========== 4. 功能特色 Tab(参考页精确复刻) ========== -->
    <section class="prod-feature-tab" id="feature-tab" :style="{ backgroundImage: `url(${featureTabBg})` }">
      <div
        class="container prod-feature-tab__stage"
        @mouseenter="isPaused = true"
        @mouseleave="isPaused = false"
      >
        <h2 class="prod-feature-tab__title">AI智能驱动,3D微雕工艺,重塑指尖美学标准。</h2>

        <!-- 白色圆角卡片:胶囊标签栏 + 左图右文 -->
        <div class="prod-feature-tab__card">
          <!-- 7 品类胶囊标签 -->
          <nav class="prod-feature-tab__nav">
            <button
              v-for="t in featureTabs"
              :key="t.key"
              class="prod-feature-tab__btn"
              :class="{ 'is-active': activeTab === t.key }"
              @click="selectTab(t.key)"
            >
              {{ t.label }}
            </button>
          </nav>

          <Transition name="prod-fade" mode="out-in">
            <div :key="currentTab.key" class="prod-feature-tab__slide">
              <!-- 左:视频 + dots -->
              <div class="prod-feature-tab__left">
                <div class="prod-feature-tab__img-wrap">
                  <LazyImage :src="currentTab.image" :alt="currentTab.label" :ratio="1 / 1" />
                </div>
                <!-- 7 dots 指示器 -->
                <div class="prod-feature-tab__dots">
                  <button
                    v-for="(t, i) in featureTabs"
                    :key="t.key"
                    class="prod-feature-tab__dot"
                    :class="{ 'is-active': activeTab === t.key }"
                    :style="{ width: activeTab === t.key ? '59px' : '12px' }"
                    :aria-label="`${i + 1} / ${featureTabs.length}`"
                    @click="selectTab(t.key)"
                  />
                </div>
              </div>

              <!-- 右:介绍文字 -->
              <div class="prod-feature-tab__right">
                <h3 class="prod-feature-tab__cat">{{ currentTab.label }}</h3>
                <p class="prod-feature-tab__desc">{{ currentTab.heading }}</p>
                <div class="prod-feature-tab__adjusts-wrap">
                  <p class="prod-feature-tab__adjusts-label">可支持调节:</p>
                  <ul class="prod-feature-tab__adjusts">
                    <li
                      v-for="(a, i) in currentTab.adjusts"
                      :key="i"
                      class="prod-feature-tab__adjust-item"
                    >
                      <span class="prod-feature-tab__adjust-row">
                        <span class="prod-feature-tab__check">✓</span>
                        <span>{{ typeof a === 'string' ? a : a.label }}</span>
                      </span>
                      <!-- 带子项的父项(如「质地」)展开成缩进小圆点列表 -->
                      <ul v-if="typeof a !== 'string'" class="prod-feature-tab__subs">
                        <li v-for="c in a.children" :key="c">{{ c }}</li>
                      </ul>
                    </li>
                  </ul>
                </div>
                <RouterLink class="prod-feature-tab__cta" :to="currentTab.cta.to">
                  {{ currentTab.cta.label }} →
                </RouterLink>
              </div>
            </div>
          </Transition>
        </div>
      </div>
    </section>

    <!-- ========== 5. 商业价值 3 列 ========== -->
    <section class="prod-value">
      <div class="container">
        <h2 class="prod-section-title">三大核心卖点,构筑产品竞争壁垒</h2>
        <div class="prod-value__grid">
          <article v-for="v in valueCards" :key="v.title" class="prod-value__card">
            <img class="prod-value__img" :src="v.image" :alt="v.title" />
            <h3 class="prod-value__title">{{ v.title }}</h3>
            <p class="prod-value__desc">{{ v.body }}</p>
          </article>
        </div>
        <div class="prod-value__more">
          <RouterLink class="prod-value__more-link" to="/membership">
            了解方案及价格 <span aria-hidden="true">→</span>
          </RouterLink>
        </div>
      </div>
    </section>

    <!-- ========== 6. 顶部 CTA(浅灰 #F2F2F2,左文右图) ========== -->
    <section class="prod-top-cta">
      <div class="container prod-top-cta__grid">
        <div class="prod-top-cta__text">
          <h3 class="prod-top-cta__title">{{ topCta.title }}</h3>
          <ul class="prod-top-cta__features">
            <li v-for="f in topCta.features" :key="f">
              <span class="prod-top-cta__bullet"></span>{{ f }}
            </li>
          </ul>
          <div class="prod-top-cta__buttons">
            <RouterLink
              v-for="b in topCta.ctas"
              :key="b.label"
              :to="b.to"
              class="btn"
              :class="`btn--${b.variant}`"
            >
              {{ b.label }}
            </RouterLink>
          </div>
        </div>
        <div class="prod-top-cta__media">
          <LazyImage :src="topCta.image" alt="AI 穿戴甲试戴演示" :ratio="541 / 720" />
        </div>
      </div>
    </section>

    <!-- ========== 7. 全链路数字技术优势(3 张优势卡) ========== -->
    <section class="prod-advantage">
      <div class="container">
        <h2 class="prod-section-title">全链路数字技术优势</h2>
        <div class="prod-advantage__grid">
          <article v-for="(a, i) in advantages" :key="a.title" class="prod-advantage__card">
            <span class="prod-advantage__num">0{{ i + 1 }}</span>
            <h3 class="prod-advantage__title">{{ a.title }}</h3>
            <p class="prod-advantage__desc">{{ a.body }}</p>
          </article>
        </div>
      </div>
    </section>

    <!-- ========== 8. 平台集成 ========== -->
    <section class="prod-platform">
      <div class="container">
        <h2 class="prod-section-title">线上线下融合,打造无缝定制体验</h2>
        <div class="prod-platform__grid">
          <RouterLink
            v-for="p in platforms"
            :key="p.name"
            class="prod-platform__card"
            :to="p.to"
          >
            <div class="prod-platform__media">
              <LazyImage :src="p.image" :alt="p.name" :ratio="16 / 9" />
            </div>
            <div class="prod-platform__body">
              <p class="prod-platform__hint">湖湘非遗纹样</p>
              <h3 class="prod-platform__name">{{ p.name }}</h3>
              <span class="prod-platform__cta">{{ p.cta }} →</span>
            </div>
          </RouterLink>
        </div>
      </div>
    </section>

    <!-- ========== 8. 成功案例轮播 ========== -->
    <section class="prod-stories">
      <div class="container">
        <h2 class="prod-section-title">运营现状与成果</h2>
        <SuccessStoryCarousel :stories="stories" />
      </div>
    </section>

    <!-- ========== 9. 底部 CTA(全站公共组件,与首页同款) ========== -->
    <CtaSection :title="bottomCta.title" :desc="bottomCta.desc" :buttons="bottomCta.buttons" />
  </div>
</template>

<style scoped>
@use '@/styles/mixins.scss' as *;

/* ========== 页面级覆盖 tokens:黑白灰 + 粉色强调 ========== */
.page-products {
  --color-primary: #ec0066;       /* 参考页品牌粉 */
  --color-accent: #ec0066;
  --color-text-main: #212529;     /* 深灰文字 */
  --color-text-sub: #6c6c6c;     /* 次文字 */
  --color-bg-gray: #f2f2f2;       /* 参考页浅灰 */
  --color-border: #d7d7d7;
  --color-bg-dark: #111111;
  color: var(--color-text-main);
  background: #ffffff;
}

/* 覆盖 btn--accent 粉色 */
.page-products :deep(.btn--accent) {
  background-color: var(--color-primary);
  border-color: var(--color-primary);
  color: #fff;
}
.page-products :deep(.btn--accent:hover) {
  background-color: #d40059;
  border-color: #d40059;
}
.page-products :deep(.btn--outline) {
  background-color: transparent;
  border-color: var(--color-text-main);
  color: var(--color-text-main);
}
.page-products :deep(.btn--outline:hover) {
  background-color: var(--color-text-main);
  color: #fff;
}

/* ========== 通用区块标题 ========== */
.prod-section-title {
  font-size: clamp(24px, 4vw, 36px);
  font-weight: var(--fw-bold);
  text-align: center;
  margin: 0 0 var(--sp-10);
  color: var(--color-text-main);
}

/* ========== Hero(紧凑比例对齐参考页) ========== */
.prod-hero {
  padding: clamp(48px, 6vw, 96px) 0 clamp(40px, 5vw, 80px);
  background-color: var(--color-bg-gray);   /* 兜底色,图片加载前显示 */
  background-position: center;
  background-size: cover;
  background-repeat: no-repeat;
}
.prod-hero__grid {
  display: grid;
  grid-template-columns: 1fr 1.4fr;   /* 右侧图片列加宽,整体变大 */
  gap: clamp(32px, 5vw, 72px);
  align-items: center;
}
.prod-hero__title {
  font-size: clamp(20px, 2.8vw, 32px);
  font-weight: var(--fw-bold);
  line-height: 1.25;
  color: var(--color-text-main);
  margin: 0 0 var(--sp-3);
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.prod-hero__desc {
  font-size: var(--fs-body);
  color: var(--color-text-sub);
  line-height: var(--lh-normal);
  margin: 0 0 var(--sp-10);   /* 描述与按钮之间留出更宽间距 */
  max-width: 520px;
}
.prod-hero__ctas {
  display: flex;
  gap: var(--sp-4);
  flex-wrap: wrap;
}
/* 参考页 Hero 次按钮:白底 + 粉字 + 浅灰描边(白底 Hero 上必须留描边才可见) */
.prod-hero__ctas :deep(.btn--outline) {
  background-color: #ffffff;
  border-color: var(--color-border);
  color: var(--color-primary);
}
.prod-hero__ctas :deep(.btn--outline:hover) {
  background-color: var(--color-primary);
  border-color: var(--color-primary);
  color: #ffffff;
}
.prod-hero__media {
  position: relative;
}
.prod-hero__media-frame {
  position: relative;
  /* 无圆角、无阴影、背景纯白 = 与 Hero 区完美融合 */
  background: #ffffff;
}

/* ========== Tab 链接行(参考页:白色胶囊容器浮在 Hero 下缘) ========== */
.prod-links {
  background: transparent;
  position: relative;
  z-index: 5;
  margin-top: calc(-1 * var(--sp-8));
}
.prod-links .container {
  display: flex;
  justify-content: center;
  width: fit-content;
  background: #ffffff;
  border-radius: 999px;
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.06);
  padding: var(--sp-3) var(--sp-6);
}
/* 容器内的文字标签,激活态为粉色 + 粉色下划线 */
.prod-links__item {
  position: relative;
  display: inline-flex;
  align-items: center;
  font-size: var(--fs-h3);
  color: var(--color-text-main);
  padding: var(--sp-4) var(--sp-8);
  text-decoration: none;
  transition: color var(--dur-fast) var(--ease-out);
}
.prod-links__item.is-active {
  color: var(--color-primary);
  font-weight: var(--fw-medium);
}
.prod-links__item.is-active::after {
  content: '';
  position: absolute;
  left: var(--sp-8);
  right: var(--sp-8);
  bottom: var(--sp-3);
  height: 2px;
  background: var(--color-primary);
}
.prod-links__item:hover {
  color: var(--color-primary);
}

/* ========== 统计数据 ========== */
.prod-stats {
  padding: var(--sp-section) 0;
  background: #ffffff;
  text-align: center;
}
.prod-stats__eyebrow {
  font-size: var(--fs-xs);
  color: var(--color-primary);
  font-weight: var(--fw-medium);
  letter-spacing: 0.15em;
  margin: 0 0 var(--sp-3);
  text-transform: uppercase;
}
.prod-stats__title {
  font-size: clamp(24px, 3.5vw, 36px);
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
  margin: 0 0 var(--sp-16);
}
.prod-stat-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: var(--sp-10);
  max-width: 960px;
  margin: 0 auto;
}
.prod-stat__value {
  font-size: clamp(48px, 7vw, 80px);
  font-weight: var(--fw-bold);
  color: var(--color-primary);
  line-height: 1;
  margin-bottom: var(--sp-3);
}
.prod-stat__suffix {
  font-size: 0.5em;
  font-weight: var(--fw-medium);
}
.prod-stat__label {
  font-size: var(--fs-body);
  color: var(--color-text-main);
}
.prod-stats__foot {
  margin-top: var(--sp-8);
  font-size: var(--fs-body);
  color: var(--color-text-sub);
  opacity: 0.8;
}

/* ========== 功能特色 Tab(参考页精确复刻) ========== */
.prod-feature-tab {
  background-color: var(--color-bg-gray);   /* 兜底色,图片加载前显示 */
  background-position: center;
  background-size: cover;
  background-repeat: no-repeat;
  padding: var(--sp-section) 0;
}
.prod-feature-tab__title {
  font-size: clamp(22px, 3vw, 30px);
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
  text-align: center;
  margin: 0 0 var(--sp-10);
}
/* 白色圆角卡片:承载胶囊标签 + 左图右文 */
.prod-feature-tab__card {
  position: relative;
  background: #ffffff;
  border-radius: 16px;
  padding: clamp(24px, 3vw, 40px) clamp(20px, 3vw, 40px) clamp(32px, 4vw, 48px);
}
/* 胶囊标签栏 */
.prod-feature-tab__nav {
  display: flex;
  justify-content: center;
  flex-wrap: wrap;
  gap: var(--sp-3);
  margin-bottom: clamp(24px, 3vw, 40px);
}
.prod-feature-tab__btn {
  border: none;
  background: #f2f2f2;                          /* 未激活:浅灰底 + 深字 */
  color: var(--color-text-main);
  font-size: var(--fs-body);
  font-weight: var(--fw-medium);
  border-radius: 999px;
  padding: var(--sp-2) var(--sp-6);
  cursor: pointer;
  transition:
    background var(--dur-fast) var(--ease-out),
    color var(--dur-fast) var(--ease-out);
}
.prod-feature-tab__btn.is-active {
  background: var(--color-primary);             /* 激活:粉色实心 + 白字 */
  color: #ffffff;
}
.prod-feature-tab__btn:hover:not(.is-active) {
  background: #e8e8e8;
}
/* 左图右文 grid,版心全宽 */
.prod-feature-tab__slide {
  display: grid;
  grid-template-columns: 406px 1fr;
  gap: clamp(32px, 5vw, 64px);
  align-items: stretch;
  min-height: 540px;   /* 固定卡片内容高度,切换标签时白底大小不跳动 */
}
/* 左:视频 + dots */
.prod-feature-tab__left {
  display: flex;
  flex-direction: column;
  align-items: center;
}
.prod-feature-tab__img-wrap {
  position: relative;
  width: 406px;
  max-width: 100%;
  margin-bottom: var(--sp-10);
}
.prod-feature-tab__stage {
  position: relative;
}
/* 7 dots 指示器 */
.prod-feature-tab__dots {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 4px;
  width: 406px;
  max-width: 100%;
}
.prod-feature-tab__dot {
  height: 4px;
  width: 12px;
  border-radius: 2px;
  border: none;
  background: #d0d0d0;        /* 未激活:中灰色虚线感,在浅灰背景上清晰可见 */
  cursor: pointer;
  padding: 0;
  transition:
    width var(--dur-mid) var(--ease-out),
    background var(--dur-mid) var(--ease-out);
}
.prod-feature-tab__dot.is-active {
  background: linear-gradient(270deg, #f23b77, #fc9446);  /* 激活:粉橙渐变 */
  width: 59px;
}
/* 右:介绍文字 */
.prod-feature-tab__right {
  padding-top: var(--sp-6);
  display: flex;
  flex-direction: column;
  justify-content: center; /* 与左侧方形图片等高时垂直居中,消除底部大片留白 */
}
.prod-feature-tab__cat {
  font-size: 26px;
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
  margin: 0 0 var(--sp-4);
}
.prod-feature-tab__desc {
  font-size: 17px;
  color: var(--color-text-main);
  line-height: 1.7;
  margin: 0 0 var(--sp-6);
}
.prod-feature-tab__adjusts-wrap { margin-bottom: var(--sp-6); }
.prod-feature-tab__adjusts-label {
  font-size: 17px;
  color: var(--color-text-main);
  margin: 0 0 var(--sp-3);
}
.prod-feature-tab__adjusts {
  list-style: none;
  padding: 0;
  margin: 0;
  display: flex;
  flex-direction: column;   /* 参考页为单列 */
  gap: var(--sp-2);
}
.prod-feature-tab__adjust-item {
  font-size: 17px;
  color: var(--color-text-main);
}
.prod-feature-tab__adjust-row {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
}
/* 嵌套子项(如「质地」→ 哑光 / 缎面 / 水润 / 珠光) */
.prod-feature-tab__subs {
  list-style: none;
  padding: 0;
  margin: var(--sp-1) 0 0 var(--sp-8);
  display: flex;
  flex-direction: column;
  gap: var(--sp-1);
}
.prod-feature-tab__subs li {
  position: relative;
  padding-left: var(--sp-4);
  font-size: 16px;
  color: var(--color-text-main);
}
.prod-feature-tab__subs li::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0.7em;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: var(--color-text-sub);
}
.prod-feature-tab__check {
  color: var(--color-primary);
  font-weight: var(--fw-bold);
  font-size: 13px;
}
.prod-feature-tab__cta {
  display: inline-block;
  color: var(--color-primary);
  font-size: var(--fs-sm);
  font-weight: var(--fw-medium);
  text-decoration: none;
}
/* 过渡 */
.prod-fade-enter-active,
.prod-fade-leave-active {
  transition: opacity var(--dur-fast) var(--ease-out);
}
.prod-fade-enter-from,
.prod-fade-leave-to {
  opacity: 0;
}

/* ========== 商业价值 ========== */
.prod-value {
  padding: var(--sp-section) 0;
  background: #fff;
}
.prod-value__grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: var(--sp-6);
}
.prod-value__card {
  padding: var(--sp-8) var(--sp-6);
  border-radius: var(--radius-card);
  background: #fff;
  border: 1px solid var(--color-border);
  text-align: center;
  transition: box-shadow var(--dur-mid) var(--ease-out);
}
.prod-value__card:hover {
  box-shadow: 0 10px 30px rgba(0, 0, 0, 0.06);
}
.prod-value__desc {
  font-size: var(--fs-body);
  color: var(--color-text-sub);
  line-height: 1.7;
  margin: 0;
}
.prod-value__img {
  display: block;
  width: 112px;
  height: 112px;
  margin: 0 auto var(--sp-4);
}
.prod-value__title {
  font-size: var(--fs-h3);
  color: var(--color-text-main);
  margin: 0 0 var(--sp-2);
}
/* 区块下方「了解方案及价格」粉色文字按钮(参考页样式) */
.prod-value__more {
  margin-top: var(--sp-10);
  text-align: center;
}
.prod-value__more-link {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-1);
  font-size: var(--fs-body);
  font-weight: var(--fw-medium);
  color: var(--color-primary);
  text-decoration: none;
}
.prod-value__more-link:hover {
  text-decoration: underline;
}

/* ========== 顶部 CTA(浅灰,左图右文) ========== */
.prod-top-cta {
  background: var(--color-bg-gray);
  padding: var(--sp-section) 0;
}
.prod-top-cta__grid {
  display: grid;
  grid-template-columns: 1fr 1.35fr;   /* 右侧图片列加宽 */
  gap: clamp(32px, 6vw, 80px);
  align-items: center;
}
.prod-top-cta__media {
  /* 弧形设计图:不加圆角/阴影/底色,与浅灰区块自然融合 */
  align-self: center;
  max-width: 480px;      /* 整体缩小,比例不变 */
  margin-left: auto;     /* 靠右对齐 */
}
.prod-top-cta__text {
  padding-left: 80px;   /* 文字整体右移,与右侧弧形图片呼应 */
}
.prod-top-cta__title {
  font-size: clamp(22px, 3.5vw, 34px);
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
  margin: 0 0 var(--sp-6);
  line-height: var(--lh-tight);
  white-space: pre-line;
}
.prod-top-cta__features {
  list-style: none;
  padding: 0;
  margin: 0 0 var(--sp-8);
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}
.prod-top-cta__features li {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  font-size: var(--fs-body);
  color: var(--color-text-main);
}
.prod-top-cta__bullet {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--color-primary);
  flex-shrink: 0;
}
.prod-top-cta__buttons {
  display: flex;
  gap: var(--sp-4);
  flex-wrap: wrap;
}

/* ========== 全链路数字技术优势(3 张优势卡) ========== */
.prod-advantage {
  padding: var(--sp-section) 0;
  background: #fff;
}
.prod-advantage__grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: var(--sp-6);
}
.prod-advantage__card {
  padding: var(--sp-8) var(--sp-6);
  border-radius: var(--radius-card);
  text-align: center;
  border: 1px solid;
}
/* 复刻原站"无需编程,无隐形消费"区域:三卡浅色调背景+同色细描边 */
.prod-advantage__card:nth-child(1) {
  background: #f7effd;
  border-color: #bf77eb;
}
.prod-advantage__card:nth-child(2) {
  background: #e9f8ff;
  border-color: #1cb9ff;
}
.prod-advantage__card:nth-child(3) {
  background: #eaf9f2;
  border-color: #22bf7f;
}
.prod-advantage__num {
  display: inline-block;
  font-size: var(--fs-h2);
  color: var(--color-primary);
  font-weight: var(--fw-bold);
  letter-spacing: 0.05em;
  margin-bottom: var(--sp-3);
}
.prod-advantage__title {
  font-size: var(--fs-h3);
  color: var(--color-text-main);
  margin: 0 0 var(--sp-2);
}
.prod-advantage__desc {
  color: var(--color-text-sub);
  font-size: var(--fs-body);
  line-height: 1.7;
  margin: 0;
}

/* ========== 平台集成 ========== */
.prod-platform {
  padding: var(--sp-section) 0;
  background: #fff;
}
.prod-platform__grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: var(--sp-6);
}
.prod-platform__card {
  border-radius: var(--radius-card);
  overflow: hidden;
  background: #fff;
  border: 1px solid var(--color-border);
  text-decoration: none;
  transition:
    transform var(--dur-mid) var(--ease-out),
    box-shadow var(--dur-mid) var(--ease-out);
}
.prod-platform__card:hover {
  transform: translateY(-4px);
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.08);
}
.prod-platform__body {
  padding: var(--sp-6) var(--sp-4);
  display: flex;
  flex-direction: column;
  align-items: center;    /* 图片下方介绍整体居中 */
  gap: var(--sp-1);
  text-align: center;
}
.prod-platform__hint {
  font-size: var(--fs-sm);
  color: var(--color-primary);
  font-weight: var(--fw-medium);
  text-transform: uppercase;
  letter-spacing: 0.1em;
  margin: 0;
}
.prod-platform__name {
  font-size: var(--fs-h3);
  color: var(--color-text-main);
  margin: 0;
}
.prod-platform__cta {
  color: var(--color-primary);
  font-size: var(--fs-body);
  font-weight: var(--fw-medium);
  margin-top: var(--sp-2);
}
/* 运营成果轮播卡片文字放大(仅限本页,不影响共享组件其他使用处) */
.prod-stories :deep(.story-card__category) {
  font-size: var(--fs-sm);
}
.prod-stories :deep(.story-card__author) {
  font-size: var(--fs-body);
}
.prod-stories :deep(.story-card__more) {
  font-size: var(--fs-body);
}

/* ========== 成功案例 ========== */
.prod-stories {
  padding: var(--sp-section) 0;
  background: var(--color-bg-gray);
}

/* ========== 底部 CTA(深色底):描边按钮恢复粉字粉边 ==========
   本页全局把 .btn--outline 覆盖成了深字(用于白底 Hero),
   深色 CTA 上深字会看不见,这里仅对 CTA 区域还原为首页同款粉色描边 */
.page-products .cta :deep(.btn--outline) {
  background-color: transparent;
  border-color: var(--color-primary);
  color: var(--color-primary);
}
.page-products .cta :deep(.btn--outline:hover) {
  background-color: var(--color-primary);
  border-color: var(--color-primary);
  color: #ffffff;
}

/* ========== 响应式 ========== */
@include mq-down(xl) {
  .prod-platform__grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@include mq-down(lg) {
  .prod-hero__grid,
  .prod-top-cta__grid {
    grid-template-columns: 1fr;
    gap: var(--sp-8);
  }
  .prod-feature-tab__slide {
    grid-template-columns: 1fr;
    gap: var(--sp-8);
  }
  .prod-stat-grid,
  .prod-value__grid,
  .prod-advantage__grid {
    grid-template-columns: 1fr;
    gap: var(--sp-6);
  }
  .prod-feature-tab__nav {
    gap: var(--sp-4);
  }
}

@include mq-down(md) {
  .prod-feature-tab__adjusts {
    grid-template-columns: 1fr;
  }
  .prod-links .container {
    gap: var(--sp-2);
  }
}
</style>
