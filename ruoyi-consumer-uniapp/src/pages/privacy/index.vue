<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { downloadPrivacyExport, listPrivacyRequests, submitDeletionRequest, submitExportRequest } from '@/api/privacy'
import type { PrivacyRequestView } from '@/types/consumer'
import { statusTagClass } from '@/utils/format'
import { showError } from '@/utils/request'

// 后端 ConsumerPrivacyService / ConsumerPrivacyProcessor 的完整状态取值
const STATUS_TEXT: Record<string, string> = {
  QUEUED: '排队处理中',
  APPLIED: '待审核',
  BLOCKED: '已阻断，待人工处理',
  FAILED: '处理失败',
  COMPLETED: '已完成',
  REJECTED: '已驳回'
}

function privacyStatusText(status: string): string {
  return STATUS_TEXT[status] || status
}

const reason = ref('')
const submitting = ref(false)
const lastSubmission = ref<{ id: string; receiptToken: string; type: string } | null>(null)
const history = ref<PrivacyRequestView[]>([])

// 回执令牌仅在下发时可见，本地留存供“复制凭证”使用
const TOKEN_KEY = 'privacy_receipt_tokens'

function readTokens(): Record<string, string> {
  const raw = uni.getStorageSync(TOKEN_KEY)
  return raw && typeof raw === 'object' ? (raw as Record<string, string>) : {}
}

function saveToken(id: string, token: string) {
  const tokens = readTokens()
  tokens[id] = token
  uni.setStorageSync(TOKEN_KEY, tokens)
}

async function submit(type: 'EXPORT' | 'DELETE') {
  if (submitting.value) return
  if (!reason.value.trim()) {
    uni.showToast({ title: '请填写申请原因', icon: 'none' })
    return
  }
  submitting.value = true
  try {
    const submission = type === 'EXPORT' ? await submitExportRequest(reason.value.trim()) : await submitDeletionRequest(reason.value.trim())
    lastSubmission.value = {
      id: submission.request.id,
      receiptToken: submission.receiptToken,
      type
    }
    saveToken(submission.request.id, submission.receiptToken)
    reason.value = ''
    uni.showToast({ title: '已提交', icon: 'success' })
    await loadHistory()
  } catch (e) {
    showError(e instanceof Error ? e.message : '提交失败')
  } finally {
    submitting.value = false
  }
}

async function loadHistory() {
  try {
    history.value = (await listPrivacyRequests(20)) || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '申请记录加载失败')
  }
}

function copyReceipt(item: PrivacyRequestView) {
  const token = readTokens()[item.id]
  const text = token ? `requestId=${item.id}\nreceiptToken=${token}` : `requestId=${item.id}`
  uni.setClipboardData({ data: text, success: () => uni.showToast({ title: '凭证已复制', icon: 'none' }) })
}

function copyLastReceipt() {
  if (!lastSubmission.value) return
  const text = `requestId=${lastSubmission.value.id}\nreceiptToken=${lastSubmission.value.receiptToken}`
  uni.setClipboardData({ data: text, success: () => uni.showToast({ title: '凭证已复制', icon: 'none' }) })
}

async function onDownload(item: PrivacyRequestView) {
  try {
    const filePath = await downloadPrivacyExport(item.id)
    // #ifndef H5
    uni.openDocument({
      filePath,
      showMenu: true,
      fail: () => uni.showToast({ title: '文件已下载：' + filePath, icon: 'none' })
    })
    // #endif
    // #ifdef H5
    uni.showToast({ title: '已下载：' + filePath, icon: 'none' })
    // #endif
  } catch (e) {
    showError(e instanceof Error ? e.message : '下载失败')
  }
}

onShow(() => {
  loadHistory()
})
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="list-title">数据导出 / 删除申请</view>
      <view class="muted">依据《隐私政策》，你可申请导出或删除个人数据。删除申请经审核后不可撤销。</view>
      <view class="form-item" style="margin-top: 20rpx;">
        <text class="label">申请原因（必填，500 字内）</text>
        <textarea v-model="reason" class="textarea" maxlength="500" placeholder="请说明申请原因" />
      </view>
      <button class="btn btn-primary" :class="{ 'btn-disabled': submitting }" @tap="submit('EXPORT')">提交数据导出申请</button>
      <button class="btn btn-ghost" :class="{ 'btn-disabled': submitting }" @tap="submit('DELETE')">提交数据删除申请</button>
    </view>

    <view v-if="lastSubmission" class="card">
      <view class="list-title">最近提交凭证</view>
      <view class="muted">申请编号：{{ lastSubmission.id }}</view>
      <view class="muted">回执令牌：{{ lastSubmission.receiptToken }}</view>
      <button class="btn btn-ghost" @tap="copyLastReceipt">复制凭证</button>
    </view>

    <view class="card">
      <view class="row" style="margin-bottom: 12rpx;">
        <view class="list-title" style="margin-bottom: 0;">我的申请记录</view>
        <view class="tag" @tap="loadHistory">刷新</view>
      </view>
      <view v-if="history.length === 0" class="empty">暂无申请记录</view>
      <view v-for="item in history" :key="item.id" class="cell" style="align-items: flex-start;">
        <view style="flex: 1;">
          <view style="font-weight: 600;">{{ item.type === 'EXPORT' ? '数据导出' : '数据删除' }} · {{ item.id }}</view>
          <view class="muted">
            <text :class="statusTagClass(item.status)">{{ privacyStatusText(item.status) }}</text>
            <template v-if="item.downloadReady"> · 可下载</template>
          </view>
        </view>
        <view class="row" style="gap: 12rpx;">
          <view class="tag" @tap.stop="copyReceipt(item)">凭证</view>
          <view v-if="item.downloadReady" class="tag tag-info" @tap.stop="onDownload(item)">下载</view>
        </view>
      </view>
    </view>
  </view>
</template>
