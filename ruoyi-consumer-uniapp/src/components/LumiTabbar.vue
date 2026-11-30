<script setup lang="ts">
const props = defineProps<{
  active: 'home' | 'product' | 'design' | 'forum' | 'profile'
}>()

const tabs = [
  { key: 'home', label: '首页', icon: '✦', url: '/pages/home/index' },
  { key: 'product', label: '展厅', icon: '◈', url: '/pages/product/index' },
  { key: 'design', label: 'AI工坊', icon: '✧', url: '/pages/design/index', center: true },
  { key: 'forum', label: '美甲墙', icon: '✿', url: '/pages/forum/index' },
  { key: 'profile', label: '我的', icon: '☺', url: '/pages/profile/index' }
] as const

function go(url: string, key: string) {
  if (key === props.active) return
  uni.reLaunch({ url })
}
</script>

<template>
  <view class="tabbar-placeholder" />
  <view class="lumi-tabbar">
    <view
      v-for="tab in tabs"
      :key="tab.key"
      class="tab-item"
      :class="{ active: active === tab.key, center: 'center' in tab && tab.center }"
      @tap="go(tab.url, tab.key)"
    >
      <view class="tab-icon">{{ tab.icon }}</view>
      <text class="tab-label">{{ tab.label }}</text>
    </view>
  </view>
</template>

<style scoped>
.tabbar-placeholder {
  height: 130rpx;
}
.lumi-tabbar {
  position: fixed;
  left: 20rpx;
  right: 20rpx;
  bottom: 20rpx;
  height: 108rpx;
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(16px);
  border-radius: 54rpx;
  box-shadow: 0 12rpx 36rpx rgba(31, 45, 36, 0.12);
  display: flex;
  align-items: center;
  justify-content: space-around;
  padding: 0 12rpx;
  z-index: 99;
}
.tab-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  flex: 1;
  color: #7c8b82;
  font-size: 22rpx;
  gap: 4rpx;
}
.tab-item.active {
  color: #2f7d32;
  font-weight: 600;
}
.tab-icon {
  font-size: 34rpx;
  line-height: 1;
}
.tab-item.center .tab-icon {
  width: 68rpx;
  height: 68rpx;
  border-radius: 34rpx;
  background: linear-gradient(135deg, #4fa328, #2f7d32);
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-top: -26rpx;
  box-shadow: 0 8rpx 20rpx rgba(79, 163, 40, 0.35);
}
.tab-label {
  font-size: 20rpx;
}
</style>
