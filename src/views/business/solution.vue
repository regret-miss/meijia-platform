<script setup lang="ts">
// =============================================================
// B 端方案详情页(/business/solutions/:id) —— ★ 唯一维护人:lqy
// 从企业方案页「了解更多」进入。版式与列表页同一设计语言:
//   1 Hero:面包屑 + 标题 + 摘要 + CTA,右侧大图出血
//   2 方案介绍:多段正文 + 要点侧栏
//   3 接入流程:咨询 → POC → 集成 → 上线 步骤条
//   4 同类方案推荐:同分类其他图文块卡片
//   5 CTA 横幅:联系我们
// =============================================================
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import LazyImage from '@/components/common/LazyImage.vue'
import CtaSection from '@/components/common/CtaSection.vue'
import { bottomCta, categories } from './data'

const route = useRoute()
const router = useRouter()

/* 按路由参数在所有分类的块里定位当前方案 */
const found = computed(() => {
  const id = String(route.params.id ?? '')
  for (const c of categories) {
    const b = c.blocks.find((x) => x.id === id)
    if (b) return { block: b, category: c }
  }
  return null
})

/* 同分类其他块,用于底部推荐 */
const siblings = computed(() => {
  const f = found.value
  if (!f) return []
  return f.category.blocks.filter((b) => b.id !== f.block.id).slice(0, 3)
})

/* 从正文第二段拆出要点(按「。」分句,取前 3 条) */
const highlights = computed(() => {
  const f = found.value
  if (!f) return []
  const tail = f.block.desc.slice(1).join('')
  return tail
    .split('。')
    .map((s) => s.trim())
    .filter(Boolean)
    .slice(0, 3)
})

const steps = [
  { no: '01', title: '需求咨询', desc: '沟通门店/品牌现状与目标,明确方案范围与预算' },
  { no: '02', title: 'POC 验证', desc: '小范围试点接入,验证体验效果与转化数据' },
  { no: '03', title: '系统集成', desc: '对接小程序/门店系统/供应链,完成品牌化配置' },
  { no: '04', title: '上线运营', desc: '正式投产,持续提供内容更新与经营看板支持' },
]

function go(id: string) {
  router.push(`/business/solutions/${id}`)
  window.scrollTo({ top: 0 })
}

function back() {
  const c = found.value
  router.push(c ? { path: '/business', hash: `#${c.category.id}` } : { path: '/business' })
}
</script>

<template>
  <div class="sol">
    <template v-if="found">
      <!-- 1. Hero -->
      <section class="sol-hero">
        <div class="container sol-hero__inner">
          <div class="sol-hero__copy">
            <nav class="sol-crumb" aria-label="面包屑">
              <RouterLink to="/business">企业方案</RouterLink>
              <span aria-hidden="true">/</span>
              <RouterLink :to="{ path: '/business', hash: `#${found.category.id}` }">
                {{ found.category.name }}
              </RouterLink>
            </nav>
            <h1 class="sol-hero__title">{{ found.block.title }}</h1>
            <p class="sol-hero__lead">{{ found.block.desc[0] }}</p>
            <div class="sol-hero__ctas">
              <RouterLink class="sol-btn sol-btn--accent" to="/business/contact">
                预约方案演示
              </RouterLink>
              <button class="sol-btn sol-btn--ghost" type="button" @click="back">
                ‹ 返回企业方案
              </button>
            </div>
          </div>
          <div class="sol-hero__media">
            <LazyImage :src="found.block.image" :alt="found.block.title" :ratio="4 / 3" eager />
          </div>
        </div>
      </section>

      <!-- 2. 方案介绍 + 要点侧栏 -->
      <section class="section sol-intro">
        <div class="container sol-intro__inner">
          <div class="sol-intro__body">
            <h2 class="sol-h2">方案介绍</h2>
            <p v-for="(p, i) in found.block.desc" :key="i" class="sol-p">{{ p }}</p>
          </div>
          <aside v-if="highlights.length" class="sol-intro__side">
            <h3 class="sol-side__title">核心能力</h3>
            <ul class="sol-side__list">
              <li v-for="(h, i) in highlights" :key="i" class="sol-side__item">
                <span class="sol-side__no">{{ String(i + 1).padStart(2, '0') }}</span>
                <span>{{ h }}</span>
              </li>
            </ul>
            <div class="sol-side__meta">
              <p class="sol-side__meta-k">所属方案</p>
              <p class="sol-side__meta-v">{{ found.category.name }}</p>
              <p class="sol-side__meta-k">交付形态</p>
              <p class="sol-side__meta-v">SaaS 平台 + 内容资产 + 运营支持</p>
            </div>
          </aside>
        </div>
      </section>

      <!-- 3. 接入流程 -->
      <section class="section section--gray sol-steps">
        <div class="container">
          <h2 class="sol-h2 sol-h2--center">接入流程</h2>
          <p class="sol-steps__sub">四步完成从咨询到上线,平均 2-4 周交付</p>
          <ol class="sol-steps__grid">
            <li v-for="s in steps" :key="s.no" class="sol-step">
              <span class="sol-step__no">{{ s.no }}</span>
              <h3 class="sol-step__title">{{ s.title }}</h3>
              <p class="sol-step__desc">{{ s.desc }}</p>
            </li>
          </ol>
        </div>
      </section>

      <!-- 4. 同类方案推荐 -->
      <section v-if="siblings.length" class="section sol-more">
        <div class="container">
          <h2 class="sol-h2">更多「{{ found.category.name }}」方案</h2>
          <div class="sol-more__grid">
            <article
              v-for="b in siblings"
              :key="b.id"
              class="sol-card"
              tabindex="0"
              @click="go(b.id)"
              @keyup.enter="go(b.id)"
            >
              <div class="sol-card__media">
                <LazyImage :src="b.image" :alt="b.title" :ratio="16 / 9" />
              </div>
              <h3 class="sol-card__title">{{ b.title }}</h3>
              <p class="sol-card__desc">{{ b.desc[0] }}</p>
              <span class="sol-card__link">查看详情 →</span>
            </article>
          </div>
        </div>
      </section>

      <!-- 5. CTA 横幅 -->
      <section class="section sol-cta">
        <div class="container">
          <div class="sol-cta__box">
            <div class="sol-cta__text">
              <h2 class="sol-cta__title">想了解「{{ found.block.title }}」的落地细节?</h2>
              <p class="sol-cta__desc">
                留下你的门店/品牌需求,方案顾问将在 1 个工作日内与你联系,提供定制化演示。
              </p>
            </div>
            <RouterLink class="sol-btn sol-btn--accent" to="/business/contact">
              联系我们
            </RouterLink>
          </div>
        </div>
      </section>
    </template>

    <!-- 未找到 -->
    <div v-else class="container sol-empty">
      <h1 class="sol-h2">未找到该方案</h1>
      <p class="sol-p">请从企业方案页重新进入。</p>
      <RouterLink class="sol-btn sol-btn--accent" to="/business">返回企业方案</RouterLink>
    </div>
  </div>

  <!-- 底部 CTA(全站公共组件,与首页同款;方案存在/未找到两种状态均显示) -->
  <CtaSection :title="bottomCta.title" :desc="bottomCta.desc" :buttons="bottomCta.buttons" />
