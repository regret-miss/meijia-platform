<script setup lang="ts">
// 货币下拉 —— 参照 perfectcorp「服务计划&价格」货币选择器
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { currencies, type Currency } from '../data'

const props = defineProps<{ modelValue: string }>()
const emit = defineEmits<{ 'update:modelValue': [code: string] }>()

const open = ref(false)
const keyword = ref('')
const root = ref<HTMLElement>()

const current = computed(
  () => currencies.find((c) => c.code === props.modelValue) ?? currencies[0],
)

const filtered = computed(() => {
  const k = keyword.value.trim().toLowerCase()
  if (!k) return currencies
  return currencies.filter(
    (c) =>
      c.code.toLowerCase().includes(k) || c.zh.includes(keyword.value.trim()) || c.en.toLowerCase().includes(k),
  )
})

function toggle() {
  open.value = !open.value
}

function select(c: Currency) {
  emit('update:modelValue', c.code)
  open.value = false
  keyword.value = ''
}

function onDocClick(e: MouseEvent) {
  if (root.value && !root.value.contains(e.target as Node)) open.value = false
}

watch(open, (v) => {
  if (v) document.addEventListener('mousedown', onDocClick, true)
  else document.removeEventListener('mousedown', onDocClick, true)
})

onBeforeUnmount(() => document.removeEventListener('mousedown', onDocClick, true))
</script>

<template>
  <div ref="root" class="cur">
    <button type="button" class="cur__trigger" @click="toggle">
      <span class="cur__label">{{ current.zh }}</span>
      <span class="cur__chevron" :class="{ 'is-open': open }" aria-hidden="true">
        <svg viewBox="0 0 10 6" width="10" height="6" fill="none" xmlns="http://www.w3.org/2000/svg">
          <path d="M1 1l4 4 4-4" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
      </span>
    </button>

    <div v-if="open" class="cur__panel">
      <input
        v-model="keyword"
        class="cur__search"
        type="text"
        placeholder="输入货币名称或符号，如 &quot;USD&quot;"
      />
      <div class="cur__scroll">
        <div class="cur__grid">
          <button
            v-for="c in filtered"
            :key="c.code"
            type="button"
            class="cur__tile"
            :class="{ 'is-active': c.code === current.code }"
            @click="select(c)"
          >
            <span class="cur__flag">{{ c.flag }}</span>
            <span>{{ c.code }}</span>
          </button>
        </div>
        <ul class="cur__list">
          <li v-for="c in filtered" :key="c.code">
            <button
              type="button"
              class="cur__row"
              :class="{ 'is-active': c.code === current.code }"
              @click="select(c)"
            >
              {{ c.zh }}({{ c.code }}) <span class="cur__en">{{ c.en }}</span>
            </button>
          </li>
        </ul>
        <p v-if="!filtered.length" class="cur__empty">未找到相关货币</p>
      </div>
    </div>
  </div>
</template>

<style scoped>
.cur {
  position: relative;
}

.cur__trigger {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-2);
  padding: 8px var(--sp-4);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-page);
  color: var(--color-text-main);
  font-size: var(--fs-sm);
  cursor: pointer;
}

.cur__label {
  line-height: 1;
}

.cur__chevron {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 16px;
  width: 16px;
  height: 16px;
  line-height: 1;
  transition: transform var(--dur-fast) var(--ease-out);
}

.cur__chevron svg {
  display: block;
}

.cur__chevron.is-open {
  transform: rotate(180deg);
}

.cur__panel {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  z-index: 40;
  width: 440px;
  max-width: calc(100vw - 32px);
  padding: var(--sp-4);
  background: var(--color-bg-page);
  border-radius: var(--radius-card);
  box-shadow: var(--mem-shadow-pop);
}

.cur__search {
  width: 100%;
  box-sizing: border-box;
  padding: 10px var(--sp-4);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  font-size: var(--fs-sm);
  outline: none;
}

.cur__search:focus {
  border-color: var(--color-primary);
}

.cur__scroll {
  max-height: 420px;
  overflow-y: auto;
  margin-top: var(--sp-4);
}

.cur__grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: var(--sp-3);
}

.cur__tile {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  padding: 9px var(--sp-3);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--mem-bg-subtle);
  color: var(--color-text-main);
  font-size: var(--fs-sm);
  cursor: pointer;
  transition:
    border-color var(--dur-fast) var(--ease-out),
    color var(--dur-fast) var(--ease-out);
}

.cur__tile:hover {
  border-color: var(--color-primary);
}

.cur__tile.is-active {
  border-color: var(--color-primary);
  color: var(--color-primary);
  font-weight: var(--fw-medium);
}

.cur__flag {
  font-size: var(--fs-body);
  line-height: 1;
}

.cur__list {
  list-style: none;
  margin: var(--sp-4) 0 0;
  padding: 0;
}

.cur__row {
  display: block;
  width: 100%;
  text-align: left;
  padding: 10px var(--sp-2);
  border: none;
  background: none;
  color: var(--color-text-main);
  font-size: var(--fs-sm);
  cursor: pointer;
}

.cur__row:hover {
  color: var(--color-primary);
}

.cur__row.is-active {
  color: var(--color-primary);
  font-weight: var(--fw-medium);
}

.cur__en {
  color: var(--color-text-sub);
  font-weight: var(--fw-regular);
}

.cur__empty {
  padding: var(--sp-6) 0;
  text-align: center;
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
}
</style>
