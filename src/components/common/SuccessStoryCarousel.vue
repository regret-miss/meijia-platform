<script setup lang="ts">
// 成功案例轮播 —— 首页 / B 端方案页
// 纯 CSS scroll-snap + 按钮翻页,不依赖第三方轮播库
import { ref } from 'vue'
import { RouterLink } from 'vue-router'
import LazyImage from '@/components/common/LazyImage.vue'
import CountUp from '@/components/common/CountUp.vue'
import type { SuccessStoryItem } from '@/api/types'

interface Props {
  stories: SuccessStoryItem[]
}

defineProps<Props>()
const track = ref<HTMLElement | null>(null)

function scrollBy(dir: 1 | -1) {
  const el = track.value
  if (!el) return
  const max = el.scrollWidth - el.clientWidth
  if (max <= 0) return
  const atStart = el.scrollLeft <= 1
  const atEnd = el.scrollLeft >= max - 1
  // 首尾相接:第一组时点「上一组」跳到末组,末组时点「下一组」回到第一组
  const target =
    dir === -1 && atStart
      ? max
      : dir === 1 && atEnd
        ? 0
        : Math.min(max, Math.max(0, el.scrollLeft + dir * el.clientWidth))
  el.scrollTo({ left: target, behavior: 'smooth' })
}
</script>

<template>
  <div class="story-carousel">
    <div ref="track" class="story-carousel__track">
      <RouterLink
        v-for="story in stories"
        :key="story.metricLabel + story.author"
        class="story-card"
        :to="story.to"
      >
        <div class="story-card__media">
          <LazyImage :src="story.cover" :alt="story.metricLabel" :ratio="4 / 3" />
          <img
            v-if="story.brandLogo"
            class="story-card__logo"
            :src="story.brandLogo"
            :alt="story.brand ?? ''"
          />
          <span v-if="story.category" class="story-card__category">{{ story.category }}</span>
        </div>
        <div class="story-card__body">
          <p class="story-card__metric">
            <CountUp
              :end="story.metric"
              :decimals="story.metricDecimals ?? 0"
              :suffix="story.metricSuffix ?? ''"
            />
          </p>
          <p class="story-card__metric-label">{{ story.metricLabel }}</p>
          <blockquote class="story-card__quote">“{{ story.quote }}”</blockquote>
          <div class="story-card__footer">
            <p class="story-card__author">
              <strong>{{ story.author }}</strong>
              <span>{{ story.authorTitle }}</span>
            </p>
            <span class="story-card__more">阅读案例 →</span>
          </div>
        </div>
      </RouterLink>
    </div>

    <div class="story-carousel__controls">
      <button
        class="story-carousel__btn story-carousel__btn--prev"
        aria-label="上一组"
        @click="scrollBy(-1)"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 5l-7 7 7 7" /></svg>
      </button>
      <button
        class="story-carousel__btn story-carousel__btn--next"
        aria-label="下一组"
        @click="scrollBy(1)"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 5l7 7-7 7" /></svg>
      </button>
    </div>
  </div>
</template>

<style scoped>
.story-carousel {
  position: relative;
  /* 卡片区比版心更窄:图片随之收小,左右空出更大留白给翻页按钮 */
  --story-row-max: 1000px;
  --story-safe: 8px;
  max-width: var(--story-row-max);
  margin-inline: auto;
  /* 单侧可用留白(扣除安全边距),箭头尺寸与间距都由它推导,
     保证任何视口下箭头都不会被视口裁掉 */
  --story-space: max(16px, calc((100vw - var(--story-row-max)) / 2 - var(--story-safe)));
  --story-nav-size: clamp(18px, calc(var(--story-space) * 0.55), 60px);
  --story-nav-gap: clamp(8px, calc(var(--story-space) * 0.2), 24px);
}

.story-carousel__track {
  display: flex;
  gap: var(--sp-6);
  overflow-x: auto;
  scroll-snap-type: x mandatory;
  padding-bottom: var(--sp-4);
  scrollbar-width: none;
}

.story-carousel__track::-webkit-scrollbar {
  display: none;
}

.story-card {
  flex: 0 0 calc((100% - var(--sp-6) * 2) / 3);
  scroll-snap-align: start;
  display: flex;
  flex-direction: column;
  border-radius: var(--radius-card);
  overflow: hidden;
  background: var(--color-bg-page);
  box-shadow: var(--shadow-card);
  transition:
    transform var(--dur-mid) var(--ease-out),
    box-shadow var(--dur-mid) var(--ease-out);
}