</template>

<style scoped lang="scss">
@use '@/styles/mixins.scss' as *;

$accent: var(--color-accent);

/* 版心:中间内容宽占视口 3/4(与列表页一致,仅本页覆盖全局 .container 的 1200px 上限) */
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

/* ---------- 通用 ---------- */
.sol-h2 {
  font-size: var(--fs-h2);
  line-height: var(--lh-tight);
  font-weight: var(--fw-bold);
  margin-bottom: var(--sp-6);
}

.sol-h2--center {
  text-align: center;
  margin-bottom: var(--sp-2);
}

.sol-p {
  color: var(--color-text-sub);
  font-size: 17px;
  line-height: 27px;

  & + & {
    margin-top: var(--sp-4);
  }
}

.sol-btn {
  display: inline-flex;
  align-items: center;
  padding: 12px 32px;
  border-radius: var(--radius-pill);
  font-weight: var(--fw-medium);
  cursor: pointer;

  &--accent {
    background: $accent;
    color: var(--color-text-inverse);

    &:hover {
      opacity: 0.9;
    }
  }

  &--ghost {
    border: 1px solid var(--color-border);
    background: transparent;
    color: var(--color-text-sub);

    &:hover {
      color: $accent;
      border-color: $accent;
    }
  }
}

/* ---------- 1. Hero ----------
   参考站样式:白底 + 左上灰色斜切线条装饰(原图) */
.sol-hero {
  background:
    url('../../assets/business/enterprise/enterprise_bg_2_9cfe19d203.png') left top / 100% auto
      no-repeat,
    var(--color-bg-page);
  padding: var(--sp-6) 0 var(--sp-section);
}

.sol-hero__inner {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 0.95fr);
  gap: var(--sp-10);
  align-items: center;
}

.sol-crumb {
  display: flex;
  gap: var(--sp-2);
  font-size: 14px;
  color: var(--color-text-sub);
  margin-bottom: var(--sp-4);

  a:hover {
    color: $accent;
  }
}

.sol-hero__title {
  font-size: var(--fs-h1);
  line-height: var(--lh-tight);
  font-weight: var(--fw-bold);
  margin-bottom: var(--sp-4);
}

.sol-hero__lead {
  color: var(--color-text-sub);
  font-size: 17px;
  line-height: 27px;
  margin-bottom: var(--sp-8);
}

.sol-hero__ctas {
  display: flex;
  gap: var(--sp-4);
  flex-wrap: wrap;
}

/* 右侧大图出血:宽屏突破版心到视口右缘 */
.sol-hero__media {
  :deep(.lazy-image) {
    border-radius: 0;
    box-shadow: var(--shadow-card);
  }
}

