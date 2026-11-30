<script setup lang="ts">
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { currentProfile, fetchHandPhotoBase64 } from '@/api/hand'
import { ApiError } from '@/types/common'
import type { Finger, ProfileView } from '@/types/handprofile'
import { statusTagClass, statusText } from '@/utils/format'
import { showError } from '@/utils/request'

const profile = ref<ProfileView | null>(null)
const loading = ref(false)
const photoCache = ref<Record<string, string>>({})
const photoLoading = ref(false)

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

/**
 * 后端实际写入的档案状态只有 6 个：
 * DRAFT / SUBMITTED / AWAITING_CONFIRMATION / RETAKE_PHOTO / REMEASURE / CONFIRMED
 * （HandProfileService、HandProfileReviewService.calibrate、HandProfileQueries.draft）
 */
const statusHint = computed(() => {
  if (!profile.value) return ''
  switch (profile.value.status) {
    case 'DRAFT':
      return '档案草稿中：请补齐左右手照片并录入 10 指尺寸后提交校准'
    case 'SUBMITTED':
      return '已提交，等待门店技师或平台审核员完成人工校准'
    case 'AWAITING_CONFIRMATION':
      return '校准已通过，已生成待确认的尺寸版本，确认后即可用于 AI 设计与下单'
    case 'RETAKE_PHOTO':
      return '校准未通过：照片不满足要求，请按拍摄引导重新拍摄后再次提交'
    case 'REMEASURE':
      return '校准未通过：尺寸数据需要重新测量，请更正 10 指尺寸后再次提交'
    case 'CONFIRMED':
      return '档案已确认，可直接用于 AI 设计与下单'
    default:
      return `当前状态：${profile.value.status}`
  }
})

/** 按当前状态给出唯一的关键下一步，避免用户在补拍/重测/确认之间靠猜。 */
const primaryAction = computed<null | { label: string; run: () => void }>(() => {
  if (!profile.value) return null
  switch (profile.value.status) {
    case 'AWAITING_CONFIRMATION':
      return { label: '确认尺寸版本', run: goVersion }
    case 'RETAKE_PHOTO':
      return { label: '重新拍摄照片', run: goWizard }
    case 'REMEASURE':
      return { label: '重新录入测量', run: goWizard }
    case 'DRAFT':
      return { label: '继续完善建档', run: goWizard }
    default:
      return null
  }
})

async function load() {
  loading.value = true
  try {
    profile.value = await currentProfile()
    loadPhotos()
  } catch (e) {
    profile.value = null
    if (e instanceof ApiError && e.code !== 401) {
      // 无档案等业务错误：静默展示空态
    }
  } finally {
    loading.value = false
  }
}

async function loadPhotos() {
  const p = profile.value
  if (!p || !p.photos || p.photos.length === 0) return
  photoLoading.value = true
  await Promise.all(
    p.photos.map(async (photo) => {
      if (photoCache.value[photo.id]) return
      try {
        photoCache.value[photo.id] = await fetchHandPhotoBase64(photo.id)
      } catch {
        // 图片拉取失败留白
      }
    })
  )
  photoLoading.value = false
}

function fingerLabel(finger: Finger): string {
  return FINGER_TEXT[finger] || finger
}

function goWizard() {
  uni.navigateTo({ url: '/pages/hand-profile/wizard' })
}

function goVersion() {
  const candidate = profile.value && profile.value.candidateVersionId
  if (!candidate) {
    uni.showToast({ title: '暂无待确认版本', icon: 'none' })
    return
  }
  uni.navigateTo({ url: `/pages-sub/hand-profile/version?id=${candidate}` })
}

onShow(() => {
  load()
})
</script>

<template>
  <view class="page">
    <view v-if="loading" class="empty">加载中...</view>

    <view v-else-if="!profile" class="card">
      <view class="list-title">尚未建立手部档案</view>
      <view class="muted" style="margin-bottom: 20rpx;">建档后才能进行 AI 设计与下单</view>
      <button class="btn btn-primary" @tap="goWizard">开始建档</button>
    </view>

    <template v-else>
      <view class="card">
        <view class="row">
          <view class="list-title" style="margin-bottom: 0;">档案状态</view>
          <view :class="statusTagClass(profile.status)">{{ statusText(profile.status) || profile.status }}</view>
        </view>
        <view class="muted" style="margin-top: 12rpx;">{{ statusHint || `档案编号 ${profile.id} · 版本 ${profile.version}` }}</view>
      </view>

      <view class="card">
        <view class="list-title">手部照片</view>
        <view v-if="!profile.photos || profile.photos.length === 0" class="empty">暂无照片</view>
        <view v-else class="photo-row">
          <view v-for="photo in profile.photos" :key="photo.id" class="photo-item">
            <image v-if="photoCache[photo.id]" :src="photoCache[photo.id]" mode="aspectFill" class="photo-img" />
            <view v-else class="photo-img placeholder">{{ photoLoading ? '加载中' : '照片' }}</view>
            <view class="muted">{{ photo.side === 'LEFT' ? '左手' : '右手' }} · {{ photo.qualityHint }}</view>
          </view>
        </view>
      </view>

      <view class="card">
        <view class="list-title">测量数据</view>
        <view v-if="!profile.sizes || profile.sizes.length === 0" class="empty">暂无测量数据</view>
        <view v-for="size in profile.sizes || []" :key="size.finger" class="cell">
          <text>{{ fingerLabel(size.finger) }}</text>
          <text class="muted">宽 {{ size.widthMm }}mm · 长 {{ size.lengthMm }}mm</text>
        </view>
      </view>

      <view class="card">
        <view class="row">
          <view>
            <view style="font-weight: 600;">待确认版本</view>
            <view class="muted">{{ profile.candidateVersionId || '无' }}</view>
          </view>
          <view class="tag" :class="profile.candidateVersionId ? 'tag-info' : ''" @tap="goVersion">查看</view>
        </view>
        <view class="row" style="margin-top: 12rpx;">
          <view>
            <view style="font-weight: 600;">已确认版本</view>
            <view class="muted">{{ profile.confirmedVersionId || '无' }}</view>
          </view>
        </view>
      </view>

      <button v-if="primaryAction" class="btn btn-primary" @tap="primaryAction.run()">
        {{ primaryAction.label }}
      </button>
      <button class="btn" :class="primaryAction ? 'btn-ghost' : 'btn-primary'" @tap="goWizard">
        补拍照片 / 更新测量
      </button>
    </template>
  </view>
</template>

<style scoped>
.photo-row {
  display: flex;
  gap: 24rpx;
}
.photo-item {
  width: 200rpx;
}
.photo-img {
  width: 200rpx;
  height: 200rpx;
  border-radius: 12rpx;
  background: #f2f3f5;
  margin-bottom: 8rpx;
}
.placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  color: #bbbbbb;
  font-size: 24rpx;
}
</style>
