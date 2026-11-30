<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { confirmProfileVersion, getProfileVersion } from '@/api/hand'
import type { VersionView } from '@/types/handprofile'
import { showError } from '@/utils/request'

const versionId = ref('')
const view = ref<VersionView | null>(null)
const loading = ref(false)
const confirming = ref(false)

const FINGER_TEXT: Record<string, string> = {
  LEFT_THUMB: '左手拇指',
  LEFT_INDEX: '左手食指',
  LEFT_MIDDLE: '左手中指',
  LEFT_RING: '左手无名指',
  LEFT_LITTLE: '左手小指',
  RIGHT_THUMB: '右手拇指',
  RIGHT_INDEX: '右手食指',
  RIGHT_MIDDLE: '右手中指',
  RIGHT_RING: '右手无名指',
  RIGHT_LITTLE: '右手小指'
}

onLoad(async (query) => {
  if (!query || !query.id) {
    uni.showToast({ title: '缺少版本参数', icon: 'none' })
    return
  }
  versionId.value = query.id
  await load()
})

async function load() {
  loading.value = true
  try {
    view.value = await getProfileVersion(versionId.value)
  } catch (e) {
    showError(e instanceof Error ? e.message : '版本加载失败')
  } finally {
    loading.value = false
  }
}

async function onConfirm() {
  if (confirming.value || !view.value || view.value.confirmed) return
  confirming.value = true
  try {
    view.value = await confirmProfileVersion(versionId.value, view.value.revision)
    uni.showToast({ title: '版本已确认', icon: 'success' })
  } catch (e) {
    showError(e instanceof Error ? e.message : '确认失败')
  } finally {
    confirming.value = false
  }
}

function goBack() {
  uni.redirectTo({ url: '/pages/hand-profile/index' })
}
</script>

<template>
  <view class="page">
    <view v-if="loading" class="empty">加载中...</view>
    <view v-else-if="!view" class="empty">版本不存在或已失效</view>

    <template v-else>
      <view class="card">
        <view class="row">
          <view class="list-title" style="margin-bottom: 0;">版本 #{{ view.id }}</view>
          <view :class="view.confirmed ? 'tag tag-success' : 'tag tag-warn'">
            {{ view.confirmed ? '已确认' : '待确认' }}
          </view>
        </view>
        <view class="muted" style="margin-top: 12rpx;">修订号：{{ view.revision }} · 快照哈希：{{ view.snapshotHash.slice(0, 16) }}…</view>
      </view>

      <view class="card">
        <view class="list-title">快照 · 测量数据</view>
        <view v-if="!view.snapshot.sizes || view.snapshot.sizes.length === 0" class="empty">无测量数据</view>
        <view v-for="size in view.snapshot.sizes || []" :key="size.finger" class="cell">
          <text>{{ FINGER_TEXT[size.finger] || size.finger }}</text>
          <text class="muted">宽 {{ size.widthMm }}mm · 长 {{ size.lengthMm }}mm</text>
        </view>
        <view v-if="view.snapshot.source" class="cell">
          <text class="muted">测量来源</text>
          <text>{{ view.snapshot.source === 'KIT' ? '家用测量 kit' : '门店测量' }}</text>
        </view>
      </view>

      <button v-if="!view.confirmed" class="btn btn-primary" :class="{ 'btn-disabled': confirming }" @tap="onConfirm">
        {{ confirming ? '确认中...' : '确认该版本' }}
      </button>
      <button class="btn btn-ghost" @tap="goBack">返回档案</button>
    </template>
  </view>
</template>
