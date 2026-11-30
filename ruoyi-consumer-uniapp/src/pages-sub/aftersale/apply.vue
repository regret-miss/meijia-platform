<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getOrder } from '@/api/trade'
import { applyAfterSale, addAfterSaleEvidence, uploadEvidenceFile } from '@/api/aftersale'
import type { NailOrderItem } from '@/types/trade'
import { formatCent, yuanToCent } from '@/utils/format'
import { showError } from '@/utils/request'

const TYPES = [
  { key: 'REDO', label: '重做' },
  { key: 'PART_REFUND', label: '部分退款' },
  { key: 'FULL_REFUND', label: '全额退款' }
]

interface ItemRow {
  orderItemId: number
  name: string
  maxQuantity: number
  quantity: string
  amountYuan: string
  checked: boolean
}

const orderId = ref('')
const typeIndex = ref(0)
const reason = ref('')
const rows = ref<ItemRow[]>([])
const loading = ref(true)
const submitting = ref(false)
const evidencePath = ref('')
const uploadingEvidence = ref(false)

function chooseEvidence() {
  uni.chooseImage({
    count: 1,
    sizeType: ['compressed'],
    success: (res) => {
      const paths = res.tempFilePaths as string[] | undefined
      if (paths && paths.length > 0) evidencePath.value = paths[0]
    }
  })
}

const needItems = computed(() => TYPES[typeIndex.value].key === 'PART_REFUND')
const canSubmit = computed(() => reason.value.trim().length > 0 && (!needItems.value || rows.value.some((row) => row.checked)))

onLoad(async (query) => {
  if (!query || !query.orderId) {
    uni.showToast({ title: '缺少订单参数', icon: 'none' })
    loading.value = false
    return
  }
  orderId.value = query.orderId
  try {
    const view = await getOrder(orderId.value)
    rows.value = (view.items || []).map((item: NailOrderItem) => ({
      orderItemId: item.id,
      name: `${item.name}（${formatCent(item.unitAmount)} × ${item.quantity}）`,
      maxQuantity: item.quantity,
      quantity: String(item.quantity),
      amountYuan: (item.amount / 100).toFixed(2),
      checked: false
    }))
  } catch (e) {
    showError(e instanceof Error ? e.message : '订单明细加载失败')
  } finally {
    loading.value = false
  }
})

async function onSubmit() {
  if (submitting.value) return
  if (!reason.value.trim()) {
    uni.showToast({ title: '请填写售后原因', icon: 'none' })
    return
  }
  let items
  if (needItems.value) {
    const selected = rows.value.filter((row) => row.checked)
    if (selected.length === 0) {
      uni.showToast({ title: '请选择需要售后的明细', icon: 'none' })
      return
    }
    const invalid = selected.some((row) => {
      const quantity = Number(row.quantity)
      const amount = Number(row.amountYuan)
      return !quantity || quantity <= 0 || quantity > row.maxQuantity || !amount || amount <= 0
    })
    if (invalid) {
      uni.showToast({ title: '请填写有效的数量（不超购买量）与退款金额', icon: 'none' })
      return
    }
    items = selected.map((row) => ({
      orderItemId: row.orderItemId,
      quantity: Number(row.quantity),
      amount: yuanToCent(Number(row.amountYuan))
    }))
  }
  submitting.value = true
  try {
    const afterSale = await applyAfterSale({
      orderId: orderId.value,
      type: TYPES[typeIndex.value].key,
      reason: reason.value.trim(),
      items
    })
    uni.showToast({ title: '售后申请已提交', icon: 'success' })
    if (evidencePath.value) {
      // 凭证上传失败不阻断申请主体，用户可在详情页重试补传
      uploadingEvidence.value = true
      try {
        const file = await uploadEvidenceFile(evidencePath.value)
        await addAfterSaleEvidence(afterSale.id, file.fileKey, file.mediaType)
      } catch (uploadError) {
        showError('凭证上传失败，可在售后详情页重试')
      } finally {
        uploadingEvidence.value = false
      }
    }
    setTimeout(() => {
      uni.redirectTo({ url: `/pages-sub/aftersale/detail?afterSaleId=${afterSale.id}` })
    }, evidencePath.value ? 1200 : 800)
  } catch (e) {
    showError(e instanceof Error ? e.message : '售后申请失败')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <view class="page">
    <view v-if="loading" class="empty">加载订单明细...</view>
    <template v-else>
      <view class="card">
        <view class="form-item">
          <text class="label">售后类型</text>
          <picker mode="selector" :range="TYPES.map((t) => t.label)" :value="typeIndex" @change="(e: any) => (typeIndex = Number(e.detail.value))">
            <view class="input">{{ TYPES[typeIndex].label }}</view>
          </picker>
        </view>
        <view class="form-item">
          <text class="label">售后原因（必填）</text>
          <textarea v-model="reason" class="textarea" maxlength="500" placeholder="请描述问题，例如：甲片开裂、尺寸不符" />
        </view>
        <view class="form-item">
          <text class="label">凭证图片（可选，≤5MB JPEG/PNG）</text>
          <view class="row" style="justify-content: flex-start; gap: 16rpx;">
            <image
              v-if="evidencePath"
              :src="evidencePath"
              mode="aspectFill"
              style="width: 140rpx; height: 140rpx; border-radius: 12rpx; background: #f2f3f5;"
              @tap="chooseEvidence"
            />
            <view v-else class="tag" @tap="chooseEvidence">+ 选择图片</view>
            <view v-if="evidencePath" class="tag" @tap="evidencePath = ''">移除</view>
          </view>
        </view>
      </view>

      <view v-if="needItems" class="card">
        <view class="list-title">选择明细并填写退款金额</view>
        <view v-if="rows.length === 0" class="empty">订单无明细</view>
        <view v-for="(row, index) in rows" :key="row.orderItemId" class="cell" style="align-items: flex-start;">
          <view style="flex: 1; margin-right: 16rpx;">
            <view class="row" style="justify-content: flex-start; gap: 12rpx; margin-bottom: 8rpx;">
              <text>{{ row.checked ? '✓' : '○' }} {{ row.name }}</text>
            </view>
            <view v-if="row.checked" class="row" style="gap: 12rpx;">
              <input v-model="row.quantity" class="input" type="number" :placeholder="`数量 ≤ ${row.maxQuantity}`" />
              <input v-model="row.amountYuan" class="input" type="digit" placeholder="退款金额（元）" />
            </view>
          </view>
          <view class="tag" :class="row.checked ? 'tag-info' : ''" @tap="row.checked = !row.checked">
            {{ row.checked ? '已选' : '选择' }}
          </view>
        </view>
      </view>

      <view v-else class="card">
        <view class="muted">{{ TYPES[typeIndex].label === 'FULL_REFUND' ? '全额退款将按订单实付金额核算。' : '重做将由门店重新制作并寄回。' }}</view>
      </view>

      <button class="btn btn-primary" :class="{ 'btn-disabled': submitting || !canSubmit }" @tap="onSubmit">
        {{ submitting ? '提交中...' : '提交售后申请' }}
      </button>
    </template>
  </view>
</template>
