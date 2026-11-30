<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad, onReachBottom, onShow } from '@dcloudio/uni-app'
import LumiTabbar from '@/components/LumiTabbar.vue'
import { listProducts } from '@/api/catalog'
import { getCart } from '@/api/cart'
import type { ProductCard, SnowflakeId } from '@/types/catalog'
import { formatCent } from '@/utils/format'
import { showError } from '@/utils/request'

const items = ref<ProductCard[]>([])
const loading = ref(false)
const nextAfterId = ref<string | null>(null)
const selectMode = ref(false)
const searchQuery = ref('')
const cartCount = ref(0)
let started = false

onLoad((query) => {
  selectMode.value = !!(query && query.select === '1')
})

onShow(() => {
  if (!started) {
    started = true
    void load(true)
  }
  void loadCartCount()
})

onReachBottom(() => {
  void load(false)
})

async function loadCartCount() {
  try {
    const c = await getCart()
    cartCount.value = c.totalQty
  } catch {
    cartCount.value = 0
  }
}

async function load(reset: boolean) {
  if (loading.value) return
  if (!reset && !nextAfterId.value) return
  loading.value = true
  try {
    const page = await listProducts(reset ? '0' : (nextAfterId.value as string))
    items.value = reset ? page.items : items.value.concat(page.items)
    nextAfterId.value = page.nextAfterId
  } catch (e) {
    showError(e instanceof Error ? e.message : '商品加载失败')
  } finally {
    loading.value = false
  }
}

const filteredItems = computed(() => {
  const q = searchQuery.value.trim().toLowerCase()
  if (!q) return items.value
  return items.value.filter(
    (p) => p.name.toLowerCase().includes(q) || (p.description || '').toLowerCase().includes(q)
  )
})

function priceText(item: ProductCard): string {
  if (item.minPriceCent === item.maxPriceCent) return formatCent(item.minPriceCent)
  return `${formatCent(item.minPriceCent)} ~ ${formatCent(item.maxPriceCent)}`
}

function open(productId: SnowflakeId) {
  const suffix = selectMode.value ? '&select=1' : ''
  uni.navigateTo({ url: `/pages/product/detail?id=${productId}${suffix}` })
}

function goCart() {
  uni.navigateTo({ url: '/pages/cart/index' })
}
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="row" style="margin-bottom: 14rpx;">
        <view>
          <view class="list-title" style="margin-bottom: 4rpx;">手工穿戴甲展厅</view>
          <view class="muted" style="font-size: 22rpx;">
            {{ selectMode ? '选择商品与规格后返回下单页' : '精选定制款式，支持加购、收藏与直接下单' }}
          </view>
        </view>
        <view v-if="!selectMode" class="cart-pill" @tap="goCart">
          购物车 {{ cartCount > 0 ? `(${cartCount})` : '' }}
        </view>
      </view>
      <input
        v-model="searchQuery"
        class="search-input"
        placeholder="搜索湘绣、苗银、猫眼等关键词..."
      />
    </view>

    <view v-if="filteredItems.length === 0 && !loading" class="card">
      <view class="empty">暂无匹配的商品</view>
    </view>

    <view v-for="item in filteredItems" :key="String(item.productId)" class="card" @tap="open(item.productId)">
      <view class="row">
        <text style="font-weight: 600; font-size: 30rpx;">{{ item.name }}</text>
        <text class="muted">{{ item.skuCount }} 个规格</text>
      </view>
      <view class="muted" style="margin-top: 8rpx;">{{ item.description }}</view>
      <view class="row" style="margin-top: 14rpx;">
        <text style="font-weight: 700; color: #2f7d32; font-size: 30rpx;">{{ priceText(item) }}</text>
        <text class="go-tag">选规格 / 加购 ›</text>
      </view>
    </view>

    <view v-if="loading" class="empty">加载中...</view>
    <view v-else-if="items.length > 0 && !nextAfterId" class="empty">没有更多了</view>

    <LumiTabbar v-if="!selectMode" active="product" />
  </view>
</template>

<style scoped>
.cart-pill {
  background: #eef6ec;
  color: #2f7d32;
  padding: 8rpx 20rpx;
  border-radius: 28rpx;
  font-size: 24rpx;
  font-weight: 600;
}
.search-input {
  background: #f4f7f4;
  border-radius: 32rpx;
  padding: 14rpx 24rpx;
  font-size: 26rpx;
}
.go-tag {
  font-size: 22rpx;
  color: #2f7d32;
}
</style>
