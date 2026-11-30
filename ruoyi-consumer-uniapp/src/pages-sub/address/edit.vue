<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { createAddress, getAddressDetail, updateAddress } from '@/api/address'
import type { AddressDetails } from '@/types/consumer'
import { showError } from '@/utils/request'

const editId = ref('')
const version = ref(0)
const isDefault = ref(false)
const saving = ref(false)
const loaded = ref(false)

const form = ref<AddressDetails>({
  recipient: '',
  phone: '',
  province: '',
  city: '',
  district: '',
  street: '',
  postalCode: ''
})

const formValid = () =>
  form.value.recipient.trim().length > 0 &&
  /^1[3-9][0-9]{9}$/.test(form.value.phone.trim()) &&
  form.value.province.trim().length > 0 &&
  form.value.city.trim().length > 0 &&
  form.value.district.trim().length > 0 &&
  form.value.street.trim().length > 0

onLoad(async (query) => {
  if (query && query.id) {
    editId.value = query.id
    try {
      const view = await getAddressDetail(query.id)
      form.value = { ...view.details }
      isDefault.value = view.isDefault
      version.value = view.version
    } catch (e) {
      showError(e instanceof Error ? e.message : '地址加载失败')
    }
  }
  loaded.value = true
})

async function onSave() {
  if (saving.value) return
  if (!formValid()) {
    uni.showToast({ title: '请完整填写收件人与省市 区/街道、手机号', icon: 'none' })
    return
  }
  saving.value = true
  try {
    const details: AddressDetails = {
      recipient: form.value.recipient.trim(),
      phone: form.value.phone.trim(),
      province: form.value.province.trim(),
      city: form.value.city.trim(),
      district: form.value.district.trim(),
      street: form.value.street.trim(),
      postalCode: form.value.postalCode.trim()
    }
    if (editId.value) {
      await updateAddress(editId.value, details, isDefault.value, version.value)
    } else {
      await createAddress(details, isDefault.value)
    }
    uni.showToast({ title: '已保存', icon: 'success' })
    setTimeout(() => uni.navigateBack(), 600)
  } catch (e) {
    showError(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

function toggleDefault() {
  isDefault.value = !isDefault.value
}
</script>

<template>
  <view class="page">
    <view v-if="!loaded" class="empty">加载中...</view>
    <template v-else>
      <view class="card">
        <view class="form-item">
          <text class="label">收件人</text>
          <input v-model="form.recipient" class="input" placeholder="请输入收件人姓名" />
        </view>
        <view class="form-item">
          <text class="label">手机号</text>
          <input v-model="form.phone" class="input" type="number" maxlength="11" placeholder="请输入手机号" />
        </view>
        <view class="form-item">
          <text class="label">省份</text>
          <input v-model="form.province" class="input" placeholder="如：湖南省" />
        </view>
        <view class="form-item">
          <text class="label">城市</text>
          <input v-model="form.city" class="input" placeholder="如：长沙市" />
        </view>
        <view class="form-item">
          <text class="label">区 / 县</text>
          <input v-model="form.district" class="input" placeholder="如：岳麓区" />
        </view>
        <view class="form-item">
          <text class="label">街道详细地址</text>
          <textarea v-model="form.street" class="textarea" placeholder="街道、门牌号等" />
        </view>
        <view class="form-item">
          <text class="label">邮政编码（选填）</text>
          <input v-model="form.postalCode" class="input" type="number" placeholder="如：410000" />
        </view>
        <view class="cell" @tap="toggleDefault">
          <text>设为默认地址</text>
          <text>{{ isDefault ? '✓' : '' }}</text>
        </view>
      </view>

      <button class="btn btn-primary" :class="{ 'btn-disabled': saving }" @tap="onSave">
        {{ saving ? '保存中...' : '保存地址' }}
      </button>
    </template>
  </view>
</template>
