<script setup lang="ts">
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { listOrders } from '@/api/trade'
import type { OrderView } from '@/types/trade'
import { formatCent, formatTime, statusTagClass, statusText } from '@/utils/format'
import { showError } from '@/utils/request'

const TABS = [
  { key: 'ALL', label: '全部' },
  { key: 'PENDING_PAYMENT', label: '待支付' },
  { key: 'PRODUCING', label: '生产中' },
  { key: 'READY_TO_SHIP', label: '待发货' },
  { key: 'SHIPPED', label: '已发货' },
  { key: 'COMPLETED', label: '已完成' },
  { key: 'AFTERSALE', label: '售后' }
]

const orders = ref<OrderView[]>([])
const activeTab = ref('ALL')
const loading = ref(false)

const filtered = computed(() =>
  orders.value.filter((view) => {
    if (activeTab.value === 'ALL') return true
    if (activeTab.value === 'AFTERSALE') {
      const s = view.order.afterSaleStatus
      return !!s && s !== 'NONE' && s !== 'CLOSED'
    }
    return view.order.orderStatus === activeTab.value
  })
)

async function load() {
  loading.value = true
  try {
    orders.value = (await listOrders(50)) || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '订单加载失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  load()
})

function switchTab(key: string) {
  activeTab.value = key
}

function goDetail(view: OrderView) {
  uni.navigateTo({ url: `/pages-sub/order/detail?id=${view.order.id}` })
}
</script>

<template>
  <view class="page">
    <scroll-view scroll-x class="tab-bar">
      <view class="tab-row">
        <view
          v-for="tab in TABS"
          :key="tab.key"
          class="tab-item"
          :class="{ active: activeTab === tab.key }"
          @tap="switchTab(tab.key)"
        >
          {{ tab.label }}
        </view>
      </view>
    </scroll-view>

    <view v-if="loading" class="empty">加载中...</view>
    <view v-else-if="filtered.length === 0" class="empty">该状态下暂无订单</view>

    <view v-for="view in filtered" :key="view.order.id" class="card" @tap="goDetail(view)">
      <view class="row" style="margin-bottom: 12rpx;">
        <view style="font-weight: 600;">{{ view.order.orderNo }}</view>
        <view :class="statusTagClass(view.order.orderStatus)">{{ statusText(view.order.orderStatus) }}</view>
      </view>
      <view class="row" style="margin-bottom: 8rpx;">
        <text class="muted">支付状态</text>
        <view :class="statusTagClass(view.order.paymentStatus)">{{ statusText(view.order.paymentStatus) }}</view>
      </view>
      <view class="row">
        <text class="muted">{{ formatTime(view.order.createTime) }}</text>
        <text style="font-weight: 600;">{{ formatCent(view.order.totalAmount) }}</text>
      </view>
    </view>
  </view>
</template>

<style scoped>
.tab-bar {
  white-space: nowrap;
  margin-bottom: 24rpx;
}
.tab-row {
  display: flex;
  flex-direction: row;
}
.tab-item {
  display: inline-block;
  padding: 12rpx 28rpx;
  margin-right: 16rpx;
  border-radius: 32rpx;
  background: #ffffff;
  color: #666666;
  font-size: 26rpx;
}
.tab-item.active {
  background: #2f6fd6;
  color: #ffffff;
}
</style>
