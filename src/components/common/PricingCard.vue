<script setup lang="ts">
// 服务计划套餐卡 —— 会员充值页(参照 perfectcorp「服务计划&价格」)
import type { BillingCycle, PlanCard, Currency } from '@/views/membership/data'
import { defaultCurrency } from '@/views/membership/data'

interface Props {
  plan: PlanCard
  billing?: BillingCycle
  currency?: Currency
}

withDefaults(defineProps<Props>(), { billing: 'monthly', currency: () => defaultCurrency })
defineEmits<{ select: [id: string] }>()
</script>

<template>
  <article class="plan-card">
    <span v-if="plan.badge" class="plan-card__badge">{{ plan.badge }}</span>
    <h3 class="plan-card__name">{{ plan.name }}</h3>
    <p class="plan-card__desc">{{ plan.desc }}</p>

    <div class="plan-card__price-area">
      <template v-if="plan.price">
        <p class="plan-card__price">
          <span v-if="plan.originalPrice" class="plan-card__original">
            {{ currency.symbol }}{{ Math.round(plan.originalPrice * currency.rate).toLocaleString() }}
          </span>
          <span class="plan-card__currency">{{ currency.symbol }}</span>
          <span class="plan-card__amount">{{ Math.round(plan.price * currency.rate).toLocaleString() }}</span>
          <span class="plan-card__period">{{ plan.period ?? '/月' }}</span>
        </p>
        <p v-if="billing === 'yearly'" class="plan-card__cycle">按年付费</p>
      </template>
      <p v-else class="plan-card__contact-line">联系我们，了解更多细节及报价</p>
    </div>

    <button
      v-if="plan.contact"
      type="button"
      class="plan-card__btn plan-card__btn--warm"
      @click="$emit('select', plan.id)"
    >
      商务联络
    </button>
    <template v-else>
      <button type="button" class="plan-card__btn plan-card__btn--cool" @click="$emit('select', plan.id)">
        {{ plan.cta ?? '30天免费试用' }}
      </button>
      <button
        v-if="!plan.noSubscribe"
        type="button"
        class="plan-card__link"
        @click="$emit('select', plan.id)"
      >
        或立即订阅
      </button>
    </template>

    <div class="plan-card__divider" />
    <p class="plan-card__incl">方案包括：</p>
    <ul class="plan-card__features">
      <li v-for="f in plan.features" :key="f">
        <span class="plan-card__check" aria-hidden="true">✓</span>{{ f }}
      </li>
    </ul>
  </article>
</template>

<style scoped>
.plan-card {
  --grad-cool: linear-gradient(90deg, #4c7cf8, #9a5cf0);
  --grad-warm: linear-gradient(90deg, #f78e3d, #f4406c);
  --plan-check: #e23b52;
  --plan-badge: #8b5cf6;
  --plan-badge-grad: linear-gradient(90deg, #3180fa 0%, #c453fa 100%);
  --fs-badge: 16px;
  --fs-amount: 34px;

  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: var(--sp-8) var(--sp-6);
  background: var(--color-bg-page);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-card);
}

.plan-card__badge {
  position: absolute;
  top: -1px;
  left: -1px;
  padding: 6px 16px;
  border-radius: 10px 0 10px 0;
  background: var(--plan-badge-grad);
  color: var(--color-text-inverse);
  font-size: var(--fs-badge);
  font-weight: var(--fw-medium);
}

.plan-card__name {
  font-size: var(--fs-h3);
  font-weight: var(--fw-medium);
  color: var(--color-text-main);
}

.plan-card__desc {
  margin-top: var(--sp-3);
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
  min-height: calc(var(--fs-sm) * var(--lh-normal) * 2);
}

/* 价格/联络区等高,保证三张卡按钮处于同一水平线 */
.plan-card__price-area {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 72px;
  margin-top: var(--sp-6);
}

.plan-card__original {
  color: var(--plan-check);
  font-size: var(--fs-body);
  text-decoration: line-through;
}

.plan-card__price {
  display: flex;
  align-items: baseline;
  justify-content: center;
  gap: var(--sp-1);
  color: var(--color-text-main);
}

.plan-card__currency {
  font-size: var(--fs-body);
  font-weight: var(--fw-bold);
}

.plan-card__amount {
  font-size: var(--fs-amount);
  font-weight: var(--fw-bold);
  line-height: 1;
}

.plan-card__period {
  font-size: var(--fs-sm);
  color: var(--color-text-sub);
}

.plan-card__cycle {
  margin-top: var(--sp-1);
  font-size: var(--fs-xs);
  color: var(--color-text-sub);
}

.plan-card__contact-line {
  font-size: var(--fs-body);
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
}

.plan-card__btn {
  width: 100%;
  margin-top: var(--sp-6);
  padding: 12px var(--sp-4);
  border: none;
  border-radius: var(--radius-sm);
  color: var(--color-text-inverse);
  font-size: var(--fs-sm);
  font-weight: var(--fw-medium);
  cursor: pointer;
  transition: filter var(--dur-fast) var(--ease-out);
}

.plan-card__btn:hover {
  filter: brightness(1.08);
}

.plan-card__btn:active {
  transform: scale(0.98);
}

.plan-card__btn--cool {
  background: var(--grad-cool);
}

.plan-card__btn--warm {
  background: var(--grad-warm);
}

.plan-card__link {
  margin-top: var(--sp-3);
  padding: 0;
  border: none;
  background: none;
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
  text-decoration: underline;
  cursor: pointer;
}

.plan-card__divider {
  width: 100%;
  margin: var(--sp-6) 0 var(--sp-4);
  border-top: 1px solid var(--color-border);
}

.plan-card__incl {
  align-self: flex-start;
  margin-bottom: var(--sp-3);
  font-size: var(--fs-sm);
  color: var(--color-text-main);
}

.plan-card__features {
  align-self: stretch;
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  text-align: left;
  font-size: var(--fs-sm);
  color: var(--color-text-main);
  line-height: 1.6;
}

.plan-card__check {
  margin-right: var(--sp-2);
  color: var(--plan-check);
  font-weight: var(--fw-bold);
}
</style>
