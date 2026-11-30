<script setup lang="ts">
// =============================================================
// B 端企业方案介绍(/business) —— ★ 唯一维护人:lqy
// 1:1 复刻 perfectcorp.com/zh-cn/business/solutions/enterprise:
//   1 Hero(整张海报背景图,左侧叠加标题/副标题)
//   2 分类药丸入口(粉色描边,横向换行)
//   3 横向吸顶文字导航(滚动高亮 + 首尾箭头左右滚动)
//   4~ 11 个分类区块(白/灰底 + 斜切装饰图,大标题居左 + 标语居右,
//      图文块 = 左图叠压在右白卡之上)
//   5  分类之间穿插 CTA 横幅(深蓝照片底,左标题右粉按钮,圆角 8px)
//   ↑  右下角深色圆形「回到顶部」按钮
// 页面数据与图片在 ./data.ts(assets/business/enterprise/)。
// =============================================================
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import LazyImage from '@/components/common/LazyImage.vue'
import CtaSection from '@/components/common/CtaSection.vue'
import { CTA_BG, bottomCta, categories, hero } from './data'

/* 锚点定位偏移 = 全局 Header + 吸顶导航 + 余量,与样式中的 $nav-h 保持一致 */
const NAV_OFFSET = 104 + 56 + 8

const activeId = ref(categories[0]?.id ?? '')
const navListRef = ref<HTMLElement | null>(null)
let observer: IntersectionObserver | undefined

/* 点击分类:自行滚动(框架 router 的 scrollBehavior 固定 { top: 0 },不处理 hash) */
function goTo(id: string) {
  const el = document.getElementById(id)
  if (!el) return
  const top = el.getBoundingClientRect().top + window.scrollY - NAV_OFFSET
  window.scrollTo({ top, behavior: 'smooth' })
  activeId.value = id
}

/* 首尾箭头:横向滚动分类导航 */
function scrollNav(dir: 1 | -1) {
  navListRef.value?.scrollBy({ left: dir * 240, behavior: 'smooth' })
}

/* 滚动高亮:区块进入顶部的判定带即点亮对应分类 */
onMounted(() => {
  if (typeof IntersectionObserver === 'undefined') return
  observer = new IntersectionObserver(
    (records) => {
      records.forEach((record) => {
        if (!record.isIntersecting) return
        activeId.value = (record.target as HTMLElement).id
      })
    },
    { rootMargin: `-${NAV_OFFSET}px 0px -60% 0px`, threshold: 0 },
  )
  document
    .querySelectorAll<HTMLElement>('.ent-cat[data-anchor]')
    .forEach((el) => observer?.observe(el))
})

/* 高亮项自动滚入导航可视区(只滚导航条,不动页面) */
watch(activeId, (id) => {
  const list = navListRef.value
  const link = list?.querySelector<HTMLElement>(`[data-target="${id}"]`)
  if (!list || !link) return
  const left = link.offsetLeft - (list.clientWidth - link.offsetWidth) / 2
  list.scrollTo({ left, behavior: 'smooth' })
})

onBeforeUnmount(() => {
  observer?.disconnect()
})
</script>

