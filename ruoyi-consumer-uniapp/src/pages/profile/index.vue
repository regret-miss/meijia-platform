<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import LumiTabbar from '@/components/LumiTabbar.vue'
import { useAuthStore } from '@/stores/auth'
import { logout } from '@/api/auth'
import { unreadNotificationCount } from '@/api/notification'
import { getProfileExt, type ConsumerProfileExt } from '@/api/profile'

const auth = useAuthStore()
const unread = ref(0)
const profile = ref<ConsumerProfileExt | null>(null)

const quickCards = [
  { label: '我的收藏', url: '/pages-sub/favorites/index' },
  { label: '试戴历史', url: '/pages-sub/history/index' },
  { label: 'AI 作品', url: '/pages-sub/ai-works/index' },
  { label: '购物车', url: '/pages/cart/index' }
]

const menus: Array<{ label: string; url: string; badge?: boolean }> = [
  { label: '24h AI 智能客服（查单 / 款式 / 转人工）', url: '/pages-sub/chat/index' },
  { label: '编辑个人资料与甲型偏好', url: '/pages-sub/profile/edit' },
  { label: '我的订单', url: '/pages/order/index' },
  { label: '消息通知', url: '/pages/notification/index', badge: true },
  { label: '手部建档', url: '/pages/hand-profile/index' },
  { label: '3D/AR 体验', url: '/pages-sub/experience/index' },
  { label: '售后记录', url: '/pages/aftersale/index' },
  { label: '收货地址', url: '/pages/address/index' },
  { label: '隐私与数据', url: '/pages/privacy/index' },
  { label: '协议确认', url: '/pages/agreements/index' },
  { label: '账号绑定', url: '/pages-sub/identity/index' },
  { label: '账号合并', url: '/pages-sub/merge/index' }
]

async function loadData() {
  if (!auth.isLoggedIn) return
  try {
    const [u, p] = await Promise.all([
      unreadNotificationCount().catch(() => 0),
      getProfileExt().catch(() => null)
    ])
    unread.value = u
    profile.value = p
  } catch {
    unread.value = 0
  }
}

onShow(() => {
  void loadData()
})

function go(url: string) {
  uni.navigateTo({ url, fail: () => uni.reLaunch({ url }) })
}

function goLogin() {
  uni.reLaunch({ url: '/pages/login/index' })
}

function onLogout() {
  uni.showModal({
    title: '提示',
    content: '确定退出登录吗？',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await logout()
      } catch {
        // 后端登出失败也清理本地
      }
      auth.clear()
      uni.reLaunch({ url: '/pages/login/index' })
    }
  })
}
</script>

<template>
  <view class="page">
    <view v-if="!auth.isLoggedIn" class="card">
      <view class="list-title">未登录</view>
      <view class="muted" style="margin-bottom: 20rpx;">登录后体验完整定制、收藏、购物车与美甲墙互动功能</view>
      <button class="btn btn-primary" @tap="goLogin">去登录</button>
    </view>

    <template v-else>
      <view class="card profile-hero" @tap="go('/pages-sub/profile/edit')">
        <image
          :src="(profile && profile.avatarUrl) || 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=200&auto=format&fit=crop&q=80'"
          mode="aspectFill"
          class="avatar"
        />
        <view style="flex: 1;">
          <view style="font-size: 34rpx; font-weight: 700;">{{ (profile && profile.nickname) || auth.displayName }}</view>
          <view class="muted" style="font-size: 22rpx; margin-top: 4rpx;">
            {{ profile ? `${profile.skinTone} · ${profile.preferredShape} · ${profile.nailSize.split(' ')[0]}` : `ID：${auth.consumer?.consumerId || '-'}` }}
          </view>
          <view v-if="profile && profile.bio" class="muted" style="font-size: 22rpx; margin-top: 6rpx;">{{ profile.bio }}</view>
        </view>
        <text class="muted">编辑 ›</text>
      </view>

      <view class="card quick-grid">
        <view v-for="q in quickCards" :key="q.url" class="quick-item" @tap="go(q.url)">
          <text class="quick-label">{{ q.label }}</text>
        </view>
      </view>

      <view class="card">
        <view
          v-for="menu in menus"
          :key="menu.url"
          class="cell"
          @tap="go(menu.url)"
        >
          <text>{{ menu.label }}</text>
          <view class="row" style="gap: 12rpx;">
            <view v-if="menu.badge && unread > 0" class="tag tag-danger">{{ unread }}</view>
            <text class="muted">›</text>
          </view>
        </view>
      </view>

      <button class="btn btn-ghost" @tap="onLogout">退出登录</button>
    </template>

    <LumiTabbar active="profile" />
  </view>
</template>

<style scoped>
.profile-hero {
  display: flex;
  align-items: center;
  gap: 20rpx;
  background: linear-gradient(135deg, #eaf6e6, #ffffff);
}
.avatar {
  width: 112rpx;
  height: 112rpx;
  border-radius: 56rpx;
  background: #eee;
  flex-shrink: 0;
}
.quick-grid {
  display: flex;
  justify-content: space-around;
  padding: 20rpx 12rpx;
}
.quick-item {
  padding: 12rpx 20rpx;
  border-radius: 20rpx;
  background: #f4f8f3;
}
.quick-label {
  font-size: 24rpx;
  font-weight: 600;
  color: #2f7d32;
}
</style>
