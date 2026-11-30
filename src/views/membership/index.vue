<script setup lang="ts">
// =============================================================
// 会员充值 —— ★ 唯一维护人:hy
// 充值流程状态机由 stores/membership 管理
// =============================================================
import { computed, reactive, ref } from 'vue'
import SectionTitle from '@/components/common/SectionTitle.vue'
import PricingCard from '@/components/common/PricingCard.vue'
import CurrencySelect from './components/CurrencySelect.vue'
import AccordionFaq from '@/components/common/AccordionFaq.vue'
import CtaSection from '@/components/common/CtaSection.vue'
import LoadingState from '@/components/common/LoadingState.vue'
import { useMembershipStore } from '@/stores/membership'
import {
  compareCategories,
  cCompareCategories,
  faqItems,
  cFaqItems,
  bCmpColumns,
  cCmpColumns,
  planGroups,
  cPlanGroups,
  billingNotes,
  cBillingNotes,
  currencies,
  defaultCurrency,
  bottomCta,
} from './data'
import type { CompareCell, CompareRow } from './data'

const store = useMembershipStore()

/** 受众切换:B端(商户 SaaS,同原每月) / C端(个人消费,内容来自项目计划书) */
const audience = ref<'b' | 'c'>('b')
const currencyCode = ref(defaultCurrency.code)
const currency = computed(
  () => currencies.find((c) => c.code === currencyCode.value) ?? defaultCurrency,
)

/** B/C 端均支持多货币换算,计价货币由右上角货币选择器决定(默认人民币) */
const activeCurrency = computed(() => currency.value)

const activeGroups = computed(() => (audience.value === 'b' ? planGroups : cPlanGroups))
const activeNotes = computed(() => (audience.value === 'b' ? billingNotes : cBillingNotes))
const activeCompare = computed(() => (audience.value === 'b' ? compareCategories : cCompareCategories))
const activeFaq = computed(() => (audience.value === 'b' ? faqItems : cFaqItems))
const activeCmpColumns = computed(() => (audience.value === 'b' ? bCmpColumns : cCmpColumns))

/** 套餐价(CNY)折算为当前展示货币 */
function converted(priceCny: number) {
  return Math.round(priceCny * activeCurrency.value.rate).toLocaleString()
}

/** 对比表展开的分组(默认全部折叠,与参考站一致) */
const openGroups = reactive(new Set<string>())

const allGroupKeys = computed(() =>
  activeCompare.value.flatMap((c) =>
    c.groups.filter((g) => g.collapsible !== false).map((g) => c.name + g.name),
  ),
)

const hasCollapsible = computed(() => allGroupKeys.value.length > 0)

const isAllExpanded = computed(() => allGroupKeys.value.every((k) => openGroups.has(k)))

function toggleGroup(key: string) {
  if (openGroups.has(key)) openGroups.delete(key)
  else openGroups.add(key)
}

function expandAll() {
  allGroupKeys.value.forEach((k) => openGroups.add(k))
}

function collapseAll() {
  allGroupKeys.value.forEach((k) => openGroups.delete(k))
}

function rowCells(row: CompareRow): CompareCell[] {
  return [row.basic, row.premium, row.enterprise]
}

</script>

