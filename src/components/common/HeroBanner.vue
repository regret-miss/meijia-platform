<script setup lang="ts">
// Hero 轮播 —— 首页/各页 Banner 使用
// layout: 'split' 左右分栏(默认) | 'overlay' 全屏背景图 + 文字压图(首页 Hero)
// overlay 支持:背景视频(参考站 Image/Video Banner)、两层标题、分层装饰(上妆前后/珠宝品类/眼镜提示)
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import LazyImage from '@/components/common/LazyImage.vue'
import type { HeroSlide } from '@/api/types'

interface Props {
  slides: HeroSlide[]
  /** 自动轮播间隔(ms),0 表示关闭 */
  interval?: number
  /** 深色底(首页 Hero 用) */
  dark?: boolean
  /** 版式:split 左右分栏 / overlay 全屏背景图 */
  layout?: 'split' | 'overlay'
}

const props = withDefaults(defineProps<Props>(), {
  interval: 5000,
  dark: false,
  layout: 'split',
})

const current = ref(0)
let timer: ReturnType<typeof setInterval> | null = null

function go(i: number) {
  current.value = i
  reset()
}

function next() {
  current.value = (current.value + 1) % props.slides.length
}

function reset() {
  if (timer) clearInterval(timer)
  if (props.interval > 0 && props.slides.length > 1) {
    timer = setInterval(next, props.interval)
  }
}

reset()
onBeforeUnmount(() => timer && clearInterval(timer))

onMounted(() => {
  // overlay 版式:预加载各屏主视觉,避免首次切屏时图片未就绪造成闪烁
  if (props.layout !== 'overlay') return
  props.slides.forEach((slide, i) => {
    if (i === 0 || !slide.image) return
    const img = new Image()
    img.src = slide.image
  })
})
</script>

<template>
  <section class="hero" :class="[`is-${layout}`, { 'is-dark': dark }]">
    <div class="hero__stage">
      <Transition name="hero-fade">
        <div :key="current" class="hero__slide">
          <template v-if="layout === 'overlay'">
            <video
              v-if="slides[current]?.video"
              class="hero__bg"
              :poster="slides[current]?.image"
              autoplay
              muted
              loop
              playsinline
            >
              <source :src="slides[current]?.video" type="video/mp4" />
            </video>
            <img
              v-else
              class="hero__bg"
              :src="slides[current]?.image"
              :alt="slides[current]?.title"
              fetchpriority="high"
              decoding="async"
            />
            <div class="hero__scrim" aria-hidden="true"></div>
          </template>

          <div class="container hero__inner">
            <div class="hero__copy">
              <p v-if="slides[current]?.eyebrow" class="hero__eyebrow">
                {{ slides[current]?.eyebrow }}
              </p>
              <p v-if="slides[current]?.badge" class="hero__badge">
                {{ slides[current]?.badge }}
              </p>
              <h1 class="hero__title">{{ slides[current]?.title }}</h1>
              <p v-if="slides[current]?.subtitle" class="hero__subtitle">
                {{ slides[current]?.subtitle }}
              </p>
              <div class="hero__ctas">
                <RouterLink
                  v-for="cta in slides[current]?.ctas"
                  :key="cta.label"
                  :to="cta.to"
                  class="btn"
                  :class="`btn--${cta.variant ?? 'primary'}`"
                >
                  {{ cta.label }}
                </RouterLink>
              </div>
            </div>

            <!-- 分层装饰:上妆前后 / 珠宝品类 / 眼镜提示 -->
            <div v-if="layout === 'overlay'" class="hero__deco">
              <div v-if="slides[current]?.chips?.length" class="hero__shots">
                <figure v-for="(chip, i) in slides[current]?.chips" :key="chip" class="hero__shot">
                  <img :src="slides[current]?.assets?.[i] ?? slides[current]?.image" :alt="chip" />
                  <figcaption>{{ chip }}</figcaption>
                </figure>
              </div>

              <div v-if="slides[current]?.chipIcons?.length" class="hero__chips">
                <span
                  v-for="chip in slides[current]?.chipIcons"
                  :key="chip.label"
                  class="hero__chip"
                >
                  <img :src="chip.icon" :alt="chip.label" />
                  {{ chip.label }}
                </span>
              </div>

              <div v-if="slides[current]?.note" class="hero__note">
                <p class="hero__note-title">{{ slides[current]?.note?.title }}</p>
                <p class="hero__note-desc">{{ slides[current]?.note?.desc }}</p>
              </div>
            </div>

            <div v-if="layout === 'split'" class="hero__media">
              <LazyImage
                :src="slides[current]?.image"
                :alt="slides[current]?.title"
                :ratio="16 / 10"
                eager
              />
            </div>
          </div>
        </div>
      </Transition>
    </div>

    <div v-if="slides.length > 1" class="hero__dots">
      <div class="container hero__dots-inner">
        <button
          v-for="(_, i) in slides"
          :key="i"
          class="hero__dot"
          :class="{ 'is-active': i === current }"
          :aria-label="`第 ${i + 1} 张`"
          @click="go(i)"
        ></button>
      </div>
    </div>
  </section>
