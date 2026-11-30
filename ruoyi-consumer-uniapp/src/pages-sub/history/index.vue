<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { clearHistory, listHistory, type HistoryItem } from '@/api/history'
import { formatCent, formatTime } from '@/utils/format'
import { showError } from '@/utils/request'

const activeType = ref<'' | 'VIEW' | 'TRYON'>('')
const items = ref<HistoryItem[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    items.value = (await listHistory(activeType.value || undefined)) || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '加载历史失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void load()
})

function switchType(t: '' | 'VIEW' | 'TRYON') {
  activeType.value = t
  void load()
}

function onClear() {
  if (items.value.length === 0) return
  uni.showModal({
    title: '清空记录',
    content: '确定清空试戴与浏览历史吗？',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await clearHistory()
        items.value = []
        uni.showToast({ title: '已清空', icon: 'none' })
      } catch (e) {
        showError(e instanceof Error ? e.message : '清空失败')
      }
    }
  })
}

function openProduct(item: HistoryItem) {
  uni.navigateTo({ url: `/pages/product/detail?id=${item.productId}` })
}
</script>

<template>
  <view class="page">
    <view class="card row">
      <view>
        <view class="list-title" style="margin-bottom: 4rpx;">试戴与浏览历史</view>
        <view class="muted">共 {{ items.length }} 条记录</view>
      </view>
      <text v-if="items.length > 0" class="muted" @tap="onClear">清空</text>
    </view>

    <view class="tab-row">
      <view class="chip" :class="{ active: activeType === '' }" @tap="switchType('')">全部</view>
      <view class="chip" :class="{ active: activeType === 'VIEW' }" @tap="switchType('VIEW')">浏览记录</view>
      <view class="chip" :class="{ active: activeType === 'TRYON' }" @tap="switchType('TRYON')">3D/AR 试戴</view>
    </view>

    <view v-if="loading" class="card"><view class="empty">加载中...</view></view>
    <view v-else-if="items.length === 0" class="card"><view class="empty">暂无历史记录</view></view>

    <view v-for="item in items" :key="item.id" class="card row" style="gap: 16rpx;" @tap="openProduct(item)">
      <image
        :src="item.coverUrl || 'https://images.unsplash.com/photo-1604654894610-df63bc536371?w=300&auto=format&fit=crop&q=80'"
        mode="aspectFill"
        class="thumb"
      />
      <view style="flex: 1;">
        <view class="row">
          <text style="font-weight: 600;">{{ item.title }}</text>
          <text class="type-tag">{{ item.historyType === 'TRYON' ? 'AR试戴' : '浏览' }}</text>
        </view>
        <view class="muted" style="font-size: 22rpx; margin: 6rpx 0;">
          {{ item.shapeLabel || '标准甲型' }} · {{ formatTime(item.lastViewedAt) }}
        </view>
        <view style="color: #2f7d32; font-weight: 700;">{{ formatCent(item.priceCent) }}</view>
      </view>
    </view>
  </view>
</template>

<style scoped>
.tab-row {
  display: flex;
  gap: 14rpx;
  margin-bottom: 18rpx;
}
.chip {
  padding: 10rpx 24rpx;
  border-radius: 28rpx;
  background: #ffffff;
  font-size: 24rpx;
  color: #556358;
}
.chip.active {
  background: #2f7d32;
  color: #ffffff;
}
.thumb {
  width: 120rpx;
  height: 120rpx;
  border-radius: 14rpx;
  background: #f2f4f2;
  flex-shrink: 0;
}
.type-tag {
  font-size: 20rpx;
  padding: 2rpx 12rpx;
  border-radius: 16rpx;
  background: #eef6ec;
  color: #2f7d32;
}
</style>