<template>
  <div class="ent">
    <!-- 1. Hero:整张海报做背景(左留白右拼贴),文字叠加在左侧 -->
    <section
      class="ent-hero"
      :style="{ backgroundImage: `url(${hero.image})` }"
    >
      <div class="container ent-hero__inner">
        <div class="ent-hero__text">
          <h1 class="ent-hero__title">{{ hero.title }}</h1>
          <p class="ent-hero__subtitle">{{ hero.subtitle }}</p>
          <!-- 分类药丸入口(位于 Hero 副标题下方) -->
          <div class="ent-pills">
            <a
              v-for="c in categories"
              :key="c.id"
              class="ent-pill"
              :href="`#${c.id}`"
              @click.prevent="goTo(c.id)"
            >
              {{ c.name }}
            </a>
          </div>
        </div>
      </div>
    </section>

    <!-- 3. 吸顶文字导航 -->
    <nav class="ent-nav" aria-label="解决方案分类">
      <div class="container ent-nav__inner">
        <span class="ent-nav__label">探索解决方案：</span>
        <button class="ent-nav__arrow" type="button" aria-label="向左滚动" @click="scrollNav(-1)">
          <span aria-hidden="true">‹</span>
        </button>
        <ul ref="navListRef" class="ent-nav__list">
          <li v-for="c in categories" :key="c.id">
            <a
              class="ent-nav__link"
              :class="{ 'is-active': activeId === c.id }"
              :href="`#${c.id}`"
              :data-target="c.id"
              @click.prevent="goTo(c.id)"
            >
              {{ c.name }}
            </a>
          </li>
        </ul>
        <button class="ent-nav__arrow" type="button" aria-label="向右滚动" @click="scrollNav(1)">
          <span aria-hidden="true">›</span>
        </button>
      </div>
    </nav>

    <!-- 4~ 分类区块 + CTA 横幅 -->
    <template v-for="c in categories" :key="c.id">
      <section
        :id="c.id"
        class="ent-cat"
        :class="{ 'ent-cat--gray': c.gray }"
        :style="
          c.deco
            ? { backgroundImage: c.deco.map((d) => `url(${d})`).join(',') }
            : undefined
        "
        data-anchor
      >
        <div class="container">
          <header class="ent-cat__head">
            <h2 class="ent-cat__title">{{ c.name }}</h2>
            <div class="ent-cat__tagline">
              <p>{{ c.tagline }}</p>
              <p v-if="c.taglineSub">{{ c.taglineSub }}</p>
            </div>
          </header>

          <article
            v-for="(b, j) in c.blocks"
            :key="b.id"
            class="ent-block"
            :class="{ 'is-reversed': j % 2 === 1 }"
          >
            <div class="ent-block__media">
              <LazyImage :src="b.image" :alt="b.title" :ratio="3 / 2" />
            </div>
            <div class="ent-block__body">
              <h3 class="ent-block__title">{{ b.title }}</h3>
              <p v-for="(p, k) in b.desc" :key="k" class="ent-block__desc">{{ p }}</p>
              <RouterLink class="ent-block__link" :to="b.to">
                <span>了解更多</span>
                <svg
                  class="ent-block__arrow"
                  viewBox="0 0 25 16"
                  width="25"
                  height="16"
                  fill="none"
                  aria-hidden="true"
                  focusable="false"
                >
                  <path
                    d="M1.31219 7.59619L23.6378 7.59619"
                    stroke="currentColor"
                    stroke-width="1.88463"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  />
                  <path
                    d="M17.4039 1.00006L24.0001 7.59625L17.4039 14.1924"
                    stroke="currentColor"
                    stroke-width="1.88463"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  />
                </svg>
              </RouterLink>
            </div>
          </article>
        </div>
      </section>

      <!-- 5. CTA 横幅(参考站样式:圆角深蓝照片底,左文案右粉按钮) -->
      <div v-if="c.cta" class="container ent-banner-wrap">
        <div
          class="ent-banner"
          :style="{
            backgroundImage: `linear-gradient(90deg, rgba(20, 16, 31, 0.82) 0%, rgba(20, 16, 31, 0.55) 60%, rgba(20, 16, 31, 0.35) 100%), url(${CTA_BG})`,
          }"
        >
          <div class="ent-banner__text">
            <h3 class="ent-banner__title">{{ c.cta.title }}</h3>
            <p class="ent-banner__desc">{{ c.cta.desc }}</p>
          </div>
          <RouterLink class="ent-banner__btn" :to="c.cta.button.to">
            {{ c.cta.button.label }}
          </RouterLink>
        </div>
      </div>
    </template>

    <!-- ========== 底部 CTA(全站公共组件,与首页同款) ========== -->
    <CtaSection :title="bottomCta.title" :desc="bottomCta.desc" :buttons="bottomCta.buttons" />
  </div>
