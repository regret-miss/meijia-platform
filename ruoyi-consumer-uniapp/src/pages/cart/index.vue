<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import {
  checkAllCart,
  clearCart,
  getCart,
  removeCartItem,
  updateCartItem,
  type CartSummary
} from '@/api/cart'
import { formatCent } from '@/utils/format'
import { savePickedLine } from '@/utils/orderDraft'
import { showError } from '@/utils/request'

const summary = ref<CartSummary>({
  items: [],
  totalQty: 0,
  checkedQty: 0,
  checkedAmountCent: 0,
  allChecked: false
})
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    summary.value = await getCart()
  } catch (e) {
    showError(e instanceof Error ? e.message : '购物车加载失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void load()
})

async function toggleCheck(id: string, qty: number, checked: boolean) {
  try {
    summary.value = await updateCartItem(id, qty, !checked)
  } catch (e) {
    showError(e instanceof Error ? e.message : '更新失败')
  }
}

async function changeQty(id: string, nextQty: number, checked: boolean) {
  try {
    summary.value = nextQty <= 0 ? await removeCartItem(id) : await updateCartItem(id, nextQty, checked)
  } catch (e) {
    showError(e instanceof Error ? e.message : '更新数量失败')
  }
}

async function toggleAll() {
  try {
    summary.value = await checkAllCart(!summary.value.allChecked)
  } catch (e) {
    showError(e instanceof Error ? e.message : '操作失败')
  }
}

function onClear() {
  if (summary.value.items.length === 0) return
  uni.showModal({
    title: '清空购物车',
    content: '确定清空当前购物车所有穿戴甲吗？',
    success: async (res) => {
      if (!res.confirm) return
      try {
        summary.value = await clearCart()
        uni.showToast({ title: '已清空', icon: 'none' })
      } catch (e) {
        showError(e instanceof Error ? e.message : '清空失败')
      }
    }
  })
}

function openProduct(productId: string) {
  uni.navigateTo({ url: `/pages/product/detail?id=${productId}` })
}

function goShop() {
  uni.reLaunch({ url: '/pages/product/index' })
}

function checkout() {
  const picked = summary.value.items.filter((i) => i.checked)
  if (picked.length === 0) {
    uni.showToast({ title: '请先勾选要结算的款式', icon: 'none' })
    return
  }
  const first = picked[0]
  savePickedLine({
    skuId: String(first.skuId),
    name: `${first.productName} (${first.skuName})`,
    quantity: first.qty
  })
  uni.navigateTo({ url: '/pages-sub/order/create' })
}
</script>

<template>
  <view class="page" style="padding-bottom: 160rpx;">
    <view class="card row">
      <view>
        <view class="list-title" style="margin-bottom: 4rpx;">购物车</view>
        <view class="muted">共 {{ summary.totalQty }} 件穿戴甲</view>
      </view>
      <text v-if="summary.items.length > 0" class="muted" @tap="onClear">清空</text>
    </view>

    <view v-if="loading" class="card"><view class="empty">加载中...</view></view>

    <view v-else-if="summary.items.length === 0" class="card" style="text-align: center; padding: 60rpx 24rpx;">
      <view class="muted" style="margin-bottom: 24rpx;">购物车还是空的，去展厅挑一款心仪的穿戴甲吧</view>
      <button class="btn btn-primary" @tap="goShop">去逛穿戴甲展厅</button>
    </view>

    <view v-for="item in summary.items" :key="item.id" class="card cart-row">
      <view class="check-box" :class="{ checked: item.checked }" @tap="toggleCheck(item.id, item.qty, item.checked)">
        {{ item.checked ? '✓' : '' }}
      </view>
      <image
        :src="item.imageUrl || 'https://images.unsplash.com/photo-1604654894610-df63bc536371?w=300&auto=format&fit=crop&q=80'"
        mode="aspectFill"
        class="thumb"
        @tap="openProduct(item.productId)"
      />
      <view class="info">
        <view class="title" @tap="openProduct(item.productId)">{{ item.productName }}</view>
        <view class="muted" style="font-size: 24rpx; margin: 6rpx 0;">{{ item.skuName }}</view>
        <view class="row" style="margin-top: 12rpx;">
          <text class="price">{{ formatCent(item.priceCent) }}</text>
          <view class="stepper">
            <view class="step-btn" @tap="changeQty(item.id, item.qty - 1, item.checked)">-</view>
            <text class="step-num">{{ item.qty }}</text>
            <view class="step-btn" @tap="changeQty(item.id, item.qty + 1, item.checked)">+</view>
          </view>
        </view>
      </view>
    </view>

    <view v-if="summary.items.length > 0" class="footer-bar">
      <view class="row" style="gap: 12rpx;" @tap="toggleAll">
        <view class="check-box" :class="{ checked: summary.allChecked }">{{ summary.allChecked ? '✓' : '' }}</view>
        <text>全选</text>
      </view>
      <view class="row" style="gap: 20rpx;">
        <view>
          <text class="muted" style="font-size: 24rpx;">合计：</text>
          <text class="price">{{ formatCent(summary.checkedAmountCent) }}</text>
        </view>
        <button class="checkout-btn" @tap="checkout">去结算 ({{ summary.checkedQty }})</button>
      </view>
    </view>
  </view>
</template>

<style scoped>
.cart-row {
  display: flex;
  align-items: center;
  gap: 18rpx;
}
.check-box {
  width: 40rpx;
  height: 40rpx;
  border-radius: 20rpx;
  border: 2rpx solid #c8d3cb;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24rpx;
  color: #ffffff;
  flex-shrink: 0;
}
.check-box.checked {
  background: #3f9142;
  border-color: #3f9142;
}
.thumb {
  width: 140rpx;
  height: 140rpx;
  border-radius: 16rpx;
  background: #f2f4f2;
  flex-shrink: 0;
}
.info {
  flex: 1;
  min-width: 0;
}
.title {
  font-weight: 600;
  font-size: 28rpx;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.price {
  color: #2f7d32;
  font-weight: 700;
  font-size: 30rpx;
}
.stepper {
  display: flex;
  align-items: center;
  gap: 14rpx;
}
.step-btn {
  width: 44rpx;
  height: 44rpx;
  border-radius: 22rpx;
  background: #f1f5f1;
  text-align: center;
  line-height: 44rpx;
  font-weight: 600;
}
.step-num {
  min-width: 36rpx;
  text-align: center;
}
.footer-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  background: #ffffff;
  padding: 20rpx 28rpx;
  box-shadow: 0 -6rpx 24rpx rgba(0, 0, 0, 0.06);
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.checkout-btn {
  background: linear-gradient(135deg, #4fa328, #2f7d32);
  color: #ffffff;
  border-radius: 40rpx;
  padding: 0 32rpx;
  height: 76rpx;
  line-height: 76rpx;
  font-size: 28rpx;
  margin: 0;
}
</style>
