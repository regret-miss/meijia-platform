<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import {
  createProfile,
  currentProfile,
  submitMeasurement,
  submitProfile,
  uploadHandPhoto
} from '@/api/hand'
import type { Finger, MeasurementSource, ProfileView } from '@/types/handprofile'
import { showError } from '@/utils/request'

interface MeasureRow {
  finger: Finger
  label: string
  widthMm: string
  lengthMm: string
}

const FINGER_DEFS: Array<{ finger: Finger; label: string }> = [
  { finger: 'LEFT_THUMB', label: '左拇指' },
  { finger: 'LEFT_INDEX', label: '左食指' },
  { finger: 'LEFT_MIDDLE', label: '左中指' },
  { finger: 'LEFT_RING', label: '左无名指' },
  { finger: 'LEFT_LITTLE', label: '左小指' },
  { finger: 'RIGHT_THUMB', label: '右拇指' },
  { finger: 'RIGHT_INDEX', label: '右食指' },
  { finger: 'RIGHT_MIDDLE', label: '右中指' },
  { finger: 'RIGHT_RING', label: '右无名指' },
  { finger: 'RIGHT_LITTLE', label: '右小指' }
]

const SOURCES: Array<{ key: MeasurementSource; label: string }> = [
  { key: 'KIT', label: '家用测量 kit' },
  { key: 'STORE', label: '门店测量' }
]

const profile = ref<ProfileView | null>(null)
const loading = ref(true)
const busy = ref(false)
const step = ref<'photo-left' | 'photo-right' | 'measure' | 'submit' | 'done'>('photo-left')
const sourceIndex = ref(0)
const rows = ref<MeasureRow[]>(FINGER_DEFS.map((def) => ({ ...def, widthMm: '', lengthMm: '' })))

const stepTitle = computed(() => {
  switch (step.value) {
    case 'photo-left':
      return '第 1 步 · 上传左手照片'
    case 'photo-right':
      return '第 2 步 · 上传右手照片'
    case 'measure':
      return '第 3 步 · 逐指录入测量'
    case 'submit':
      return '第 4 步 · 提交档案'
    default:
      return '建档完成'
  }
})

const measuresValid = computed(() =>
  rows.value.every((row) => {
    const w = Number(row.widthMm)
    const l = Number(row.lengthMm)
    return w > 0 && l > 0
  })
)

onLoad(async () => {
  try {
    try {
      profile.value = await currentProfile()
    } catch {
      profile.value = await createProfile()
    }
    if (profile.value.photos) {
      const hasLeft = profile.value.photos.some((p) => p.side === 'LEFT')
      const hasRight = profile.value.photos.some((p) => p.side === 'RIGHT')
      if (!hasLeft) step.value = 'photo-left'
      else if (!hasRight) step.value = 'photo-right'
      else if (profile.value.measurementId) step.value = 'submit'
      else step.value = 'measure'
    }
  } catch (e) {
    showError(e instanceof Error ? e.message : '档案初始化失败')
  } finally {
    loading.value = false
  }
})

function chooseAndUpload(side: 'LEFT' | 'RIGHT') {
  if (busy.value || !profile.value) return
  uni.chooseImage({
    count: 1,
    sizeType: ['compressed'],
    success: async (res) => {
      const filePath = res.tempFilePaths && res.tempFilePaths[0]
      if (!filePath || !profile.value) return
      busy.value = true
      try {
        const updated = await uploadHandPhoto(profile.value.id, side, profile.value.version, filePath)
        profile.value = updated
        step.value = side === 'LEFT' ? 'photo-right' : 'measure'
        uni.showToast({ title: '照片已上传', icon: 'success' })
      } catch (e) {
        showError(e instanceof Error ? e.message : '照片上传失败')
      } finally {
        busy.value = false
      }
    },
    fail: () => {
      // 用户取消选择
    }
  })
}

async function onSubmitMeasure() {
  if (busy.value || !profile.value) return
  if (!measuresValid.value) {
    uni.showToast({ title: '请完整填写 10 指测量数据', icon: 'none' })
    return
  }
  busy.value = true
  try {
    const sizes = rows.value.map((row) => ({
      finger: row.finger,
      widthMm: Number(row.widthMm),
      lengthMm: Number(row.lengthMm)
    }))
    const updated = await submitMeasurement(profile.value.id, {
      version: profile.value.version,
      source: SOURCES[sourceIndex.value].key,
      sizes
    })
    profile.value = updated
    step.value = 'submit'
  } catch (e) {
    showError(e instanceof Error ? e.message : '测量提交失败')
  } finally {
    busy.value = false
  }
}

