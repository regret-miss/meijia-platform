<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { currentProfile } from '@/api/hand'
import { createOrder, createQuote } from '@/api/trade'
import type { QuoteView } from '@/types/trade'
import { formatCent } from '@/utils/format'
import { readDesignVersionId, takePickedLine } from '@/utils/orderDraft'
import { showError } from '@/utils/request'

interface LineInput {
  skuId: string
  name: string
  quantity: string
}

const lines = ref<LineInput[]>([])
const quote = ref<QuoteView | null>(null)
const addressId = ref('')
const addressLabel = ref('')
const designVersionId = ref('')
const handProfileVersionId = ref('')
const quoting = ref(false)
const submitting = ref(false)

onLoad((query) => {
  // 设计会话会把确认稿带在 query 上；商品页直接下单时回退到本地草稿
  designVersionId.value = query && query.designVersionId ? String(query.designVersionId) : readDesignVersionId()
})

onShow(async () => {
  const picked = takePickedLine()
  if (picked) {
    lines.value.push({ skuId: picked.skuId, name: picked.name, quantity: String(picked.quantity) })
    quote.value = null
  }
  const storedId = uni.getStorageSync('selected_address_id')
  if (storedId) {
    addressId.value = String(storedId)
    const storedLabel = uni.getStorageSync('selected_address_label')
    addressLabel.value = storedLabel ? String(storedLabel) : ''
  }
  if (!handProfileVersionId.value) {
    try {
      const profile = await currentProfile()
      // 雪花 ID 以字符串透传，Number() 会丢精度导致后端查不到版本
      handProfileVersionId.value = profile.confirmedVersionId || profile.candidateVersionId || ''
    } catch {
      handProfileVersionId.value = ''
    }
  }
})

function removeLine(index: number) {
  lines.value.splice(index, 1)
  quote.value = null
}

function pickProduct() {
  uni.navigateTo({ url: '/pages/product/index?select=1' })
}

function pickAddress() {
  uni.navigateTo({ url: '/pages/address/index?select=1' })
}

function goDesign() {
  uni.navigateTo({ url: '/pages/design/index' })
}

async function onQuote() {
  if (quoting.value) return
  if (lines.value.length === 0) {
    uni.showToast({ title: '请先选择商品', icon: 'none' })
    return
  }
  const items = lines.value.map((line) => ({ skuId: line.skuId, quantity: Number(line.quantity) }))
  if (items.some((item) => !item.skuId || !item.quantity || item.quantity <= 0)) {
    uni.showToast({ title: '请填写有效的数量', icon: 'none' })
    return
  }
  quoting.value = true
  try {
    quote.value = await createQuote(items)
  } catch (e) {
    showError(e instanceof Error ? e.message : '报价失败')
  } finally {
    quoting.value = false
  }
}

async function onSubmit() {
  if (submitting.value) return
  if (!quote.value) {
    uni.showToast({ title: '请先生成报价', icon: 'none' })
    return
  }
  if (!addressId.value) {
    uni.showToast({ title: '请选择收货地址', icon: 'none' })
    return
  }
  if (!designVersionId.value) {
    uni.showToast({ title: '请先在 AI 设计中确认一个版本', icon: 'none' })
    return
  }
  if (!handProfileVersionId.value) {
    uni.showToast({ title: '缺少手部档案版本，请先完成建档', icon: 'none' })
    return
  }
  submitting.value = true
  try {
    const created = await createOrder({
      quoteId: quote.value.quoteId,
      designVersionId: designVersionId.value,
      handProfileVersionId: handProfileVersionId.value,
      addressId: addressId.value
    })
    uni.removeStorageSync('selected_address_id')
    uni.removeStorageSync('selected_address_label')
    uni.showToast({ title: created.replayed ? '订单已存在，已为你打开' : '下单成功', icon: 'none' })
    setTimeout(() => {
      uni.redirectTo({ url: `/pages-sub/order/detail?id=${created.view.order.id}` })
    }, 800)
  } catch (e) {
    showError(e instanceof Error ? e.message : '下单失败')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="list-title">商品明细</view>
      <view v-if="lines.length === 0" class="empty">还没有选择商品</view>
      <view v-for="(line, index) in lines" :key="index" class="cell">
        <view style="flex: 1; margin-right: 16rpx;">
          <view>{{ line.name || '已选规格' }}</view>
          <view class="muted">规格编号 {{ line.skuId }}</view>
        </view>
        <view class="row" style="align-items: center;">
          <input v-model="line.quantity" class="input" style="width: 140rpx;" type="number" maxlength="4" />
          <view class="tag tag-danger" style="margin-left: 16rpx;" @tap="removeLine(index)">删除</view>
        </view>
      </view>
      <button class="btn btn-ghost" style="margin-top: 20rpx;" @tap="pickProduct">+ 选择商品</button>
      <button class="btn btn-primary" :class="{ 'btn-disabled': quoting || lines.length === 0 }" @tap="onQuote">
        {{ quoting ? '报价中...' : '生成报价' }}
      </button>
    </view>

    <view v-if="quote" class="card">
      <view class="list-title">报价明细</view>
      <view v-for="lineItem in quote.lines" :key="String(lineItem.skuId)" class="cell">
        <text>{{ lineItem.name }} × {{ lineItem.quantity }}</text>
        <text>{{ formatCent(lineItem.amount) }}</text>
      </view>
      <view class="cell">
        <text class="muted">商品金额</text>
        <text>{{ formatCent(quote.itemAmount) }}</text>
      </view>
      <view class="cell">
        <text class="muted">手续费</text>
        <text>{{ formatCent(quote.feeAmount) }}</text>
      </view>
      <view class="cell">
        <text class="muted">运费</text>
        <text>{{ formatCent(quote.shippingAmount) }}</text>
      </view>
      <view class="cell">
        <text style="font-weight: 600;">合计</text>
        <text style="font-weight: 600;">{{ formatCent(quote.totalAmount) }}</text>
      </view>
    </view>

    <view class="card">
      <view class="list-title">收货地址</view>
      <view class="cell" @tap="pickAddress">
        <text>{{ addressLabel || '请选择收货地址' }}</text>
        <text class="muted">›</text>
      </view>
    </view>

    <view class="card">
      <view class="list-title">定制依据</view>
      <view class="cell">
        <text>设计版本</text>
        <text :class="{ muted: !designVersionId }">{{ designVersionId || '尚未确认设计稿' }}</text>
      </view>
      <view class="cell">
        <text>手部档案版本</text>
        <text :class="{ muted: !handProfileVersionId }">{{ handProfileVersionId || '尚未建档' }}</text>
      </view>
      <view class="muted">两项都来自你自己的档案，不能手动填写。</view>
      <button v-if="!designVersionId" class="btn btn-ghost" @tap="goDesign">去 AI 设计确认版本</button>
    </view>

    <button class="btn btn-primary" :class="{ 'btn-disabled': submitting }" @tap="onSubmit">
      {{ submitting ? '提交中...' : '提交订单' }}
    </button>
  </view>
</template>