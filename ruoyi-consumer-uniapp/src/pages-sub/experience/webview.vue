<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { experienceViewerUrl } from '@/api/experience'

/** §11.7 B/C：微信使用 web-view；H5 直接进入 viewer，避免跨域 iframe 阻断摄像头。 */
const url = ref('')
const error = ref('')

function backToDesigns() {
  uni.navigateBack({
    fail: () => uni.redirectTo({ url: '/pages-sub/experience/index' })
  })
}

onLoad((query) => {
  const assetId = String((query as Record<string, string> | undefined)?.assetId || '').trim()
  const designId = (query as Record<string, string> | undefined)?.designId
  if (!assetId) {
    error.value = '没有找到要预览的款式，请返回重新选择。'
    return
  }
  if (designId !== undefined && (typeof designId !== 'string' || !/^[1-9]\d*$/.test(designId))) {
    error.value = '设计编号格式异常，请返回重新选择。'
    return
  }
  url.value = experienceViewerUrl(assetId, designId)
  if (!url.value) {
    error.value = '立体预览暂未开放，请稍后再试。'
    return
  }
  // #ifdef H5
  try {
    // 替换中转页，用户返回时不会再次触发跳转；保留 URL 中原有的资产和会话参数。
    window.location.replace(url.value)
  } catch {
    error.value = '暂时无法打开立体预览，请返回后重试。'
  }
  // #endif
})
</script>

<template>
  <view class="page">
    <!-- #ifdef MP-WEIXIN -->
    <web-view v-if="url && !error" :src="url" />
    <!-- #endif -->
    <view v-if="error" class="empty">
      <view class="title">暂时无法预览</view>
      <view class="message">{{ error }}</view>
      <button class="btn btn-primary" @tap="backToDesigns">返回选款</button>
    </view>
    <!-- #ifdef H5 -->
    <view v-else class="empty">
      <view class="title">正在打开立体预览</view>
      <view class="message">即将展示你选择的款式，可继续进入 AR 试戴。</view>
    </view>
    <!-- #endif -->
  </view>
</template>

<style scoped>
.page {
  min-height: 100vh;
}
.empty {
  max-width: 640rpx;
  margin: 0 auto;
  padding: 96rpx 40rpx;
  text-align: center;
}
.title {
  color: #302d28;
  font-size: 36rpx;
  font-weight: 600;
}
.message {
  margin: 24rpx 0 40rpx;
  color: #666666;
  font-size: 26rpx;
  line-height: 1.7;
}
</style>
