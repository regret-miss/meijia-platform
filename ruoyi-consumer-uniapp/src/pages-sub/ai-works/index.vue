<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import {
  listAiArtworks,
  listDesignSessions,
  type AiArtwork,
  type DesignSessionListItem
} from '@/api/design'
import { formatTime, statusTagClass, statusText } from '@/utils/format'
import { resolveMediaUrl, showError } from '@/utils/request'

const activeTab = ref<'artworks' | 'sessions'>('artworks')
const artworks = ref<AiArtwork[]>([])
const sessions = ref<DesignSessionListItem[]>([])
const loading = ref(false)

onShow(async () => {
  loading.value = true
  try {
    const [worksRes, sessionsRes] = await Promise.all([
      listAiArtworks().catch(() => []),
      listDesignSessions(30).catch(() => [])
    ])
    artworks.value = (worksRes || []).filter((w) => w.status === 'DONE' && !!w.resultImageUrl)
    sessions.value = sessionsRes || []
  } catch (e) {
    showError(e instanceof Error ? e.message : 'AI 作品加载失败')
  } finally {
    loading.value = false
  }
})

function previewArtwork(item: AiArtwork) {
  const current = resolveMediaUrl(item.resultImageUrl)
  if (!current) return
  const urls = artworks.value.map((w) => resolveMediaUrl(w.resultImageUrl)).filter(Boolean)
  uni.previewImage({ current, urls: urls.length ? urls : [current] })
}

function shareArtworkToForum(item: AiArtwork) {
  const title = encodeURIComponent(`AI 灵感设计 · ${(item.prompt || '定制穿戴甲').slice(0, 18)}`)
  const content = encodeURIComponent(
    `刚在 LUMI AI 灵感工坊生成的专属穿戴甲（${item.shape}）：${item.prompt || ''}，大家觉得显白吗？`
  )
  uni.navigateTo({ url: `/pages-sub/forum/publish?title=${title}&content=${content}` })
}

function openSession(item: DesignSessionListItem) {
  uni.navigateTo({ url: `/pages-sub/design/session?id=${item.id}` })
}

function goWorkshop() {
  uni.reLaunch({ url: '/pages/design/index' })
}

function goCreateSession() {
  uni.navigateTo({ url: '/pages-sub/design/session' })
}

