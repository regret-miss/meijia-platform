<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { addAfterSaleEvidence, getAfterSaleDetail, uploadEvidenceFile } from '@/api/aftersale'
import type { AfterSaleDetail } from '@/types/communication'
import { formatCent, formatTime, statusTagClass, statusText } from '@/utils/format'
import { showError } from '@/utils/request'

const TYPE_TEXT: Record<string, string> = {
  REDO: '重做',
  PART_REFUND: '部分退款',
  FULL_REFUND: '全额退款'
}

/** 与后端 AfterSaleService.EVIDENCE_STATUSES 保持一致：只有这些状态还能补凭证 */
const EVIDENCE_STATUSES = ['APPLIED', 'PROCESSING', 'WAITING_CUSTOMER']

const afterSaleId = ref('')
const detail = ref<AfterSaleDetail | null>(null)
const loading = ref(false)
const uploading = ref(false)

const canAddEvidence = computed(
  () => !!detail.value && EVIDENCE_STATUSES.indexOf(detail.value.afterSale.status) >= 0
)

onLoad(async (query) => {
  if (!query || !query.afterSaleId) {
    uni.showToast({ title: '缺少售后参数', icon: 'none' })
    return
  }
  afterSaleId.value = query.afterSaleId
  await load()
})

async function load() {
  loading.value = true
  try {
    detail.value = await getAfterSaleDetail(afterSaleId.value)
  } catch (e) {
    showError(e instanceof Error ? e.message : '售后详情加载失败')
  } finally {
    loading.value = false
  }
}

function chooseEvidence() {
  if (uploading.value || !canAddEvidence.value) return
  uni.chooseImage({
    count: 1,
    sizeType: ['compressed'],
    success: (res) => {
      const paths = res.tempFilePaths as string[] | undefined
      if (paths && paths.length > 0) void upload(paths[0])
    }
  })
}

async function upload(filePath: string) {
  uploading.value = true
  try {
    const file = await uploadEvidenceFile(filePath)
    await addAfterSaleEvidence(afterSaleId.value, file.fileKey, file.mediaType)
    uni.showToast({ title: '凭证已补充', icon: 'success' })
    await load()
  } catch (e) {
    showError(e instanceof Error ? e.message : '凭证上传失败')
  } finally {
    uploading.value = false
  }
}

function goOrder() {
  if (detail.value) {
    uni.navigateTo({ url: `/pages-sub/order/detail?id=${detail.value.afterSale.orderId}` })
  }
}

function goSupport() {
  const oid = detail.value ? detail.value.afterSale.orderId : ''
  uni.navigateTo({ url: `/pages-sub/chat/index?orderId=${oid}` })
}
</script>

<template>
  <view class="page">
    <view v-if="loading" class="empty">加载中...</view>
    <view v-else-if="!detail" class="empty">售后单不存在</view>

    <template v-else>
      <view class="card">
        <view class="row" style="margin-bottom: 12rpx;">
          <view style="font-weight: 600;">售后单 #{{ detail.afterSale.id }}</view>
          <view :class="statusTagClass(detail.afterSale.status)">{{ statusText(detail.afterSale.status) }}</view>
        </view>
        <view class="cell">
          <text class="muted">类型</text>
          <text>{{ TYPE_TEXT[detail.afterSale.type] || detail.afterSale.type }}</text>
        </view>
        <view class="cell">
          <text class="muted">期望金额</text>
          <text>{{ formatCent(detail.afterSale.expectedAmount) }}</text>
        </view>
        <view class="cell">
          <text class="muted">规则版本</text>
          <text>{{ detail.afterSale.rulesVersion }}</text>
        </view>
        <view class="cell">
          <text class="muted">申请时间</text>
          <text>{{ formatTime(detail.afterSale.createTime) }}</text>
        </view>
        <view v-if="detail.afterSale.resolvedTime" class="cell">
          <text class="muted">办结时间</text>
          <text>{{ formatTime(detail.afterSale.resolvedTime) }}</text>
        </view>
        <view class="cell" style="align-items: flex-start;">
          <text class="muted">原因</text>
          <text style="flex: 1; text-align: right;">{{ detail.afterSale.reason }}</text>
        </view>
      </view>

      <view class="card">
        <view class="list-title">涉及明细</view>
        <view v-if="detail.items.length === 0" class="empty">未指定明细</view>
        <view v-for="item in detail.items" :key="item.id" class="cell">
          <text>明细 {{ item.orderItemId }} × {{ item.quantity }}</text>
          <text>{{ formatCent(item.amount) }}</text>
        </view>
      </view>

      <view class="card">
        <view class="list-title">凭证</view>
        <view v-if="detail.evidence.length === 0" class="empty">暂无凭证</view>
        <view v-for="item in detail.evidence" :key="item.id" class="cell">
          <text class="muted">{{ item.mediaType }}</text>
          <text class="muted">{{ formatTime(item.createTime) }}</text>
        </view>
        <button
          v-if="canAddEvidence"
          class="btn btn-ghost"
          :class="{ 'btn-disabled': uploading }"
          @tap="chooseEvidence"
        >
          {{ uploading ? '上传中...' : '补充凭证图片' }}
        </button>
        <view class="muted" style="margin-top: 12rpx;">
          {{
            canAddEvidence
              ? '可补充凭证（JPEG/PNG，单张不超过 5MB）'
              : '当前售后状态已不能补充凭证，如需帮助请联系客服'
          }}
        </view>
      </view>

      <button class="btn btn-primary" @tap="goSupport">联系 24h AI / 售后客服</button>
      <button class="btn btn-ghost" @tap="goOrder">查看关联订单</button>
    </template>
  </view>
</template>
