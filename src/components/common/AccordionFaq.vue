<script setup lang="ts">
// 手风琴 FAQ —— 会员页等
import { ref } from 'vue'
import type { FaqItem } from '@/api/types'

interface Props {
  items: FaqItem[]
}

defineProps<Props>()
const openIdx = ref<number | null>(0)

function toggle(i: number) {
  openIdx.value = openIdx.value === i ? null : i
}
</script>

<template>
  <div class="faq">
    <div v-for="(item, i) in items" :key="item.q" class="faq__item" :class="{ 'is-open': openIdx === i }">
      <button class="faq__q" type="button" @click="toggle(i)">
        <span>{{ item.q }}</span>
        <span class="faq__icon" aria-hidden="true">{{ openIdx === i ? '−' : '+' }}</span>
      </button>
      <Transition name="faq-slide">
        <div v-if="openIdx === i" class="faq__a">
          <p>{{ item.a }}</p>
        </div>
      </Transition>
    </div>
  </div>
</template>

<style scoped>
.faq {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}

.faq__item {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-card);
  background: #fff;
  overflow: hidden;
}

.faq__item.is-open {
  border-color: var(--color-primary-light);
}

.faq__q {
  width: 100%;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: var(--sp-4);
  padding: var(--sp-4) var(--sp-6);
  font-size: var(--fs-body);
  font-weight: var(--fw-medium);
  text-align: left;
}

.faq__icon {
  color: var(--color-primary);
  font-size: 20px;
  line-height: 1;
}

.faq__a {
  padding: 0 var(--sp-6) var(--sp-4);
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
}

.faq-slide-enter-active,
.faq-slide-leave-active {
  transition:
    opacity var(--dur-fast) var(--ease-out),
    transform var(--dur-fast) var(--ease-out);
}

.faq-slide-enter-from,
.faq-slide-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}
</style>