function shareSessionToForum(item: DesignSessionListItem) {
  const title = encodeURIComponent(`AI 灵感设计：${(item.prompt || '定制穿戴甲').slice(0, 20)}`)
  const content = encodeURIComponent(`刚在 LUMI AI 灵感工坊生成了一款专属穿戴甲方案：${item.prompt || ''}，大家觉得显白吗？`)
  uni.navigateTo({ url: `/pages-sub/forum/publish?title=${title}&content=${content}` })
}
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="row">
        <view>
          <view class="list-title" style="margin-bottom: 4rpx;">我的 AI 美甲作品</view>
          <view class="muted">
            灵感画廊 {{ artworks.length }} 幅 · 高定会话 {{ sessions.length }} 个
          </view>
        </view>
        <button class="create-btn" @tap="goWorkshop">+ 去生图</button>
      </view>
      <view class="tab-bar">
        <view
          class="tab-item"
          :class="{ active: activeTab === 'artworks' }"
          @tap="activeTab = 'artworks'"
        >
          灵感实拍画廊 ({{ artworks.length }})
        </view>
        <view
          class="tab-item"
          :class="{ active: activeTab === 'sessions' }"
          @tap="activeTab = 'sessions'"
        >
          高定设计会话 ({{ sessions.length }})
        </view>
      </view>
    </view>

    <view v-if="loading" class="card"><view class="empty">加载中...</view></view>

    <!-- Tab 1: 灵感实拍画廊 -->
    <template v-else-if="activeTab === 'artworks'">
      <view v-if="artworks.length === 0" class="card">
        <view class="empty">还没有 AI 实拍作品，去灵感工坊生成一款 3:4 专属美甲吧</view>
      </view>
      <view v-else class="gallery-grid">
        <view v-for="item in artworks" :key="item.id" class="gallery-card">
          <image
            :src="resolveMediaUrl(item.resultImageUrl)"
            mode="aspectFill"
            class="gallery-img"
            @tap="previewArtwork(item)"
          />
          <view class="gallery-body">
            <view class="gallery-prompt">{{ item.prompt || '专属定制穿戴甲' }}</view>
            <view class="muted" style="font-size: 21rpx; margin-top: 6rpx;">{{ item.shape }}</view>
            <view class="row" style="margin-top: 12rpx; gap: 8rpx;">
              <button class="mini-btn" style="flex: 1;" @tap="shareArtworkToForum(item)">晒图</button>
              <button class="mini-btn primary" style="flex: 1;" @tap="previewArtwork(item)">看大图</button>
            </view>
          </view>
        </view>
      </view>
    </template>

    <!-- Tab 2: 合规高定会话 -->
    <template v-else>
      <view v-if="sessions.length === 0" class="card">
        <view class="empty">还没有高定设计会话</view>
        <button class="btn btn-ghost" @tap="goCreateSession">发起手部高定设计</button>
      </view>
      <view v-for="item in sessions" :key="item.id" class="card" @tap="openSession(item)">
        <view class="row">
          <view style="font-weight: 600; flex: 1; margin-right: 12rpx;">{{ item.prompt || '未命名 AI 方案' }}</view>
          <view :class="statusTagClass(item.taskStatus || item.status)">
            {{ statusText(item.taskStatus || item.status) }}
          </view>
        </view>
        <view class="muted" style="margin: 10rpx 0 16rpx; font-size: 22rpx;">更新于 {{ formatTime(item.updateTime) }}</view>
        <view class="row" style="justify-content: flex-end; gap: 16rpx;" @tap.stop>
          <button class="mini-btn" @tap="shareSessionToForum(item)">发到美甲墙晒图</button>
          <button class="mini-btn primary" @tap="openSession(item)">查看设计稿</button>
        </view>
      </view>
    </template>
  </view>
</template>

<style scoped>
.create-btn {
  margin: 0;
  background: #2f7d32;
  color: #ffffff;
  border-radius: 32rpx;
  font-size: 24rpx;
  height: 60rpx;
  line-height: 60rpx;
  padding: 0 24rpx;
}
.tab-bar {
  display: flex;
  margin-top: 20rpx;
  background: #f5f6f7;
  border-radius: 32rpx;
  padding: 6rpx;
}
.tab-item {
  flex: 1;
  text-align: center;
  font-size: 24rpx;
  color: #666666;
  padding: 12rpx 0;
  border-radius: 28rpx;
}
.tab-item.active {
  background: #ffffff;
  color: #2f7d32;
  font-weight: 600;
  box-shadow: 0 2rpx 6rpx rgba(0, 0, 0, 0.06);
}
.gallery-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 18rpx;
}
.gallery-card {
  background: #ffffff;
  border-radius: 16rpx;
  overflow: hidden;
  box-shadow: 0 2rpx 10rpx rgba(0, 0, 0, 0.05);
}
.gallery-img {
  width: 100%;
  height: 400rpx;
  display: block;
  background: #f2f3f5;
}
.gallery-body {
  padding: 14rpx;
}
.gallery-prompt {
  font-size: 24rpx;
  font-weight: 600;
  color: #222222;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.mini-btn {
  margin: 0;
  font-size: 22rpx;
  height: 54rpx;
  line-height: 54rpx;
  padding: 0 18rpx;
  border-radius: 27rpx;
  background: #f1f5f1;
  color: #3a4a3d;
}
.mini-btn.primary {
  background: #2f7d32;
  color: #ffffff;
}
</style>