<template>
  <div class="page-membership">
    <!-- 步骤 1:服务计划&价格 -->
    <section v-if="store.step === 'select-plan'" class="section plan-section">
      <div class="container">
        <div class="plan-controls">
          <div class="plan-toggle" role="group" aria-label="受众切换">
            <button
              type="button"
              :class="{ 'is-active': audience === 'b' }"
              @click="audience = 'b'"
            >
              B端
            </button>
            <button
              type="button"
              :class="{ 'is-active': audience === 'c' }"
              @click="audience = 'c'"
            >
              C端
            </button>
          </div>
          <CurrencySelect v-model="currencyCode" />
        </div>

        <div class="plan-groups" :class="{ 'plan-groups--single': activeGroups.length === 1 }">
          <div v-for="g in activeGroups" :key="g.id" class="plan-group" :class="`plan-group--${g.tone}`">
            <h3 class="plan-group__title">{{ g.title }}</h3>
            <p class="plan-group__subtitle">{{ g.subtitle }}</p>
            <div class="plan-group__cards">
              <PricingCard
                v-for="p in g.plans"
                :key="p.id"
                :plan="p"
                :currency="activeCurrency"
                @select="store.selectPlan"
              />
            </div>
          </div>
        </div>

        <ul class="plan-notes">
          <li v-for="n in activeNotes" :key="n">{{ n }}</li>
        </ul>
      </div>
    </section>

    <!-- 加载页:任意套餐按钮进入(全站公共 LoadingState,50 秒后弹出加载失败卡片) -->
    <section v-else class="section">
      <div class="container">
        <LoadingState @back="store.reset()" />
      </div>
    </section>

    <!-- 完整计划功能列表和比较(不随 B/C 端切换变化) -->
    <section v-if="store.step === 'select-plan'" class="section cmp-section">
      <div class="container">
        <SectionTitle title="完整计划功能列表和比较" />
        <div class="cmp-scroll">
          <div class="cmp-table">
            <!-- 表头:套餐名 + 操作按钮 -->
            <div class="cmp-row cmp-row--head">
              <div class="cmp-cell cmp-cell--label" />
              <div class="cmp-cell cmp-cell--plan" v-for="col in activeCmpColumns" :key="col.name">
                <p class="cmp-plan-name">{{ col.name }}</p>
                <button
                  type="button"
                  class="cmp-plan-btn"
                  :class="`cmp-plan-btn--${col.tone}`"
                  @click="col.planId && store.selectPlan(col.planId)"
                >
                  {{ col.cta }}
                </button>
              </div>
            </div>

            <template v-for="cat in activeCompare" :key="cat.name">
              <!-- 分类标题 -->
              <div class="cmp-row cmp-row--cat">
                <div class="cmp-cell cmp-cell--label">
                  <span class="cmp-cat-title">{{ cat.name }}</span>
                </div>
                <div class="cmp-cell cmp-cell--value" />
                <div class="cmp-cell cmp-cell--value" />
                <div class="cmp-cell cmp-cell--value" />
              </div>

              <template v-for="grp in cat.groups" :key="cat.name + grp.name">
                <!-- 可折叠分组标题 -->
                <button
                  v-if="grp.collapsible !== false"
                  type="button"
                  class="cmp-row cmp-row--group"
                  @click="toggleGroup(cat.name + grp.name)"
                >
                  <span class="cmp-cell cmp-cell--label cmp-group-label">
                    {{ grp.name }}
                    <span
                      class="cmp-arrow"
                      :class="{ 'is-open': openGroups.has(cat.name + grp.name) }"
                      aria-hidden="true"
                    >⌄</span>
                  </span>
                  <span class="cmp-cell cmp-cell--value" />
                  <span class="cmp-cell cmp-cell--value" />
                  <span class="cmp-cell cmp-cell--value" />
                </button>

                <!-- 功能行 -->
                <div
                  v-for="row in grp.rows"
                  v-show="grp.collapsible === false || openGroups.has(cat.name + grp.name)"
                  :key="row.name"
                  class="cmp-row"
                >
                  <div class="cmp-cell cmp-cell--label">{{ row.name }}</div>
                  <div
                    v-for="(cell, ci) in rowCells(row)"
                    :key="ci"
                    class="cmp-cell cmp-cell--value"
                  >
                    <span v-if="cell === true" class="cmp-check">✓</span>
                    <span v-else-if="cell === false" class="cmp-dash">—</span>
                    <span v-else>{{ cell }}</span>
                  </div>
                </div>
              </template>
            </template>
          </div>
        </div>

        <div v-if="hasCollapsible" class="cmp-expand">
          <button type="button" class="cmp-expand-btn" @click="isAllExpanded ? collapseAll() : expandAll()">
            {{ isAllExpanded ? '收起完整选单' : '看完整选单' }}
            <span class="cmp-arrow" :class="{ 'is-open': isAllExpanded }" aria-hidden="true">⌄</span>
          </button>
        </div>
      </div>
    </section>

    <!-- 常见问题 -->
    <section v-if="store.step === 'select-plan'" class="section cmp-section">
      <div class="container">
        <SectionTitle title="常见问题" />
        <AccordionFaq :items="activeFaq" />
      </div>
    </section>

    <!-- 底部 CTA(全站公共组件,与首页/产品页同款;套餐页与 Loading 页均显示) -->
    <CtaSection
      :title="bottomCta.title"
      :desc="bottomCta.desc"
      :buttons="bottomCta.buttons"
    />

  </div>
</template>

<style scoped lang="scss">
@use '@/styles/mixins.scss' as *;

// 整页字号放大(自定义属性沿 DOM 继承给所有子组件)
.page-membership {
  --fs-h1: clamp(32px, 4.4vw, 52px);
  --fs-h2: clamp(24px, 3.2vw, 40px);
  --fs-h3: 24px;
  --fs-body: 18px;
  --fs-sm: 16px;
  --fs-xs: 14px;

  // 页面专属视觉变量(沿 DOM 继承,规则内不写死色值/字号)
  --fs-plan-name: 28px; // B端周期卡标题
  --mem-text-disabled: #c9cdd4;
  --mem-bg-subtle: #fafafa;
  --mem-shadow-pop: 0 10px 40px rgba(0, 0, 0, 0.14);
}

// ---------- 服务计划&价格 ----------
.plan-controls {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--sp-4);
  margin-bottom: var(--sp-8);
}

.plan-toggle {
  display: inline-flex;
  padding: 4px;
  border-radius: var(--radius-sm);
  background: var(--color-bg-gray);
}

.plan-toggle button {
  padding: 8px 26px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: none;
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
  cursor: pointer;
  transition:
    color var(--dur-fast) var(--ease-out),
    background var(--dur-fast) var(--ease-out);
}

.plan-toggle button.is-active {
  background: var(--color-bg-page);
  border-color: var(--color-accent);
  color: var(--color-accent);
}

.plan-groups {
  display: grid;
  grid-template-columns: 5fr 11fr;
  gap: var(--sp-6);
  align-items: stretch;
}