</template>

<style scoped>
@use '@/styles/mixins.scss' as *;

.hero {
  position: relative;
  background: var(--color-bg-gray);
}

.hero.is-dark {
  background: var(--color-bg-dark);
  color: var(--color-text-inverse);
}

.hero__stage {
  position: relative;
}

.hero__slide {
  padding: var(--sp-16) 0;
}

.hero__inner {
  display: grid;
  grid-template-columns: 1.05fr 1fr;
  align-items: center;
  gap: var(--sp-16);
}

.hero__eyebrow {
  color: var(--color-primary-light);
  font-weight: var(--fw-medium);
  letter-spacing: 0.1em;
  margin-bottom: var(--sp-3);
}

.hero__title {
  font-size: var(--fs-h1);
  margin-bottom: var(--sp-4);
  white-space: pre-line;
}

.hero__subtitle {
  font-size: var(--fs-h3);
  color: var(--color-text-sub);
  margin-bottom: var(--sp-8);
  max-width: 520px;
}

.hero__ctas {
  display: flex;
  gap: var(--sp-4);
  flex-wrap: wrap;
}

/* ---------- overlay 版式:全屏背景图/视频 + 文字压图 ---------- */
.hero.is-overlay {
  background: var(--color-bg-dark);
  color: var(--color-text-inverse);
}

/* 舞台固定为整屏高度(顶栏透明叠在其上,背景延伸到页面最顶部);
   所有屏在舞台内绝对定位,切换时任何一屏都不参与布局计算 —— 高度恒定,不会出现缩放/抖动 */
.hero.is-overlay .hero__stage {
  position: relative;
  height: 100vh;
}

.hero.is-overlay .hero__slide {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  overflow: hidden;
}

.hero__bg {
  position: absolute;
  inset: 0;
  z-index: 0;
  width: 100%;
  height: 100%;
  max-width: none;
  object-fit: cover;
}

.hero__scrim {
  position: absolute;
  inset: 0;
  z-index: 1;
  background: linear-gradient(
    90deg,
    color-mix(in srgb, var(--color-bg-dark) 82%, transparent) 0%,
    color-mix(in srgb, var(--color-bg-dark) 52%, transparent) 45%,
    color-mix(in srgb, var(--color-bg-dark) 12%, transparent) 100%
  );
}

.hero.is-overlay .hero__inner {
  position: relative;
  z-index: 2;
}

.hero.is-overlay .hero__copy {
  max-width: 620px;
}

.hero__badge {
  display: inline-block;
  margin-bottom: var(--sp-3);
  padding: 4px 12px;
  border-radius: var(--radius-pill);
  background: var(--color-fill-inverse-soft);
  color: var(--color-text-inverse);
  font-size: var(--fs-xs);
}