</template>

<style scoped lang="scss">
@use '@/styles/mixins.scss' as *;

/* 参考站品红实测值(与品牌 token 的 --color-accent 略有差异,为 1:1 复刻单独取) */
$ent-pink: #ea3a77;
$ent-pink-btn: #ec0066;

/* 吸顶导航高度,与脚本里的 NAV_OFFSET 对应 */
$nav-h: 56px;

/* 版心:中间内容宽占视口 3/4(仅本页覆盖全局 .container 的 1200px 上限) */
.container {
  width: 75%;
  max-width: none;
}

/* 窄屏回退常规满宽,避免内容过挤 */
@include mq-down(md) {
  .container {
    width: 100%;
  }
}

/* ---------- 1. Hero ----------
   参考站做法:整张海报图(左侧留白 + 右侧产品拼贴)做背景,
   按原比例铺开(宽 2732 / 高 1400),文字叠加在左侧空白处 */
.ent-hero {
  position: relative;
  overflow: hidden;
  min-height: clamp(480px, 42vw, 600px);
  background-size: cover;
  background-position: center;
  background-color: var(--color-bg-page);
}

.ent-hero__inner {
  display: flex;
  /* 内容贴顶,缩小上方留白 */
  align-items: flex-start;
  min-height: inherit;
  /* 只覆盖上下留白,左右内边距交给 .container */
  padding-block: var(--sp-6) var(--sp-section);
}

.ent-hero__text {
  max-width: 52%;
  /* 整体向左偏移,贴紧海报左侧留白 */
  margin-left: -6vw;
}

.ent-hero__title {
  /* 参考站实测 30px/700 */
  font-size: 30px;
  line-height: 1.4;
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
  margin-bottom: var(--sp-4);
}

.ent-hero__subtitle {
  color: var(--color-text-sub);
  font-size: var(--fs-body);
  line-height: var(--lh-normal);
}

/* ---------- 2. 分类药丸入口(位于 Hero 内) ----------
   参考站样式:药丸按自然宽度从左往右顺排、排满换行,每行左缘对齐;
   限宽在海报左侧留白区,不压右侧产品拼贴 */
.ent-pills {
  display: flex;
  flex-wrap: wrap;
  gap: var(--sp-3);
  max-width: 96%;
  margin-top: var(--sp-8);
}

.ent-pill {
  display: block;
  text-align: center;
  padding: 8px 18px;
  border: 1px solid $ent-pink;
  border-radius: var(--radius-pill);
  color: $ent-pink;
  font-size: 15px;
  white-space: nowrap;
  transition:
    background-color var(--dur-fast) var(--ease-out),
    color var(--dur-fast) var(--ease-out);

  &:hover {
    background: $ent-pink;
    color: var(--color-text-inverse);
  }
}

/* ---------- 3. 吸顶文字导航 ---------- */
.ent-nav {
  position: sticky;
  /* 吸在全站固定 Header 之下 */
  top: var(--header-h);
  z-index: 20;
  background: var(--color-bg-page);
  border-bottom: 1px solid var(--color-border);
}

.ent-nav__inner {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
}

.ent-nav__label {
  flex: none;
  font-size: var(--fs-body);
  color: var(--color-text-main);
}

.ent-nav__arrow {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-pill);
  background: var(--color-bg-page);
  color: var(--color-text-sub);
  font-size: var(--fs-h3);
  line-height: 1;
  cursor: pointer;
  transition:
    color var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out);

  &:hover {
    color: $ent-pink;
    border-color: $ent-pink;
  }
}

.ent-nav__list {
  display: flex;
  align-items: stretch;
  gap: var(--sp-8);
  flex: 1;
  min-width: 0;
  height: $nav-h;
  overflow-x: auto;
  scrollbar-width: none;

  &::-webkit-scrollbar {
    display: none;
  }
}