/* ---------- 2. 方案介绍 ---------- */
.sol-intro__inner {
  display: grid;
  grid-template-columns: minmax(0, 1.5fr) minmax(0, 1fr);
  gap: var(--sp-10);
  align-items: start;
}

.sol-intro__side {
  position: sticky;
  /* 吸在全站固定 Header 之下 */
  top: calc(var(--header-h) + var(--sp-6));
  padding: var(--sp-8);
  background: var(--color-bg-page);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.sol-side__title {
  font-size: var(--fs-h3);
  font-weight: var(--fw-bold);
  margin-bottom: var(--sp-4);
}

.sol-side__list {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  margin-bottom: var(--sp-6);
}

.sol-side__item {
  display: flex;
  gap: var(--sp-3);
  font-size: 15px;
  line-height: 24px;
  color: var(--color-text-main);
}

.sol-side__no {
  flex: none;
  color: $accent;
  font-weight: var(--fw-bold);
}

.sol-side__meta {
  border-top: 1px solid var(--color-border);
  padding-top: var(--sp-4);
}

.sol-side__meta-k {
  font-size: 13px;
  color: var(--color-text-sub);

  & + .sol-side__meta-v {
    margin-bottom: var(--sp-3);
  }
}

.sol-side__meta-v {
  font-size: 15px;
  font-weight: var(--fw-medium);
}

/* ---------- 3. 接入流程 ---------- */
.sol-steps__sub {
  text-align: center;
  color: var(--color-text-sub);
  margin-bottom: var(--sp-8);
}

.sol-steps__grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--sp-6);
  counter-reset: step;
}

.sol-step {
  position: relative;
  padding: var(--sp-6);
  background: var(--color-bg-page);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);

  /* 步骤间连接线 */
  &:not(:last-child)::after {
    content: '';
    position: absolute;
    top: 50%;
    right: calc(var(--sp-6) * -1);
    width: var(--sp-6);
    border-top: 1px dashed var(--color-border);
  }
}

.sol-step__no {
  display: inline-block;
  font-size: 28px;
  font-weight: var(--fw-bold);
  color: transparent;
  -webkit-text-stroke: 1px $accent;
  margin-bottom: var(--sp-3);
}

.sol-step__title {
  font-size: var(--fs-h3);
  font-weight: var(--fw-bold);
  margin-bottom: var(--sp-2);
}

.sol-step__desc {
  color: var(--color-text-sub);
  font-size: 15px;
  line-height: 24px;
}

/* ---------- 4. 同类方案 ----------
   参考站样式:白底 + 右下粉色斜切线条装饰(原图) */
.sol-more {
  background:
    url('../../assets/business/enterprise/enterprise_bg_3_016d9b3663.png') right bottom / 100% auto
      no-repeat,
    var(--color-bg-page);
}

.sol-more__grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--sp-6);
}

.sol-card {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-4);
  background: var(--color-bg-page);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-card);
  cursor: pointer;
  transition:
    transform var(--dur-mid) var(--ease-out),
    box-shadow var(--dur-mid) var(--ease-out);

  &:hover {
    transform: translateY(-4px);
    box-shadow: var(--shadow-card);

    .sol-card__link {
      color: $accent;
    }
  }
}

.sol-card__title {
  font-size: var(--fs-h3);
  font-weight: var(--fw-bold);
}

.sol-card__desc {
  flex: 1;
  color: var(--color-text-sub);
  font-size: 15px;
  line-height: 24px;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.sol-card__link {
  color: var(--color-primary);
  font-size: var(--fs-sm);
  font-weight: var(--fw-medium);
  transition: color var(--dur-fast) var(--ease-out);
}

/* ---------- 5. CTA ---------- */
.sol-cta__box {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-8);
  flex-wrap: wrap;
  padding: var(--sp-10);
  border-radius: var(--radius-card);
  background:
    radial-gradient(600px 200px at 90% 120%, rgba(255, 77, 141, 0.25) 0%, transparent 60%),
    var(--color-bg-dark);
  color: var(--color-text-inverse);
}

.sol-cta__title {
  font-size: var(--fs-h2);
  font-weight: var(--fw-bold);
  margin-bottom: var(--sp-3);
}

.sol-cta__desc {
  color: rgba(255, 255, 255, 0.7);
  font-size: 15px;
  line-height: 24px;
  max-width: 560px;
}

/* ---------- 空态 ---------- */
.sol-empty {
  padding-block: var(--sp-section);
  text-align: center;
}

/* ---------- 响应式 ---------- */
@include mq-down(lg) {
  .sol-intro__inner {
    grid-template-columns: 1fr;
  }

  .sol-intro__side {
    position: static;
  }

  .sol-steps__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));

    .sol-step:not(:last-child)::after {
      display: none;
    }
  }

  .sol-more__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@include mq-down(md) {
  .sol-hero__inner {
    grid-template-columns: 1fr;
  }

  .sol-hero__media {
    order: -1;
  }

  .sol-steps__grid,
  .sol-more__grid {
    grid-template-columns: 1fr;
  }

  .sol-cta__box {
    padding: var(--sp-8);
  }
}
</style>


