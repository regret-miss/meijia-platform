<script setup lang="ts">
// =============================================================
// 首页 —— ★ 唯一维护人:stt
// 本页面同时是全站"示例页":新页面请照抄本文件结构
// (数据在 data.ts、图片走 asset()、样式只用 tokens 变量)
// =============================================================
import { RouterLink } from 'vue-router'
import HeroBanner from '@/components/common/HeroBanner.vue'
import SectionTitle from '@/components/common/SectionTitle.vue'
import FeatureCard from '@/components/common/FeatureCard.vue'
import LazyImage from '@/components/common/LazyImage.vue'
import SuccessStoryCarousel from '@/components/common/SuccessStoryCarousel.vue'
import TeamCarousel from '@/components/common/TeamCarousel.vue'
import CtaSection from '@/components/common/CtaSection.vue'
import { heroSlides, aiSolutions, solutionEntries, teamMembers, bottomCta } from './data'
import { mockStories } from '@/mock/site'
</script>

<template>
  <div class="page-home">
    <!-- 1. Hero 轮播(全屏背景图版式,对齐参考站) -->
    <HeroBanner :slides="heroSlides" layout="overlay" />

    <!-- 2. B 端与 C 端方案入口(版式对齐参考站:两行左右交替,
         第一行左文右图、第二行左图右文;浅灰与白色通栏交替) -->
    <section class="home-audience">
      <div class="container home-audience__head">
        <SectionTitle
          title="面向 B 端与 C 端的定制方案"
          subtitle="C 端个性化穿戴甲定制，B 端文旅文创、企业礼品与门店合作"
        />
      </div>

      <div
        v-for="(s, i) in solutionEntries"
        :key="s.title"
        class="home-audience__row"
        :class="{
          'home-audience__row--gray': i % 2 === 0,
          'home-audience__row--reverse': i % 2 === 1,
        }"
      >
        <div class="container home-audience__inner">
          <div class="home-audience__text">
            <h3 class="home-audience__title">{{ s.title }}</h3>
            <p class="home-audience__desc">{{ s.desc }}</p>
            <RouterLink class="btn btn--primary home-audience__btn" :to="s.to">
              查看详情
            </RouterLink>
          </div>
          <div class="home-audience__media">
            <LazyImage :src="s.image" :alt="s.title" :ratio="16 / 9" />
          </div>
        </div>
      </div>
    </section>

    <!-- 3. 三大核心能力(湖湘非遗 / 智能定制 / 数字体验) -->
    <section class="section section--gray home-decor home-decor--white-tr">
      <!-- 同心半圆装饰:填补左上留白,与右侧白色斜带呼应 -->
      <div class="decor-circles" aria-hidden="true"></div>
      <div class="container">
        <SectionTitle
          eyebrow="Heritage × Tech"
          title="指尖湘韵三大核心"
          subtitle="湖湘非遗、智能定制、数字体验，用 AI 与 3D 微雕让非遗走上指尖"
        />
        <div class="home-grid home-grid--3">
          <FeatureCard
            v-for="s in aiSolutions"
            :key="s.title"
            v-bind="s"
            class="home-grid__center"
          />
        </div>
      </div>
    </section>

    <!-- 4. 品牌成果与里程碑(原"客户证言"结构,资料中无第三方评价原话,改为品牌真实数据) -->
    <section class="section home-decor home-decor--accent-r">
      <div class="container">
        <SectionTitle
          eyebrow="Milestones"
          title="品牌成果与里程碑"
          subtitle="从湖湘非遗纹样库到线下渠道落地，指尖湘韵的每一步进展"
        />
        <SuccessStoryCarousel :stories="mockStories" />
      </div>
    </section>

    <!-- 5. 团队成员(原新闻区块;版式改为参考站案例轮播:一屏一张横向大卡) -->
    <section class="section section--gray home-decor home-decor--soft-l">
      <div class="container">
        <SectionTitle
          eyebrow="Our Team"
          title="团队成员"
          subtitle="指尖湘韵的每一位成员，以及他们的自我介绍"
        />
        <TeamCarousel :members="teamMembers" />
      </div>
    </section>

    <!-- 6. 底部 CTA -->
    <CtaSection :title="bottomCta.title" :desc="bottomCta.desc" :buttons="bottomCta.buttons" />
  </div>
</template>

<style scoped>
/* ---------- 宽屏留白填充装饰(对齐参考站:斜切色块伸入版心两侧留白) ---------- */
/* 原理:区块自身建立堆叠上下文,伪元素 z-index:-1 压在内容之下、
   区块底色之上;窄屏(<1280px)无留白可填,自动隐藏 */
.home-decor {
  position: relative;
  z-index: 0;
  overflow: hidden;
}

.home-decor::before,
.home-decor::after {
  content: '';
  display: none;
  position: absolute;
  z-index: -1;
  transform: skewX(-24deg);
  pointer-events: none;
}

@media (min-width: 1280px) {
  .home-decor::before,
  .home-decor::after {
    display: block;
  }
}

