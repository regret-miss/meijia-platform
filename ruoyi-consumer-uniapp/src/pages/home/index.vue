<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import LumiTabbar from '@/components/LumiTabbar.vue'
import { cultureCatalog, cultureImageUrl } from '@/api/culture'
import { listPosts, type CommunityPost } from '@/api/community'
import type { PublicCard } from '@/types/culture'
import { showError } from '@/utils/request'

const cards = ref<PublicCard[]>([])
const posts = ref<CommunityPost[]>([])
const loading = ref(false)

const navs = [
  { label: '穿戴甲展厅', url: '/pages/product/index', desc: '选购与加购' },
  { label: '购物车', url: '/pages/cart/index', desc: '勾选结算' },
  { label: 'AI 灵感工坊', url: '/pages/design/index', desc: '非遗定制设计' },
  { label: '美甲墙社区', url: '/pages/forum/index', desc: '实拍与找搭子' },
  { label: '手部建档', url: '/pages/hand-profile/index', desc: 'AI 测量建档' },
  { label: '3D/AR 试戴', url: '/pages-sub/experience/index', desc: '沉浸预览' },
  { label: '我的订单', url: '/pages/order/index', desc: '制作与物流' },
  { label: '24h AI 客服', url: '/pages-sub/chat/index', desc: '秒查订单/咨询' },
  { label: '消息通知', url: '/pages/notification/index', desc: '状态提醒' }
]

async function loadData() {
  loading.value = true
  try {
    const [culturePage, communityPosts] = await Promise.all([
      cultureCatalog(0).catch(() => ({ items: [] as PublicCard[] })),
      listPosts('all', 4).catch(() => [] as CommunityPost[])
    ])
    cards.value = (culturePage && culturePage.items) || []
    posts.value = communityPosts || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '首页数据加载失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void loadData()
})

function go(url: string) {
  uni.navigateTo({ url, fail: () => uni.reLaunch({ url }) })
}
</script>

<template>
  <view class="page">
    <view class="hero-banner">
      <view class="brand-tag">LUMI NAIL · 湖湘非遗指尖美学</view>
      <view class="hero-title">手工定制穿戴甲 & AI 灵感工坊</view>
      <view class="hero-sub">选非遗元素 → 手部建档 → AI 设计 → 3D 试戴 → 专属定制</view>
      <view class="hero-actions">
        <button class="hero-btn primary" @tap="go('/pages/design/index')">立即 AI 设计</button>
        <button class="hero-btn ghost" @tap="go('/pages/product/index')">逛穿戴甲展厅</button>
      </view>
    </view>

    <!-- 24h AI 客服悬浮球 -->
    <view class="fab-support" @tap="go('/pages-sub/chat/index')">
      <view class="fab-badge">24h</view>
      <text class="fab-text">AI客服</text>
    </view>

    <view class="card">
      <view class="list-title">快捷服务</view>
      <view class="nav-grid">
        <view v-for="item in navs" :key="item.url" class="nav-item" @tap="go(item.url)">
          <view class="nav-label">{{ item.label }}</view>
          <view class="muted" style="font-size: 22rpx;">{{ item.desc }}</view>
        </view>
      </view>
    </view>

    <view v-if="posts.length > 0" class="card">
      <view class="row" style="margin-bottom: 14rpx;">
        <view class="list-title" style="margin-bottom: 0;">美甲墙热议</view>
        <text class="muted" style="font-size: 24rpx;" @tap="go('/pages/forum/index')">全部 ›</text>
      </view>
      <view
        v-for="post in posts"
        :key="post.id"
        class="cell"
        style="align-items: flex-start; gap: 16rpx;"
        @tap="go(`/pages-sub/forum/detail?id=${post.id}`)"
      >
        <image
          v-if="post.images && post.images[0]"
          :src="post.images[0]"
          mode="aspectFill"
          class="card-img"
        />
        <view style="flex: 1;">
          <view style="font-weight: 600; font-size: 26rpx;">{{ post.title }}</view>
          <view class="muted" style="font-size: 22rpx; margin-top: 6rpx;">
            {{ post.authorName }} · {{ post.topicTag }} · ♡ {{ post.likeCount }}
          </view>
        </view>
      </view>
    </view>

    <view class="card">
      <view class="list-title">非遗文化元素目录</view>
      <view v-if="loading" class="empty">加载中...</view>
      <view v-else-if="cards.length === 0" class="empty">暂无公开文化内容</view>
      <view v-for="card in cards" :key="card.id" class="cell" style="align-items: flex-start;">
        <image :src="cultureImageUrl(card.id)" mode="aspectFill" class="card-img" />
        <view style="flex: 1;">
          <view style="font-weight: 600;">{{ card.name }}</view>
          <view class="muted">{{ card.description }}</view>
          <view v-if="card.story" class="muted" style="margin-top: 8rpx;">{{ card.story.body }}</view>
        </view>
      </view>
    </view>

    <LumiTabbar active="home" />
  </view>
</template>

<style scoped>
.hero-banner {
  background: linear-gradient(135deg, #e5f5e0, #f4faf1);
  border-radius: 24rpx;
  padding: 32rpx 28rpx;
  margin-bottom: 20rpx;
}
.brand-tag {
  display: inline-block;
  font-size: 20rpx;
  color: #2f7d32;
  background: rgba(47, 125, 50, 0.12);
  padding: 6rpx 16rpx;
  border-radius: 20rpx;
  margin-bottom: 12rpx;
}
.hero-title {
  font-size: 38rpx;
  font-weight: 700;
  color: #1c3520;
}
.hero-sub {
  font-size: 24rpx;
  color: #556c59;
  margin-top: 8rpx;
}
.hero-actions {
  display: flex;
  gap: 16rpx;
  margin-top: 24rpx;
}
.hero-btn {
  flex: 1;
  margin: 0;
  border-radius: 36rpx;
  height: 72rpx;
  line-height: 72rpx;
  font-size: 26rpx;
}
.hero-btn.primary {
  background: linear-gradient(135deg, #4fa328, #2f7d32);
  color: #ffffff;
}
.hero-btn.ghost {
  background: #ffffff;
  color: #2f7d32;
}
.nav-grid {
  display: flex;
  flex-wrap: wrap;
}
.nav-item {
  width: 50%;
  padding: 16rpx 0;
  box-sizing: border-box;
}
.nav-label {
  font-weight: 600;
  margin-bottom: 4rpx;
}
.card-img {
  width: 120rpx;
  height: 120rpx;
  border-radius: 12rpx;
  margin-right: 16rpx;
  background: #f2f3f5;
  flex-shrink: 0;
}
.fab-support {
  position: fixed;
  right: 28rpx;
  bottom: 168rpx;
  width: 104rpx;
  height: 104rpx;
  border-radius: 52rpx;
  background: linear-gradient(135deg, #4fa328, #2f7d32);
  color: #ffffff;
  box-shadow: 0 10rpx 28rpx rgba(47, 125, 50, 0.35);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  z-index: 90;
}
.fab-badge {
  font-size: 18rpx;
  background: rgba(255, 255, 255, 0.22);
  padding: 2rpx 10rpx;
  border-radius: 12rpx;
  line-height: 1.2;
}
.fab-text {
  font-size: 22rpx;
  font-weight: 700;
  margin-top: 2rpx;
}
</style>