.ent-nav__link {
  display: flex;
  align-items: center;
  height: 100%;
  white-space: nowrap;
  color: var(--color-text-main);
  font-size: var(--fs-body);
  border-bottom: 2px solid transparent;
  transition:
    color var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out);

  &:hover {
    color: $ent-pink;
  }

  &.is-active {
    color: $ent-pink;
    border-bottom-color: $ent-pink;
  }
}

/* ---------- 4. 分类区块 ----------
   白/灰(242)底 + 斜切装饰图(左灰斜切 / 右粉斜切,参考站原图) */
.ent-cat {
  padding: var(--sp-section) 0 calc(var(--sp-section) + var(--sp-16));
  background: var(--color-bg-page);
  /* 装饰图按参考站方式:整幅宽铺开,第一张贴左上、第二张贴右下 */
  background-size: 100% auto;
  background-position:
    left top,
    right bottom;
  background-repeat: no-repeat;

  &--gray {
    background-color: color-mix(in srgb, var(--color-text-main) 5%, var(--color-bg-page));
  }
}

/* 区块头:大标题居左、标语居右(参考站 .topic-section 头版式) */
.ent-cat__head {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.15fr);
  align-items: start;
  gap: var(--sp-6);
  margin-bottom: var(--sp-16);
}

.ent-cat__title {
  /* 参考站分类大标题约 48px/700 */
  font-size: clamp(32px, 5vw, 48px);
  line-height: var(--lh-tight);
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
}

.ent-cat__tagline {
  text-align: right;
  /* 参考站实测 24px/300 */
  font-size: 24px;
  font-weight: 300;
  line-height: 1.5;
  color: var(--color-text-main);
}

/* ---------- 图文块:左图叠压在右白卡之上(对齐参考站) ----------
   文字盒 = 纯白直角卡片(内边距 40px),位于下层;
   图盒   = 无边框无圆角图片,与文字盒等高(按卡片高度裁切),
            外侧内缩 32px 使宽度比文字盒窄 16px,并向文字盒一侧延展 16px 叠压其上(层级更高);
   两列等宽且无列间距,块与块之间相距 80px */
.ent-block {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  /* 居中:图盒略小于文字盒,叠压感更明显 */
  align-items: center;

  & + .ent-block {
    margin-top: calc(var(--sp-16) + var(--sp-4));
  }
}

.ent-block__body {
  z-index: 1;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: var(--sp-10);
  /* 靠图一侧多留 16px:图片叠压 40px 后仍不遮挡文字 */
  padding-inline-start: 56px;
  background: var(--color-bg-page);
  box-shadow: 0 2px 20px color-mix(in srgb, var(--color-text-main) 9%, transparent);
}

.ent-block__media {
  z-index: 2;
  display: flex;
  /* 外侧内缩 56px + 向文字盒侧叠压 40px:图比文字盒窄 16px、矮一截,浮在卡片上 */
  padding-inline-start: 56px;
  margin-inline-end: -40px;

  :deep(.lazy-image) {
    flex: 1;
    min-width: 0;
    border-radius: 0;
    box-shadow: var(--shadow-card);
  }
}

/* 左右错位:奇偶块镜像,图与文互换列位置,叠压方向同步翻转 */
.ent-block.is-reversed {
  .ent-block__media {
    order: 2;
    padding-inline-start: 0;
    padding-inline-end: 56px;
    margin-inline-end: 0;
    margin-inline-start: -40px;
  }

  .ent-block__body {
    order: 1;
    padding-inline-start: var(--sp-10);
    padding-inline-end: 56px;
  }
}

.ent-block__title {
  font-size: 24px;
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
  margin-bottom: var(--sp-3);
}

.ent-block__desc {
  color: var(--color-text-main);
  font-size: 17px;
  line-height: 27px;
  margin-bottom: var(--sp-3);

  &:last-of-type {
    margin-bottom: 0;
  }
}

