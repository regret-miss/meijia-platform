<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { deleteAddress, listAddresses } from '@/api/address'
import type { MaskedAddress } from '@/types/consumer'
import { showError } from '@/utils/request'

const addresses = ref<MaskedAddress[]>([])
const loading = ref(false)
const selectMode = ref(false)

onLoad((query) => {
  selectMode.value = !!query && query.select === '1'
})

onShow(() => {
  load()
})

async function load() {
  loading.value = true
  try {
    addresses.value = (await listAddresses()) || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '地址加载失败')
  } finally {
    loading.value = false
  }
}

function onPick(item: MaskedAddress) {
  if (selectMode.value) {
    uni.setStorageSync('selected_address_id', item.id)
    uni.setStorageSync('selected_address_label', `${item.recipient} ${item.phone} ${item.region}`)
    uni.navigateBack()
    return
  }
  uni.navigateTo({ url: `/pages-sub/address/edit?id=${item.id}` })
}

function addAddress() {
  uni.navigateTo({ url: '/pages-sub/address/edit' })
}

function onDelete(item: MaskedAddress) {
  uni.showModal({
    title: '删除地址',
    content: `确定删除「${item.recipient}」的地址吗？`,
    success: async (res) => {
      if (!res.confirm) return
      try {
        await deleteAddress(item.id, item.version)
        uni.showToast({ title: '已删除', icon: 'success' })
        await load()
      } catch (e) {
        showError(e instanceof Error ? e.message : '删除失败')
      }
    }
  })
}
</script>

<template>
  <view class="page">
    <view v-if="selectMode" class="card">
      <view class="muted">点选地址用于本次下单</view>
    </view>

    <view v-if="loading" class="empty">加载中...</view>
    <view v-else-if="addresses.length === 0" class="empty">暂无收货地址，点击下方按钮新增</view>

    <view v-for="item in addresses" :key="item.id" class="card" @tap="onPick(item)">
      <view class="row" style="margin-bottom: 8rpx;">
        <view style="font-weight: 600;">{{ item.recipient }} {{ item.phone }}</view>
        <view v-if="item.isDefault" class="tag tag-info">默认</view>
      </view>
      <view class="muted">{{ item.region }}</view>
      <view class="row" style="margin-top: 16rpx;" v-if="!selectMode">
        <view class="tag" @tap.stop="onDelete(item)">删除</view>
        <view class="tag tag-info" @tap.stop="onPick(item)">编辑</view>
      </view>
    </view>

    <button class="btn btn-primary" @tap="addAddress">新增地址</button>
  </view>
</template>
