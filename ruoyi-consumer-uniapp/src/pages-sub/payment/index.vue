<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import { paymentCashier, paymentStatus, mockPaySuccess } from '@/api/payment'
import type { CashierView } from '@/api/payment'
import type { PaymentStatusView } from '@/types/trade'
import { formatCent, formatTime, statusTagClass, statusText } from '@/utils/format'
import { showError } from '@/utils/request'

const orderId = ref('')
const status = ref<PaymentStatusView | null>(null)
const cashier = ref<CashierView | null>(null)
const loading = ref(false)
const prepaying = ref(false)
const mockPaying = ref(false)
const pollCount = ref(0)
/** 本地联调开关：后端也必须在 MOCK 渠道 + mock-checkout-enabled 下才会接受 */
const showMockPay = import.meta.env.VITE_DEV_MOCK_PAY === 'true'
let pollTimer: ReturnType<typeof setInterval> | undefined

const isPaid = computed(() => status.value?.paymentStatus === 'PAID')

onLoad(async (query) => {
  if (!query || !query.orderId) {
    uni.showToast({ title: '缺少订单参数', icon: 'none' })
    return
  }
  orderId.value = query.orderId
  await refreshStatus()
  if (!isPaid.value) startPolling()
})

onUnload(() => {
  stopPolling()
})

function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = undefined
  }
}

function startPolling() {
  stopPolling()
  pollCount.value = 0
  pollTimer = setInterval(async () => {
    pollCount.value += 1
    await refreshStatus()
    if (isPaid.value || pollCount.value >= 60) stopPolling()
    if (isPaid.value) {
      uni.showToast({ title: '支付成功', icon: 'success' })
      setTimeout(() => {
        uni.redirectTo({ url: `/pages-sub/order/detail?id=${orderId.value}` })
      }, 1000)
    }
  }, 2000)
}

async function refreshStatus() {
  try {
    status.value = await paymentStatus(orderId.value)
  } catch (e) {
    showError(e instanceof Error ? e.message : '支付状态查询失败')
  }
}

function goDetail() {
  uni.redirectTo({ url: `/pages-sub/order/detail?id=${orderId.value}` })
}

function requestWechatPayment(params: Record<string, unknown>) {
  const signType = params.signType === 'MD5' || params.signType === 'HMAC-SHA256' ? params.signType : 'RSA'
  uni.requestPayment({
    provider: 'wxpay',
    timeStamp: String(params.timeStamp ?? ''),
    nonceStr: String(params.nonceStr ?? ''),
    package: String(params.package ?? ''),
    signType,
    paySign: String(params.paySign ?? ''),
    success: () => {
      stopPolling()
      refreshStatus().then(() => {
        if (isPaid.value) {
          uni.showToast({ title: '支付成功', icon: 'success' })
          setTimeout(() => {
            uni.redirectTo({ url: `/pages-sub/order/detail?id=${orderId.value}` })
          }, 1000)
        }
      })
    },
    fail: (failure) => {
      const msg = failure && failure.errMsg ? failure.errMsg : '支付未完成'
      showError(msg.includes('cancel') ? '已取消支付' : '支付失败，请重试')
      startPolling()
    }
  })
}

async function onPrepay() {
  if (prepaying.value || isPaid.value) return
  prepaying.value = true
  try {
    cashier.value = await paymentCashier(orderId.value)
    const params = cashier.value.cashierParams
    if (params && Object.keys(params).length > 0) {
      // 渠道下发收银台参数（微信小程序契约），直接拉起支付；轮询作为回调丢失的兜底
      // #ifdef MP-WEIXIN
      requestWechatPayment(params)
      startPolling()
      return
      // #endif
      // #ifndef MP-WEIXIN
      uni.showToast({ title: '请在微信小程序内完成支付', icon: 'none' })
      // #endif
    }
    // MOCK 渠道或无直连参数：转为状态轮询
    startPolling()
  } catch (e) {
    showError(e instanceof Error ? e.message : '预支付失败')
  } finally {
    prepaying.value = false
  }
}

/** 本地联调：让后端按真实回调链路结算这笔订单，成功后与轮询到账走同一跳转 */
async function onMockPay() {
  if (mockPaying.value || isPaid.value) return
  mockPaying.value = true
  try {
    status.value = await mockPaySuccess(orderId.value)
    if (isPaid.value) {
      stopPolling()
      uni.showToast({ title: '支付成功', icon: 'success' })
      setTimeout(() => {
        uni.redirectTo({ url: `/pages-sub/order/detail?id=${orderId.value}` })
      }, 1000)
    } else {
      showError('渠道未完成收款，请稍后刷新')
    }
  } catch (e) {
    showError(e instanceof Error ? e.message : '模拟支付失败')
  } finally {
    mockPaying.value = false
  }
}
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="row">
        <view class="list-title" style="margin-bottom: 0;">订单支付</view>
        <view :class="statusTagClass(status?.paymentStatus || '')">
          {{ statusText(status?.paymentStatus) }}
        </view>
      </view>
      <view class="cell" style="margin-top: 12rpx;">
        <text class="muted">订单编号</text>
        <text>{{ orderId }}</text>
      </view>
      <view class="cell">
        <text class="muted">待付金额</text>
        <text style="font-weight: 600;">{{ formatCent(status?.amount ?? null) }}</text>
      </view>
      <view v-if="status && status.paidTime" class="cell">
        <text class="muted">支付完成时间</text>
        <text>{{ formatTime(status.paidTime) }}</text>
      </view>
    </view>

    <view v-if="cashier" class="card">
      <view class="list-title">支付单信息</view>
      <view class="cell">
        <text class="muted">支付单号</text>
        <text>{{ cashier.paymentOrderId }}</text>
      </view>
      <view class="cell">
        <text class="muted">金额</text>
        <text>{{ formatCent(cashier.amount) }}</text>
      </view>
      <view class="muted">预支付令牌：{{ cashier.prepayToken.slice(0, 24) }}…</view>
    </view>

    <!-- #ifndef MP-WEIXIN -->
    <view class="card">
      <view class="list-title">H5 支付说明</view>
      <view class="muted">
        微信小程序收银台只能在微信内拉起，且 H5 无法使用小程序支付。</view>
      <view v-if="showMockPay" class="muted" style="margin-top: 8rpx;">
        本地联调可直接点“模拟支付成功”，后端会按真实回调链路结算本单。</view>
    </view>
    <!-- #endif -->

    <view v-if="cashier && (!cashier.cashierParams || Object.keys(cashier.cashierParams).length === 0)" class="card">
      <view class="list-title">轮询说明</view>
      <view class="muted">当前支付渠道未下发收银台参数，创建支付单后将自动轮询支付结果并跳转订单详情。</view>
    </view>

    <button v-if="!isPaid" class="btn btn-primary" :class="{ 'btn-disabled': prepaying }" @tap="onPrepay">
      {{ cashier ? '重新拉起支付' : '拉起支付' }}
    </button>
    <!-- #ifndef MP-WEIXIN -->
    <button
      v-if="!isPaid && showMockPay"
      class="btn btn-ghost"
      :class="{ 'btn-disabled': mockPaying }"
      @tap="onMockPay"
    >
      {{ mockPaying ? '处理中...' : '模拟支付成功（仅本地联调）' }}
    </button>
    <!-- #endif -->
    <button v-if="isPaid" class="btn btn-primary" @tap="goDetail">
      查看订单详情
    </button>
    <button class="btn btn-ghost" @tap="refreshStatus">刷新支付状态</button>
  </view>
</template>
