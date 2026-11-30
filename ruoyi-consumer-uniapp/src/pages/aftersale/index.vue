<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { listAfterSales } from '@/api/aftersale'
import type { AfterSale } from '@/types/communication'
import { formatCent, formatTime, statusTagClass, statusText } from '@/utils/format'
import { showError } from '@/utils/request'

const TYPE_TEXT: Record<string, string> = {
  REDO: '重做',
  PART_REFUND: '部分退款',
  FULL_REFUND: '全额退款'
}

const list = ref<AfterSale[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    list.value = (await listAfterSales(50)) || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '售后记录加载失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  load()
})

function typeText(type: string): string {
  return TYPE_TEXT[type] || type
}

function goDetail(item: AfterSale) {
  uni.navigateTo({ url: `/pages-sub/aftersale/detail?afterSaleId=${item.id}` })
}
</script>

<template>
  <view class="page">
    <view v-if="loading" class="empty">加载中...</view>
    <view v-else-if="list.length === 0" class="empty">暂无售后记录</view>

    <view v-for="item in list" :key="item.id" class="card" @tap="goDetail(item)">
      <view class="row" style="margin-bottom: 12rpx;">
        <view style="font-weight: 600;">售后单 #{{ item.id }} · {{ typeText(item.type) }}</view>
        <view :class="statusTagClass(item.status)">{{ statusText(item.status) }}</view>
      </view>
      <view class="muted" style="margin-bottom: 8rpx;">关联订单：{{ item.orderId }}</view>
      <view class="row">
        <text class="muted">{{ formatTime(item.createTime) }}</text>
        <text style="font-weight: 600;">{{ formatCent(item.expectedAmount) }}</text>
      </view>
    </view>
  </view>
</template>
