<script setup lang="ts">
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { markNotificationsRead, listNotifications } from '@/api/notification'
import type { Notification } from '@/types/communication'
import { formatTime } from '@/utils/format'
import { showError } from '@/utils/request'

const notifications = ref<Notification[]>([])
const loading = ref(false)

const unreadList = computed(() => notifications.value.filter((n) => !n.readFlag))

async function load() {
  loading.value = true
  try {
    notifications.value = (await listNotifications(50)) || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '通知加载失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  load()
})

async function onTap(item: Notification) {
  if (!item.readFlag) {
    try {
      await markNotificationsRead([item.id])
      item.readFlag = 1
    } catch {
      // 标记失败不影响查看
    }
  }
  if (item.bizType === 'ORDER' && item.bizId) {
    uni.navigateTo({ url: `/pages-sub/order/detail?id=${item.bizId}` })
  }
}

async function markAll() {
  if (unreadList.value.length === 0) return
  try {
    await markNotificationsRead(unreadList.value.map((n) => n.id))
    await load()
  } catch (e) {
    showError(e instanceof Error ? e.message : '操作失败')
  }
}
</script>

<template>
  <view class="page">
    <view class="row" style="margin-bottom: 24rpx;">
      <view class="list-title" style="margin-bottom: 0;">未读 {{ unreadList.length }} 条</view>
      <view class="tag" @tap="markAll">全部已读</view>
    </view>

    <view v-if="loading" class="empty">加载中...</view>
    <view v-else-if="notifications.length === 0" class="empty">暂无消息通知</view>

    <view v-for="item in notifications" :key="item.id" class="card" @tap="onTap(item)">
      <view class="row" style="margin-bottom: 8rpx;">
        <view style="font-weight: 600;">{{ item.title }}</view>
        <view v-if="!item.readFlag" class="tag tag-danger">未读</view>
      </view>
      <view class="muted" style="margin-bottom: 8rpx;">{{ item.body }}</view>
      <view class="muted">{{ formatTime(item.createTime) }}</view>
    </view>
  </view>
</template>