/* 白色斜带:三大核心区块右上(灰底上的亮色切口) */
.home-decor--white-tr::before {
  width: 320px;
  height: 220px;
  top: -48px;
  right: -110px;
  background: var(--color-bg-page);
}

/* 品牌主色斜块:里程碑区块右下角(参考站标志性玫红斜块,实色)
   bottom 取正值,保证 100% 缩放下平行四边形底边不被区块 overflow 裁切 */
.home-decor--accent-r::after {
  width: clamp(200px, 12.5vw, 240px);
  height: 400px;
  bottom: 24px;
  right: 13vw;
  background: var(--color-primary);
}

/* 浅粉斜块:团队区块左上角
   skewX(-24deg) 后视觉左下角会再向左探出约 169px,left 用 clamp 兜底,
   优先贴版心左侧留白带,窄宽屏下至少距视口左缘 24px,保证完整可见 */
.home-decor--soft-l::before {
  width: 340px;
  height: 380px;
  top: 24px;
  left: clamp(193px, calc((100vw - 1240px) / 2 - 364px), 420px);
  background: var(--color-primary-soft);
}

/* 同心圆装饰:三大核心区块左上(浅粉外圈 + 白色中圈)
   原 top/left 为负值被区块 overflow 裁切,改为完整落在留白带内、
   窄宽屏兜底距视口左缘/区块顶各 24px */
.decor-circles {
  display: none;
  position: absolute;
  z-index: -1;
  top: 24px;
  left: max(24px, calc((100vw - 1240px) / 2 - 444px));
  width: 420px;
  height: 420px;
  border-radius: var(--radius-pill);
  background: var(--color-primary-soft);
  pointer-events: none;
}

.decor-circles::before {
  content: '';
  position: absolute;
  border-radius: var(--radius-pill);
  top: 65px;
  left: 65px;
  width: 290px;
  height: 290px;
  background: var(--color-bg-page);
}

@media (min-width: 1280px) {
  .decor-circles {
    display: block;
  }
}

/* ---------- B 端 / C 端:左右交替图文行(对齐参考站版式) ---------- */
.home-audience {
  position: relative;
  z-index: 0;
  overflow: hidden;
}

/* 浅灰斜带:B/C 端区块标题左上(对齐参考站首屏下方的浅灰斜带) */
.home-audience::before {
  content: '';
  display: none;
  position: absolute;
  z-index: -1;
  top: var(--sp-10);
  left: -130px;
  width: 380px;
  height: 230px;
  background: var(--color-bg-gray);
  transform: skewX(-24deg);
  pointer-events: none;
}

@media (min-width: 1280px) {
  .home-audience::before {
    display: block;
  }
}

.home-audience__head {
  padding-top: var(--sp-section);
}

.home-audience__row {
  padding: var(--sp-16) 0;
}

/* 两行白 / 浅灰通栏交替 */
.home-audience__row--gray {
  background: var(--color-bg-gray);
}

.home-audience__inner {
  display: flex;
  align-items: center;
  gap: var(--sp-16);
}

/* 第二行左右对调:图在左、文在右(用 row-reverse 翻转视觉顺序,
   不动 DOM 顺序,避免 grid 显式定位导致掉行) */
.home-audience__row--reverse .home-audience__inner {
  flex-direction: row-reverse;
}

.home-audience__text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--sp-3);
  text-align: center;
}

.home-audience__media {
  flex: 1.35;
  min-width: 0;
}

/* 标题对齐:第一行(B 端)居右,第二行(C 端)居左;
   正文仍保持两端对齐、按钮仍靠右下角 */
.home-audience__title {
  align-self: flex-end;
  font-size: var(--fs-h2);
  font-weight: var(--fw-bold);
}

.home-audience__row--reverse .home-audience__title {
  align-self: flex-start;
}

.home-audience__desc {
  color: var(--color-text-sub);
  line-height: var(--lh-normal);
  text-align: justify;
}

/* 按钮:靠文字列右下角(标题/正文居中,按钮单独右对齐);尺寸较默认 .btn 收小一档 */
.home-audience__btn {
  align-self: flex-end;
  margin-top: var(--sp-2);
  padding: 8px 28px;
  font-size: var(--fs-sm);
  line-height: 1.3;
}

.home-audience__media :deep(.lazy-image) {
  box-shadow: var(--shadow-card);
}

/* 窄屏:上下堆叠,图片在上、文字在下(两行一致) */
@media (max-width: 899px) {
  .home-audience__inner,
  .home-audience__row--reverse .home-audience__inner {
    flex-direction: column;
    gap: var(--sp-8);
  }

  .home-audience__media {
    order: -1;
  }
}

.home-grid {
  display: grid;
  gap: var(--sp-6);
}

.home-grid--3 {
  grid-template-columns: repeat(3, 1fr);
}

.home-grid__center {
  text-align: center;
}

.home-grid__center :deep(.feature-card__icon) {
  margin-inline: auto;
}

@media (max-width: 767px) {
  .home-grid--2,
  .home-grid--3 {
    grid-template-columns: 1fr;
  }
}
</style>