.hero.is-overlay .hero__subtitle {
  color: var(--color-text-inverse-sub);
}

.hero.is-overlay .btn--outline {
  color: var(--color-text-inverse);
  border-color: var(--color-border-inverse);
}

.hero.is-overlay .btn--outline:hover {
  background: var(--color-fill-inverse-hover);
  color: var(--color-text-inverse);
}

/* 分层装饰 */
.hero__deco {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: var(--sp-4);
}

.hero__shots {
  display: flex;
  gap: var(--sp-3);
}

.hero__shot img {
  width: 180px;
  height: 220px;
  object-fit: cover;
  border-radius: var(--radius-card);
}

.hero__shot figcaption {
  margin-top: var(--sp-2);
  text-align: center;
  font-size: var(--fs-sm);
  color: var(--color-text-inverse-sub);
}

.hero__chips {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: var(--sp-2);
  max-width: 320px;
}

.hero__chip {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-2);
  padding: 6px 12px;
  border-radius: var(--radius-pill);
  background: var(--color-fill-inverse-soft);
  font-size: var(--fs-sm);
}

.hero__chip img {
  width: 18px;
  height: 18px;
}

.hero__note {
  padding: var(--sp-4) var(--sp-6);
  border-radius: var(--radius-card);
  background: var(--color-fill-inverse-soft);
  backdrop-filter: blur(6px);
}

.hero__note-title {
  font-weight: var(--fw-bold);
  margin-bottom: 4px;
}

.hero__note-desc {
  font-size: var(--fs-sm);
  color: var(--color-text-inverse-sub);
}

/* 指示器:40px 细线,仅用颜色区分当前页;
   位置与左侧文字块对齐(同 .container 版心),位于按钮下方 */
.hero__dots {
  position: absolute;
  bottom: var(--sp-16);
  left: 0;
  right: 0;
  z-index: 3;
}

.hero__dots-inner {
  display: flex;
  gap: var(--sp-2);
}

.hero__dot {
  width: 40px;
  height: 1px;
  background: color-mix(in srgb, var(--color-primary) 30%, transparent);
  transition: background var(--dur-fast) var(--ease-out);
}

.hero.is-dark .hero__dot,
.hero.is-overlay .hero__dot {
  background: var(--color-dot-inverse);
}

.hero__dot.is-active {
  background: var(--color-primary);
}

.hero.is-overlay .hero__dot.is-active {
  background: var(--color-accent);
}

.hero-fade-enter-active,
.hero-fade-leave-active {
  transition: opacity var(--dur-mid) var(--ease-out);
  will-change: opacity;
}

/* split 版式:离场屏脱离文档流,不参与高度计算。
   specificity 必须压过 .hero__slide,否则 position 会被覆盖 */
.hero .hero__stage .hero__slide.hero-fade-leave-active {
  position: absolute;
  inset: 0;
}

.hero-fade-enter-from,
.hero-fade-leave-to {
  opacity: 0;
}

@include mq-down(lg) {
  .hero__inner {
    grid-template-columns: 1fr;
    gap: var(--sp-8);
  }

  .hero__media {
    order: -1;
  }

  .hero__deco {
    align-items: flex-start;
  }

  .hero__chips {
    justify-content: flex-start;
  }

  /* 窄屏内容换行堆叠,舞台改为最小高度 + 由当前屏撑开,避免内容被裁切 */
  .hero.is-overlay .hero__stage {
    height: auto;
    min-height: calc(100vh - var(--header-h));
  }

  .hero.is-overlay .hero__slide {
    position: relative;
    inset: auto;
    min-height: calc(100vh - var(--header-h));
    padding: var(--sp-10) 0;
  }

  /* 窄屏内容由当前屏撑开舞台,指示器贴回底部留白区,避免压住内容 */
  .hero__dots {
    bottom: var(--sp-6);
  }
}
</style>