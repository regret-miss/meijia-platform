<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { listFavorites, toggleFavorite, type FavoriteItem } from '@/api/favorite'
import { formatCent } from '@/utils/format'
import { showError } from '@/utils/request'

const items = ref<FavoriteItem[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    items.value = (await listFavorites('PRODUCT')) || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '加载收藏失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void load()
})

function openDetail(item: FavoriteItem) {
  uni.navigateTo({ url: `/pages/product/detail?id=${item.targetId}` })
}

async function removeFav(item: FavoriteItem) {
  try {
    await toggleFavorite({ targetType: item.targetType, targetId: item.targetId })
    items.value = items.value.filter((i) => i.id !== item.id)
    uni.showToast({ title: '已取消收藏', icon: 'none' })
  } catch (e) {
    showError(e instanceof Error ? e.message : '操作失败')
  }
}
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="list-title">我的收藏</view>
      <view class="muted">共 {{ items.length }} 款心仪穿戴甲</view>
    </view>

    <view v-if="loading" class="card"><view class="empty">加载中...</view></view>
    <view v-else-if="items.length === 0" class="card"><view class="empty">暂无收藏款式，去展厅看看吧</view></view>

    <view v-for="item in items" :key="item.id" class="card row" style="gap: 16rpx;" @tap="openDetail(item)">
      <image
        :src="item.coverUrl || 'https://images.unsplash.com/photo-1604654894610-df63bc536371?w=300&auto=format&fit=crop&q=80'"
        mode="aspectFill"
        class="thumb"
      />
      <view style="flex: 1; min-width: 0;">
        <view style="font-weight: 600;">{{ item.title }}</view>
        <view class="muted" style="font-size: 22rpx; margin: 6rpx 0;">{{ item.subtitle }}</view>
        <view style="color: #2f7d32; font-weight: 700;">{{ formatCent(item.priceCent) }}</view>
      </view>
      <text class="muted" style="font-size: 22rpx;" @tap.stop="removeFav(item)">取消</text>
    </view>
  </view>
</template>

<style scoped>
.thumb {
  width: 128rpx;
  height: 128rpx;
  border-radius: 14rpx;
  background: #f2f4f2;
  flex-shrink: 0;
}
</style>
