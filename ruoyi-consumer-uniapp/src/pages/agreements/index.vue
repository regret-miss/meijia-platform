<script setup lang="ts">
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { acceptConsent, listConsentStates, listCurrentAgreements, withdrawConsent } from '@/api/privacy'
import type { AgreementType, ConsentState, PublicAgreement } from '@/types/consumer'
import { showError } from '@/utils/request'

const REQUIRED: AgreementType[] = ['TERMS', 'PRIVACY', 'HAND_PHOTO']

const agreements = ref<PublicAgreement[]>([])
const states = ref<ConsentState[]>([])
const loading = ref(false)
const submittingId = ref('')

const allAccepted = computed(() => REQUIRED.every((t) => isAccepted(t)))
/** 平台还没发布任何协议版本时，这里没有可同意的东西，不能把用户永久挡在登录流程里。 */
const nothingToConfirm = computed(() => !loading.value && agreements.value.length === 0)
const canEnter = computed(() => allAccepted.value || nothingToConfirm.value)

function isAccepted(type: string): boolean {
  const state = states.value.find((s) => s.type === type)
  return !!state && state.accepted
}

async function load() {
  loading.value = true
  try {
    const [list, consentStates] = await Promise.all([listCurrentAgreements(), listConsentStates()])
    agreements.value = list
    states.value = consentStates
  } catch (e) {
    showError(e instanceof Error ? e.message : '协议加载失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  load()
})

async function onAccept(agreement: PublicAgreement) {
  if (submittingId.value) return
  submittingId.value = agreement.id
  try {
    await acceptConsent(agreement.type, agreement.id)
    uni.showToast({ title: '已同意', icon: 'success' })
    await load()
  } catch (e) {
    showError(e instanceof Error ? e.message : '操作失败')
  } finally {
    submittingId.value = ''
  }
}

async function onWithdraw(agreement: PublicAgreement) {
  if (submittingId.value || agreement.type !== 'MARKETING') return
  submittingId.value = agreement.id
  try {
    await withdrawConsent(agreement.type)
    await load()
  } catch (e) {
    showError(e instanceof Error ? e.message : '操作失败')
  } finally {
    submittingId.value = ''
  }
}

function goHome() {
  if (!canEnter.value) return
  uni.reLaunch({ url: '/pages/home/index' })
}
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="list-title">协议确认</view>
      <view class="muted">需同意用户协议、隐私政策与手部照片使用说明后才能使用核心功能</view>
    </view>

    <view v-if="loading" class="empty">加载中...</view>
    <view v-else-if="agreements.length === 0" class="empty">平台暂未发布协议版本，无需确认</view>

    <view v-for="a in agreements" :key="a.id" class="card">
      <view class="row" style="margin-bottom: 12rpx;">
        <view style="font-weight: 600;">{{ a.title }}</view>
        <view :class="isAccepted(a.type) ? 'tag tag-success' : 'tag tag-warn'">
          {{ isAccepted(a.type) ? '已同意' : '未同意' }}
        </view>
      </view>
      <view class="muted" style="margin-bottom: 12rpx;">版本 {{ a.version }}</view>
      <scroll-view scroll-y class="content-box">
        <text class="muted">{{ a.content }}</text>
      </scroll-view>
      <button
        v-if="!isAccepted(a.type)"
        class="btn btn-primary"
        :class="{ 'btn-disabled': submittingId === a.id }"
        style="margin-top: 20rpx;"
        @tap="onAccept(a)"
      >
        {{ submittingId === a.id ? '提交中...' : '同意本协议' }}
      </button>
      <button
        v-else-if="a.type === 'MARKETING'"
        class="btn btn-ghost"
        :class="{ 'btn-disabled': submittingId === a.id }"
        style="margin-top: 20rpx;"
        @tap="onWithdraw(a)"
      >
        撤回营销同意
      </button>
    </view>

    <button class="btn btn-primary" :class="{ 'btn-disabled': !canEnter }" @tap="goHome">
      {{ allAccepted ? '进入首页' : nothingToConfirm ? '暂无需确认，进入首页' : '请先完成必要协议的确认' }}
    </button>
  </view>
</template>

<style scoped>
.content-box {
  max-height: 320rpx;
  background: #fafafa;
  border-radius: 12rpx;
  padding: 16rpx;
  box-sizing: border-box;
}
</style>
