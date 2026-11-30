<script setup lang="ts">
// =============================================================
// 全站通用「服务加载中」页面 /loading
// 页头/首页/各页 CTA 等暂无真实落地页的按钮统一跳转到这里。
// 内容与会员充值页加载态完全一致(共用 LoadingState 组件):
//   · 50 秒后弹出加载失败卡片(返回 / 重试)
//   · 「返回」回到浏览器上一页;无历史记录时回首页
// =============================================================
import { useRouter } from 'vue-router'
import LoadingState from '@/components/common/LoadingState.vue'
import CtaSection from '@/components/common/CtaSection.vue'

const router = useRouter()

function goBack() {
  // vue-router 中 history.state.back 为 null 表示没有可回退的历史
  if (window.history.state?.back) router.back()
  else router.push('/home')
}

/** 与各页底部 CTA 同款;两个按钮均指向真实存在的页面,避免本页自链 */
const bottomCta = {
  title: '买一套甲饰，传一段湘韵',
  desc: '联系我们，获取专属定制方案与 B 端合作资料',
  buttons: [
    { label: '联系我们', to: '/business/contact', variant: 'accent' as const },
    { label: 'AI 定制体验', to: '/home', variant: 'outline' as const },
  ],
}
</script>

<template>
  <section class="section">
    <div class="container">
      <LoadingState @back="goBack" />
    </div>
  </section>

  <CtaSection :title="bottomCta.title" :desc="bottomCta.desc" :buttons="bottomCta.buttons" />
</template>