.plan-groups--single {
  grid-template-columns: 1fr;

  .plan-group__cards {
    grid-template-columns: repeat(3, 1fr);
  }

  :deep(.plan-card__name) {
    font-size: var(--fs-plan-name);
  }
}

.plan-group {
  --panel-cool: #edeffc;
  --panel-warm: #fcefF3;

  display: flex;
  flex-direction: column;
  padding: var(--sp-6);
  border-radius: 16px;
}

.plan-group--cool {
  background: var(--panel-cool);
}

.plan-group--warm {
  background: var(--panel-warm);
}

.plan-group__title {
  font-size: var(--fs-h3);
  font-weight: var(--fw-medium);
  color: var(--color-text-main);
}

.plan-group__subtitle {
  margin: var(--sp-1) 0 var(--sp-6);
  font-size: var(--fs-sm);
  color: var(--color-text-sub);
}

.plan-group__cards {
  display: grid;
  flex: 1;
  gap: var(--sp-6);
}

.plan-group--warm .plan-group__cards {
  grid-template-columns: repeat(2, 1fr);
}

.plan-section {
  padding-bottom: var(--sp-6);
}

.plan-notes {
  margin-top: var(--sp-6);
  padding-left: var(--sp-6);
  list-style: disc;
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
}

// ---------- 完整计划功能列表和比较 ----------
.cmp-section {
  padding-top: var(--sp-6);
  --cmp-col-bg: var(--mem-bg-subtle);
  --cmp-check: #f23b77;
  --cmp-row-hover: #fdf0f5;
  --grad-cool: linear-gradient(90deg, #4c7cf8, #9a5cf0);
  --grad-warm: linear-gradient(90deg, #f78e3d, #f4406c);
}

.cmp-scroll {
  overflow-x: auto;
}

.cmp-table {
  min-width: 880px;
}

.cmp-row {
  display: grid;
  grid-template-columns: 2fr 1.4fr 1.4fr 1.4fr;
  align-items: center;
  text-align: left;
  background: none;
  border: none;
  width: 100%;
  cursor: default;
}

.cmp-cell {
  padding: var(--sp-4) var(--sp-3);
  font-size: var(--fs-sm);
  color: var(--color-text-main);
}

.cmp-cell--label {
  background: var(--color-bg-page);
}

.cmp-cell--value {
  text-align: center;
  background: var(--cmp-col-bg);
}

.cmp-cell--plan {
  background: var(--color-bg-page);
  text-align: center;
  padding-top: var(--sp-6);
  padding-bottom: var(--sp-6);
}

.cmp-plan-name {
  margin-bottom: var(--sp-4);
  font-size: var(--fs-body);
  color: var(--color-text-main);
}

.cmp-plan-btn {
  display: inline-block;
  min-width: 200px;
  padding: 10px var(--sp-6);
  border: none;
  border-radius: var(--radius-sm);
  color: var(--color-text-inverse);
  font-size: var(--fs-sm);
  font-weight: var(--fw-medium);
  cursor: pointer;
  transition: filter var(--dur-fast) var(--ease-out);

  &:hover {
    filter: brightness(1.08);
  }
}

.cmp-plan-btn--cool {
  background: var(--grad-cool);
}

.cmp-plan-btn--warm {
  background: var(--grad-warm);
}

.cmp-row--head {
  border-bottom: 1px solid var(--color-border);
}

.cmp-cat-title {
  display: inline-block;
  padding-bottom: var(--sp-3);
  border-bottom: 1px solid var(--color-border);
  color: var(--cmp-check);
  font-weight: var(--fw-bold);
}

.cmp-row--group {
  cursor: pointer;
}

.cmp-group-label {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-weight: var(--fw-medium);
}

.cmp-arrow {
  display: inline-block;
  font-size: var(--fs-body);
  line-height: 1;
  transition: transform var(--dur-fast) var(--ease-out);

  &.is-open {
    transform: rotate(180deg);
  }
}

.cmp-row:not(.cmp-row--head):not(.cmp-row--cat):not(.cmp-row--group) {
  &:hover .cmp-cell--value {
    background: var(--cmp-row-hover);
  }
}

.cmp-check {
  color: var(--cmp-check);
  font-size: var(--fs-body);
  font-weight: var(--fw-bold);
}

.cmp-dash {
  color: var(--mem-text-disabled);
}

.cmp-expand {
  display: flex;
  justify-content: center;
  margin-top: var(--sp-8);
}

.cmp-expand-btn {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-2);
  padding: 10px var(--sp-8);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-pill);
  background: var(--color-bg-page);
  color: var(--color-text-main);
  font-size: var(--fs-sm);
  cursor: pointer;
  transition: border-color var(--dur-fast) var(--ease-out);

  &:hover {
    border-color: var(--color-accent);
    color: var(--color-accent);
  }
}

@include mq-down(lg) {
  .plan-groups {
    grid-template-columns: 1fr;
  }

  .plan-groups--single .plan-group__cards {
    grid-template-columns: 1fr;
  }
}

@include mq-down(md) {
  .plan-group--warm .plan-group__cards {
    grid-template-columns: 1fr;
  }
}
</style>