@media (max-width: 1023px) {
  .story-card {
    flex-basis: calc((100% - var(--sp-6)) / 2);
  }
}

@media (max-width: 767px) {
  .story-card {
    flex-basis: 100%;
  }
}

.story-card:hover {
  transform: translateY(-4px);
  box-shadow: var(--shadow-hover);
}

.story-card__media {
  position: relative;
}

.story-card__logo {
  position: absolute;
  top: var(--sp-3);
  left: var(--sp-3);
  height: 30px;
  width: auto;
  filter: drop-shadow(0 1px 3px rgb(0 0 0 / 0.35));
  object-fit: contain;
}

.story-card__category {
  position: absolute;
  left: var(--sp-3);
  bottom: var(--sp-3);
  padding: 4px 10px;
  border-radius: var(--radius-pill);
  background: var(--color-bg-dark);
  border: 1px solid var(--color-border-inverse);
  color: var(--color-text-inverse);
  font-size: var(--fs-xs);
  letter-spacing: 0.02em;
}

.story-card__body {
  display: flex;
  flex-direction: column;
  padding: var(--sp-6);
  flex: 1;
}

.story-card__metric {
  font-size: var(--fs-h2);
  font-weight: var(--fw-bold);
  color: var(--color-primary);
  line-height: 1;
  letter-spacing: -0.02em;
}

.story-card__metric-label {
  margin-top: var(--sp-1);
  font-weight: var(--fw-medium);
}

.story-card__quote {
  margin-top: var(--sp-3);
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

/* 署名与「阅读案例」同排:左署名、右链接,顶部细线压住卡片底部 */
.story-card__footer {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--sp-3);
  margin-top: auto;
  padding-top: var(--sp-4);
  border-top: 1px solid var(--color-border);
}

.story-card__author {
  display: flex;
  flex-direction: column;
  font-size: var(--fs-sm);
}

.story-card__author span {
  color: var(--color-text-sub);
  font-size: var(--fs-xs);
}

.story-card__more {
  flex-shrink: 0;
  color: var(--color-primary);
  font-size: var(--fs-sm);
  font-weight: var(--fw-medium);
  transition: transform var(--dur-fast) var(--ease-out);
}

.story-card:hover .story-card__more {
  transform: translateX(2px);
}

/* 翻页按钮:裸尖角,垂直居中于卡片,始终锚定在卡片区左右两侧
   不随视口比例回落到下方;窄屏按钮自动收缩,保证不溢出页面 */
.story-carousel__controls {
  position: absolute;
  /* 轨道底部有 16px 留白,上移 8px 让箭头对齐卡片视觉中心 */
  top: calc(50% - var(--sp-2));
  left: 0;
  right: 0;
  transform: translateY(-50%);
  display: flex;
  justify-content: space-between;
  pointer-events: none;
}

.story-carousel__btn {
  pointer-events: auto;
  display: grid;
  place-items: center;
  width: var(--story-nav-size);
  height: var(--story-nav-size);
  padding: 0;
  border: none;
  border-radius: var(--radius-pill);
  background: none;
  color: var(--color-text-sub);
  transition:
    color var(--dur-fast) var(--ease-out),
    background var(--dur-fast) var(--ease-out);
}

.story-carousel__btn svg {
  width: 78%;
  height: 78%;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.75;
  stroke-linecap: round;
  stroke-linejoin: round;
}

/* hover 出现柔粉圆底(静息时保持裸尖角),键盘聚焦改为圆形描边而非方框 */
.story-carousel__btn:hover {
  color: var(--color-primary);
  background: var(--color-primary-soft);
}

.story-carousel__btn:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

.story-carousel__btn--prev {
  transform: translateX(calc(-1 * (var(--story-nav-size) + var(--story-nav-gap))));
}

.story-carousel__btn--next {
  transform: translateX(calc(var(--story-nav-size) + var(--story-nav-gap)));
}

/* 版心留白不足以容纳侧边箭头时,回落到卡片下方右对齐 */
@media (max-width: 1149px) {
  .story-carousel__controls {
    position: static;
    transform: none;
    justify-content: flex-end;
    gap: var(--sp-3);
    margin-top: var(--sp-2);
  }

  .story-carousel__btn {
    width: 44px;
    height: 44px;
  }

  .story-carousel__btn--prev,
  .story-carousel__btn--next {
    transform: none;
  }
}
</style>
