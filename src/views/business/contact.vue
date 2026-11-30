<script setup lang="ts">
// =============================================================
// B 端联系我们(/business/contact) —— ★ 唯一维护人:lqy
// 企业方案页 CTA「联系我们」按钮的落地页,预约演示表单(Mock 提交)。
// =============================================================
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import CtaSection from '@/components/common/CtaSection.vue'
import type { CtaButton } from '@/api/types'
import { bottomCta } from './data'

/**
 * 本页就是「联系我们」落地页,共用 bottomCta 的「联系我们」会自链无跳转,
 * 故本页 CTA 按钮单独配置:两个按钮均跳全站加载页。
 */
const pageCta = {
  title: bottomCta.title,
  desc: bottomCta.desc,
  buttons: [
    { label: '联系我们', to: '/loading', variant: 'accent' },
    { label: 'AI 定制体验', to: '/loading', variant: 'outline' },
  ] satisfies CtaButton[],
}

const router = useRouter()

const form = reactive({ name: '', company: '', phone: '', demand: '' })
const errors = reactive<Record<string, string>>({})
const submitted = ref(false)

const RULES: Array<[keyof typeof form, string, string]> = [
  ['name', '请填写姓名', 'required'],
  ['company', '请填写公司名称', 'required'],
  ['phone', '请填写手机号', 'phone'],
]

function validate() {
  for (const k of Object.keys(errors)) delete errors[k]
  for (const [key, msg, type] of RULES) {
    const v = form[key].trim()
    if (type === 'required' && !v) errors[key] = msg
    if (type === 'phone' && !/^1\d{10}$/.test(v)) errors[key] = '请填写正确的 11 位手机号'
  }
  return Object.keys(errors).length === 0
}

function submit() {
  if (!validate()) return
  /* Mock 提交:后端就绪后替换为 api 请求 */
  submitted.value = true
}

function reset() {
  router.push('/business')
}
</script>

<template>
  <div class="ct">
    <div class="container ct__inner">
      <template v-if="!submitted">
        <h1 class="ct__title">预约非遗美业数字化方案演示</h1>
        <p class="ct__sub">留下联系方式,我们将在 1 个工作日内与您沟通需求并安排演示。</p>
        <form class="ct__form" @submit.prevent="submit">
          <label class="ct__field">
            <span class="ct__label">姓名</span>
            <input v-model="form.name" type="text" placeholder="您的称呼" />
            <em v-if="errors.name" class="ct__err">{{ errors.name }}</em>
          </label>
          <label class="ct__field">
            <span class="ct__label">公司 / 门店名称</span>
            <input v-model="form.company" type="text" placeholder="所在企业或门店" />
            <em v-if="errors.company" class="ct__err">{{ errors.company }}</em>
          </label>
          <label class="ct__field">
            <span class="ct__label">手机号</span>
            <input v-model="form.phone" type="tel" placeholder="用于接收演示安排" />
            <em v-if="errors.phone" class="ct__err">{{ errors.phone }}</em>
          </label>
          <label class="ct__field">
            <span class="ct__label">需求描述(选填)</span>
            <textarea v-model="form.demand" rows="4" placeholder="想解决的经营问题、期望上线时间等" />
          </label>
          <button class="ct__submit" type="submit">提交预约</button>
        </form>
      </template>
      <div v-else class="ct__done">
        <h1 class="ct__title">提交成功</h1>
        <p class="ct__sub">已收到您的预约信息,方案顾问会尽快与您联系。</p>
        <button class="ct__submit" type="button" @click="reset">返回企业方案</button>
      </div>
    </div>
  </div>

  <!-- 底部 CTA(全站公共组件,与首页同款;置于 .ct 之外,沿用其 padding-bottom 留白) -->
  <CtaSection :title="pageCta.title" :desc="pageCta.desc" :buttons="pageCta.buttons" />
</template>

<style scoped lang="scss">
.ct {
  padding-block: var(--sp-section);
}

.ct__inner {
  max-width: 640px;
}

.ct__title {
  font-size: var(--fs-h2);
  line-height: var(--lh-tight);
  font-weight: var(--fw-bold);
  margin-bottom: var(--sp-3);
}

.ct__sub {
  color: var(--color-text-sub);
  font-size: var(--fs-body);
  line-height: var(--lh-normal);
  margin-bottom: var(--sp-8);
}

.ct__form {
  display: flex;
  flex-direction: column;
  gap: var(--sp-6);
}

.ct__field {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  position: relative;
}

.ct__label {
  font-size: 15px;
  font-weight: var(--fw-medium);
}

.ct__field input,
.ct__field textarea {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-card);
  padding: 12px 16px;
  font-size: var(--fs-body);
  font-family: inherit;
  background: var(--color-bg-page);

  &:focus {
    outline: none;
    border-color: var(--color-accent);
  }
}

.ct__err {
  font-style: normal;
  color: var(--color-accent);
  font-size: 13px;
}

.ct__submit {
  align-self: flex-start;
  border: none;
  cursor: pointer;
  padding: 14px 40px;
  border-radius: var(--radius-pill);
  background: var(--color-accent);
  color: #fff;
  font-size: var(--fs-body);
  font-weight: var(--fw-medium);

  &:hover {
    opacity: 0.9;
  }
}

.ct__done {
  text-align: center;

  .ct__submit {
    align-self: center;
  }
}
</style>