.ent-block__link {
  /* 与正文拉开呼吸感;箭头随文字基线垂直居中 */
  display: inline-flex;
  align-items: center;
  gap: var(--sp-3);
  align-self: flex-start;
  margin-top: var(--sp-4);
  color: $ent-pink;
  font-size: 15px;
  font-weight: var(--fw-medium);
  transition: opacity var(--dur-fast) var(--ease-out);

  &:hover {
    opacity: 0.8;

    .ent-block__arrow {
      transform: translateX(4px);
    }
  }
}

.ent-block__arrow {
  flex: none;
  display: block;
  transition: transform var(--dur-fast) var(--ease-out);
}

/* ---------- 5. CTA 横幅(参考站 .topic-card--footer-banner) ----------
   圆角 8px,深蓝照片底(遮罩已烘焙在图内),左标题+描述,右侧品红实心按钮 */
.ent-banner-wrap {
  margin-top: calc(var(--sp-section) * -1 - var(--sp-16));
  margin-bottom: var(--sp-section);
  position: relative;
  z-index: 3;
}

.ent-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-8);
  padding: var(--sp-10);
  border-radius: 8px;
  background-size: cover;
  background-position: center;
  color: var(--color-text-inverse);
}

.ent-banner__text {
  max-width: 62%;
}

.ent-banner__title {
  font-size: 24px;
  font-weight: var(--fw-bold);
  line-height: 1.4;
  margin-bottom: var(--sp-4);
}

.ent-banner__desc {
  font-size: var(--fs-body);
  line-height: 1.7;
}

.ent-banner__btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 49px;
  padding: 0 40px;
  border-radius: 4px;
  background: $ent-pink-btn;
  color: var(--color-text-inverse);
  font-size: var(--fs-body);
  transition: opacity var(--dur-fast) var(--ease-out);

  &:hover {
    opacity: 0.9;
  }
}

/* ---------- 响应式 ---------- */
@include mq-down(lg) {
  /* 窄屏缩小文字盒内边距,但靠图一侧仍须让出叠压区 */
  .ent-block__body {
    padding: var(--sp-8);
    padding-inline-start: 48px;
  }

  .ent-block.is-reversed .ent-block__body {
    padding-inline-start: var(--sp-8);
    padding-inline-end: 48px;
  }

  .ent-cat__tagline {
    font-size: 20px;
  }
}

@include mq-down(md) {
  /* Hero:海报按 cover 裁切后文字易压图,改为上下排布 */
  .ent-hero {
    min-height: 0;
    background-position: right center;
  }

  .ent-hero__inner {
    min-height: 0;
    padding-top: var(--sp-10);
    padding-bottom: var(--sp-10);
  }

  .ent-hero__text {
    max-width: none;
    margin-left: 0;
  }

  .ent-cat__head {
    grid-template-columns: minmax(0, 1fr);
    gap: var(--sp-4);
    margin-bottom: var(--sp-10);
  }

  .ent-cat__tagline {
    text-align: left;
  }

  /* 单列堆叠:取消叠压,两盒上下排列 */
  .ent-block {
    grid-template-columns: minmax(0, 1fr);
    row-gap: var(--sp-6);
  }

  .ent-block__media {
    padding-inline: 0;
    margin-inline: 0;
  }

  /* 单列下统一图上文下,取消镜像顺序与让位内边距 */
  .ent-block.is-reversed {
    .ent-block__media {
      order: 0;
    }

    .ent-block__body {
      order: 0;
      padding-inline: var(--sp-6);
    }
  }

  .ent-block__body {
    padding: var(--sp-6);
  }

  /* 横幅改为纵向排布 */
  .ent-banner {
    flex-direction: column;
    align-items: flex-start;
  }

  .ent-banner__text {
    max-width: none;
  }
}
</style>