async function onSubmitProfile() {
  if (busy.value || !profile.value) return
  busy.value = true
  try {
    const updated = await submitProfile(profile.value.id, profile.value.version)
    profile.value = updated
    step.value = 'done'
  } catch (e) {
    showError(e instanceof Error ? e.message : '档案提交失败')
  } finally {
    busy.value = false
  }
}

function goVersion() {
  const candidate = profile.value && profile.value.candidateVersionId
  if (!candidate) {
    uni.showToast({ title: '版本生成中，请稍后再试', icon: 'none' })
    return
  }
  uni.redirectTo({ url: `/pages-sub/hand-profile/version?id=${candidate}` })
}

function goBack() {
  uni.redirectTo({ url: '/pages/hand-profile/index' })
}
</script>

<template>
  <view class="page">
    <view v-if="loading" class="empty">初始化档案中...</view>
    <view v-else-if="!profile" class="empty">档案创建失败，请返回重试</view>

    <template v-else>
      <view class="card">
        <view class="row">
          <view class="list-title" style="margin-bottom: 0;">{{ stepTitle }}</view>
          <view class="tag">档案版本 {{ profile.version }}</view>
        </view>
      </view>

      <!-- 左手照片 -->
      <view v-if="step === 'photo-left'" class="card">
        <view class="muted" style="margin-bottom: 16rpx;">请在自然光下平摊左手拍摄，避免阴影遮挡</view>
        <button class="btn btn-primary" :class="{ 'btn-disabled': busy }" @tap="chooseAndUpload('LEFT')">
          {{ busy ? '上传中...' : '选择照片并上传左手' }}
        </button>
      </view>

      <!-- 右手照片 -->
      <view v-else-if="step === 'photo-right'" class="card">
        <view class="muted" style="margin-bottom: 16rpx;">左手照片已就绪，请以同样方式拍摄右手</view>
        <button class="btn btn-primary" :class="{ 'btn-disabled': busy }" @tap="chooseAndUpload('RIGHT')">
          {{ busy ? '上传中...' : '选择照片并上传右手' }}
        </button>
      </view>

      <!-- 测量录入 -->
      <view v-else-if="step === 'measure'" class="card">
        <view class="form-item">
          <text class="label">测量来源</text>
          <picker mode="selector" :range="SOURCES.map((s) => s.label)" :value="sourceIndex" @change="(e: any) => (sourceIndex = Number(e.detail.value))">
            <view class="input">{{ SOURCES[sourceIndex].label }}</view>
          </picker>
        </view>
        <view v-for="row in rows" :key="row.finger" class="cell">
          <text style="width: 140rpx;">{{ row.label }}</text>
          <view class="row" style="flex: 1; gap: 12rpx;">
            <input v-model="row.widthMm" class="input" type="digit" placeholder="宽 mm" />
            <input v-model="row.lengthMm" class="input" type="digit" placeholder="长 mm" />
          </view>
        </view>
        <button class="btn btn-primary" :class="{ 'btn-disabled': busy || !measuresValid }" @tap="onSubmitMeasure">
          {{ busy ? '提交中...' : '保存测量数据' }}
        </button>
      </view>

      <!-- 提交档案 -->
      <view v-else-if="step === 'submit'" class="card">
        <view class="muted" style="margin-bottom: 16rpx;">
          照片与测量已就绪，提交后将生成待确认的档案版本。
        </view>
        <button class="btn btn-primary" :class="{ 'btn-disabled': busy }" @tap="onSubmitProfile">
          {{ busy ? '提交中...' : '提交生成版本' }}
        </button>
      </view>

      <!-- 完成 -->
      <view v-else class="card">
        <view class="list-title">档案已提交</view>
        <view class="muted" style="margin-bottom: 16rpx;">
          待确认版本：{{ profile.candidateVersionId || '生成中，请稍后在本页查看' }}
        </view>
        <button class="btn btn-primary" @tap="goVersion">前往版本确认</button>
        <button class="btn btn-ghost" @tap="goBack">返回档案首页</button>
      </view>
    </template>
  </view>
</template>
