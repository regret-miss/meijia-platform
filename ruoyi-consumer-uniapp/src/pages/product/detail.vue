<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getProduct } from '@/api/catalog'
import { addToCart } from '@/api/cart'
import { checkFavorite, toggleFavorite } from '@/api/favorite'
import { recordHistory } from '@/api/history'
import type { ProductDetail, SkuCard, SnowflakeId } from '@/types/catalog'
import { formatCent } from '@/utils/format'
import { savePickedLine } from '@/utils/orderDraft'
import { showError } from '@/utils/request'

const detail = ref<ProductDetail | null>(null)
const loading = ref(false)
const selectMode = ref(false)
const skuIndex = ref(-1)
const quantity = ref('1')
const isFavored = ref(false)
let productId: SnowflakeId = ''

onLoad((query) => {
  selectMode.value = !!(query && query.select === '1')
  productId = query && query.id ? query.id : ''
  if (!productId) {
    showError('缺少商品编号')
    return
  }
  void load()
})

async function load() {
  loading.value = true
  try {
    const view = await getProduct(productId)
    detail.value = view
    skuIndex.value = view.skus.length > 0 ? 0 : -1
    // 查询收藏状态 & 上报浏览历史
    checkFavorite(view.product.productId, 'PRODUCT')
      .then((r) => { isFavored.value = r.favored })
      .catch(() => {})
    recordHistory({
      historyType: 'VIEW',
      productId: view.product.productId,
      title: view.product.name,
      priceCent: view.product.minPriceCent,
      shapeLabel: view.skus[0]?.name || ''
    }).catch(() => {})
  } catch (e) {
    showError(e instanceof Error ? e.message : '商品加载失败')
  } finally {
    loading.value = false
  }
}

const selectedSku = computed<SkuCard | null>(() => {
  const skus = detail.value ? detail.value.skus : []
  return skuIndex.value >= 0 && skuIndex.value < skus.length ? skus[skuIndex.value] : null
})

const quantityValue = computed(() => {
  const parsed = Number(quantity.value)
  return Number.isInteger(parsed) && parsed > 0 ? parsed : 0
})

function chooseSku(index: number, sku: SkuCard) {
  if (sku.stockQuantity <= 0) return
  skuIndex.value = index
}

async function onToggleFavorite() {
  if (!detail.value) return
  try {
    const res = await toggleFavorite({
      targetType: 'PRODUCT',
      targetId: detail.value.product.productId,
      title: detail.value.product.name,
      subtitle: detail.value.product.description,
      priceCent: detail.value.product.minPriceCent
    })
    isFavored.value = res.favored
    uni.showToast({ title: res.favored ? '已加入收藏' : '已取消收藏', icon: 'none' })
  } catch (e) {
    showError(e instanceof Error ? e.message : '收藏操作失败')
  }
}

async function onAddCart() {
  const sku = selectedSku.value
  if (!detail.value || !sku) {
    showError('请选择规格')
    return
  }
  if (quantityValue.value <= 0) {
    showError('请填写正确数量')
    return
  }
  try {
    await addToCart({
      productId: detail.value.product.productId,
      skuId: sku.skuId,
      qty: quantityValue.value
    })
    uni.showToast({ title: '已加入购物车', icon: 'success' })
  } catch (e) {
    showError(e instanceof Error ? e.message : '加购失败')
  }
}

function goCart() {
  uni.navigateTo({ url: '/pages/cart/index' })
}

function goSupport() {
  const name = detail.value ? encodeURIComponent(detail.value.product.name) : ''
  const price = selectedSku.value ? encodeURIComponent(formatCent(selectedSku.value.priceCent)) : ''
  uni.navigateTo({ url: `/pages-sub/chat/index?productName=${name}&productPrice=${price}` })
}

function confirm() {
  const sku = selectedSku.value
  if (!sku) {
    showError('请选择规格')
    return
  }
  if (sku.stockQuantity <= 0) {
    showError('该规格暂时无货')
    return
  }
  if (quantityValue.value <= 0) {
    showError('请填写正确的数量')
    return
  }
  if (quantityValue.value > sku.stockQuantity) {
    showError(`该规格仅剩 ${sku.stockQuantity} 件`)
    return
  }
  savePickedLine({ skuId: String(sku.skuId), name: sku.name, quantity: quantityValue.value })
  if (selectMode.value) {
    uni.navigateBack()
    return
  }
  uni.redirectTo({ url: '/pages-sub/order/create' })
}
</script>

<template>
  <view class="page">
    <view v-if="loading" class="card"><view class="empty">加载中...</view></view>

    <template v-else-if="detail">
      <view class="card">
        <view class="row" style="align-items: flex-start; gap: 16rpx;">
          <view style="flex: 1;">
            <view class="list-title">{{ detail.product.name }}</view>
            <view class="muted">{{ detail.product.description }}</view>
          </view>
          <view class="fav-btn" :class="{ active: isFavored }" @tap="onToggleFavorite">
            {{ isFavored ? '★ 已收藏' : '☆ 收藏' }}
          </view>
        </view>
      </view>

      <view class="card">
        <view class="list-title">选择规格</view>
        <view v-if="detail.skus.length === 0" class="empty">该商品暂无可售规格</view>
        <view
          v-for="(sku, index) in detail.skus"
          :key="String(sku.skuId)"
          class="cell"
          @tap="chooseSku(index, sku)"
        >
          <view>
            <view>{{ sku.name }}</view>
            <view class="muted">库存 {{ sku.stockQuantity }}</view>
          </view>
          <view class="row">
            <text>{{ formatCent(sku.priceCent) }}</text>
            <text v-if="skuIndex === index" class="tag tag-success" style="margin-left: 16rpx;">已选</text>
          </view>
        </view>
      </view>

      <view class="card">
        <view class="form-item">
          <text class="label">数量</text>
          <input v-model="quantity" class="input" type="number" maxlength="4" placeholder="请输入数量" />
        </view>
        <view class="muted">合计：{{ formatCent((selectedSku ? selectedSku.priceCent : 0) * quantityValue) }}</view>
      </view>

      <view class="action-row">
        <button v-if="!selectMode" class="btn btn-ghost" style="width: 150rpx;" @tap="goSupport">AI客服</button>
        <button v-if="!selectMode" class="btn btn-ghost" style="flex: 1;" @tap="onAddCart">加入购物车</button>
        <button v-if="!selectMode" class="btn btn-ghost" style="width: 150rpx;" @tap="goCart">购物车</button>
        <button class="btn btn-primary" style="flex: 1;" @tap="confirm">
          {{ selectMode ? '确定选择' : '立即下单' }}
        </button>
      </view>
    </template>
  </view>
</template>

<style scoped>
.fav-btn {
  padding: 8rpx 20rpx;
  border-radius: 28rpx;
  background: #f3f6f3;
  font-size: 24rpx;
  color: #556358;
  flex-shrink: 0;
}
.fav-btn.active {
  background: #fff3e0;
  color: #e65100;
}
.action-row {
  display: flex;
  gap: 14rpx;
  margin-top: 20rpx;
}
</style>
