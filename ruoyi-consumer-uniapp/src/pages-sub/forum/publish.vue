<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { createPost } from '@/api/community'
import { listProducts } from '@/api/catalog'
import type { ProductCard } from '@/types/catalog'
import { showError } from '@/utils/request'

const title = ref('')
const content = ref('')
const category = ref('daily')
const topicTag = ref('#穿戴甲日常')
const imageUrl = ref('https://images.unsplash.com/photo-1604654894610-df63bc536371?w=700&auto=format&fit=crop&q=80')
const products = ref<ProductCard[]>([])
const pickedProductIndex = ref(-1)
const submitting = ref(false)

const categories = [
  { key: 'daily', label: '美甲日常' },
  { key: 'match', label: '找搭子' },
  { key: 'qa', label: '问答' },
  { key: 'review', label: '测评吐槽' }
]

const presetImages = [
  'https://images.unsplash.com/photo-1604654894610-df63bc536371?w=700&auto=format&fit=crop&q=80',
  'https://images.unsplash.com/photo-1519014816548-bf5fe059798b?w=700&auto=format&fit=crop&q=80',
  'https://images.unsplash.com/photo-1632345031435-8727f6897d53?w=700&auto=format&fit=crop&q=80',
  'https://images.unsplash.com/photo-1522337360788-8b13dee7a37e?w=700&auto=format&fit=crop&q=80'
]

onLoad(async (query) => {
  if (query && query.title) title.value = decodeURIComponent(String(query.title))
  if (query && query.content) content.value = decodeURIComponent(String(query.content))
  try {
    const page = await listProducts('0')
    products.value = page.items || []
  } catch {
    // 未登录或拉取失败时不阻塞发帖表单
  }
})

async function submit() {
  if (!title.value.trim() || !content.value.trim()) {
    showError('请填写标题与正文')
    return
  }
  submitting.value = true
  try {
    const prod = pickedProductIndex.value >= 0 ? products.value[pickedProductIndex.value] : null
    await createPost({
      title: title.value.trim(),
      content: content.value.trim(),
      category: category.value,
      topicTag: topicTag.value.trim() || '#穿戴甲日常',
      images: imageUrl.value ? [imageUrl.value] : [],
      linkedProductId: prod ? Number(prod.productId) : undefined,
      linkedProductName: prod ? prod.name : '',
      linkedProductPriceCent: prod ? prod.minPriceCent : 0,
      linkedProductThumb: imageUrl.value
    })
    uni.showToast({ title: '发布成功', icon: 'success' })
    setTimeout(() => {
      uni.reLaunch({ url: '/pages/forum/index' })
    }, 600)
  } catch (e) {
    showError(e instanceof Error ? e.message : '请先登录后发布')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="list-title">发布美甲笔记</view>
      <view class="form-item">
        <text class="label">标题</text>
        <input v-model="title" class="input" maxlength="80" placeholder="例如：自然光下的显白猫眼实拍~" />
      </view>
      <view class="form-item">
        <text class="label">正文</text>
        <textarea v-model="content" class="textarea" maxlength="1000" placeholder="分享上手效果、甲型尺码或拼单需求..." />
      </view>
      <view class="form-item">
        <text class="label">话题标签</text>
        <input v-model="topicTag" class="input" maxlength="32" placeholder="#穿戴甲日常" />
      </view>

      <view class="form-item">
        <text class="label">频道分类</text>
        <view class="chip-row">
          <view
            v-for="c in categories"
            :key="c.key"
            class="chip"
            :class="{ active: category === c.key }"
            @tap="category = c.key"
          >
            {{ c.label }}
          </view>
        </view>
      </view>

      <view class="form-item">
        <text class="label">配图预览</text>
        <view class="img-grid">
          <image
            v-for="img in presetImages"
            :key="img"
            :src="img"
            mode="aspectFill"
            class="pick-img"
            :class="{ active: imageUrl === img }"
            @tap="imageUrl = img"
          />
        </view>
      </view>

      <view v-if="products.length > 0" class="form-item">
        <text class="label">关联同款商品（可选）</text>
        <view class="chip-row">
          <view
            v-for="(p, idx) in products"
            :key="String(p.productId)"
            class="chip"
            :class="{ active: pickedProductIndex === idx }"
            @tap="pickedProductIndex = pickedProductIndex === idx ? -1 : idx"
          >
            {{ p.name }}
          </view>
        </view>
      </view>

      <button class="btn btn-primary" :disabled="submitting" @tap="submit">
        {{ submitting ? '发布中...' : '发布到美甲墙' }}
      </button>
    </view>
  </view>
</template>

<style scoped>
.textarea {
  width: 100%;
  min-height: 180rpx;
  background: #f5f7f5;
  border-radius: 12rpx;
  padding: 16rpx;
  box-sizing: border-box;
  font-size: 26rpx;
}
.chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
  margin-top: 8rpx;
}
.chip {
  padding: 10rpx 22rpx;
  border-radius: 28rpx;
  background: #f2f5f2;
  font-size: 24rpx;
  color: #4f5e53;
}
.chip.active {
  background: #2f7d32;
  color: #ffffff;
}
.img-grid {
  display: flex;
  gap: 12rpx;
  margin-top: 8rpx;
}
.pick-img {
  width: 140rpx;
  height: 140rpx;
  border-radius: 12rpx;
  border: 4rpx solid transparent;
}
.pick-img.active {
  border-color: #2f7d32;
}
</style>
