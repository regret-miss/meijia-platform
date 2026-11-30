<script setup lang="ts">
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { useAuthStore } from '@/stores/auth'
import {
  cancelMergeRequest,
  listMergeRequests,
  openMerge,
  sendMergeSms,
  verifyMergeSms,
  type MergeTicketView
} from '@/api/auth'
import type { MergeRequestView } from '@/types/consumer'
import { formatTime, statusText } from '@/utils/format'
import { showError } from '@/utils/request'

const auth = useAuthStore()

// 第一步：验证当前账号 → 当前凭据；第二步：验证另一账号 → 目标凭据；第三步：发起合并
const stage = ref<'current' | 'target' | 'done'>('current')
const phone = ref('')
const code = ref('')
const sending = ref(false)
const verifying = ref(false)
const countdown = ref(0)
const currentTicket = ref<MergeTicketView | null>(null)
const targetTicket = ref<MergeTicketView | null>(null)
const requests = ref<MergeRequestView[]>([])
let timer: ReturnType<typeof setInterval> | undefined

const phoneValid = computed(() => /^1[3-9][0-9]{9}$/.test(phone.value))
const codeValid = computed(() => /^\d{6}$/.test(code.value))
const canOpen = computed(() => !!currentTicket.value && !!targetTicket.value)

onShow(() => {
  if (!auth.isLoggedIn) {
    uni.reLaunch({ url: '/pages/login/index' })
    return
  }
  loadRequests()
})

function startCountdown() {
  countdown.value = 60
  timer = setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0 && timer) {
      clearInterval(timer)
      timer = undefined
    }
  }, 1000)
}

async function loadRequests() {
  try {
    requests.value = (await listMergeRequests()) || []
  } catch {
    requests.value = []
  }
}

async function onSendCode() {
  if (!phoneValid.value || sending.value || countdown.value > 0) return
  sending.value = true
  try {
    await sendMergeSms(phone.value)
    uni.showToast({ title: '验证码已发送', icon: 'none' })
    startCountdown()
  } catch (e) {
    showError(e instanceof Error ? e.message : '发送失败')
  } finally {
    sending.value = false
  }
}

async function onVerify() {
  if (!phoneValid.value || !codeValid.value || verifying.value) return
  verifying.value = true
  try {
    const ticket = await verifyMergeSms(phone.value, code.value)
    if (stage.value === 'current') {
      currentTicket.value = ticket
      stage.value = 'target'
      uni.showToast({ title: '当前账号验证通过', icon: 'none' })
    } else {
      targetTicket.value = ticket
      uni.showToast({ title: '目标账号验证通过', icon: 'none' })
    }
    phone.value = ''
    code.value = ''
  } catch (e) {
    showError(e instanceof Error ? e.message : '验证失败')
  } finally {
    verifying.value = false
  }
}

async function onOpenMerge() {
  if (!canOpen.value) return
  const current = currentTicket.value
  const target = targetTicket.value
  if (!current || !target) return
  // currentAccount=true 的凭据代表当前账号（source），另一张代表待合并目标（target）
  const sourceProof = current.currentAccount ? current.proofToken : target.proofToken
  const targetProof = current.currentAccount ? target.proofToken : current.proofToken
  try {
    await openMerge(targetProof, sourceProof)
    uni.showToast({ title: '合并申请已提交', icon: 'success' })
    currentTicket.value = null
    targetTicket.value = null
    stage.value = 'current'
    await loadRequests()
  } catch (e) {
    showError(e instanceof Error ? e.message : '发起合并失败')
  }
}

async function onCancel(item: MergeRequestView) {
  uni.showModal({
    title: '撤销合并',
    content: '确定撤销该合并申请吗？',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await cancelMergeRequest(item.id, item.version)
        await loadRequests()
      } catch (e) {
        showError(e instanceof Error ? e.message : '撤销失败')
      }
    }
  })
}
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="list-title">账号合并</view>
      <view class="muted">将其他账号（如短信账号与微信账号）的数据合并到当前账号。需分别验证两个账号的身份。</view>
    </view>

    <view class="card">
      <view class="row" style="margin-bottom: 16rpx;">
        <view class="list-title" style="margin-bottom: 0;">{{ stage === 'current' ? '第 1 步 · 验证当前账号' : '第 2 步 · 验证待合并账号' }}</view>
        <view :class="stage === 'current' ? 'tag tag-info' : 'tag tag-success'">{{ stage === 'current' ? '进行中' : '当前已验证' }}</view>
      </view>
      <view v-if="stage === 'target' && currentTicket" class="muted" style="margin-bottom: 16rpx;">
        当前账号凭据有效期至：{{ formatTime(currentTicket.expiresAt) }}
      </view>
      <view class="form-item">
        <text class="label">{{ stage === 'current' ? '当前账号手机号' : '待合并账号手机号' }}</text>
        <input v-model="phone" class="input" type="number" maxlength="11" placeholder="请输入手机号" />
      </view>
      <view class="form-item">
        <text class="label">短信验证码</text>
        <view class="row">
          <input v-model="code" class="input" style="flex: 1; margin-right: 16rpx;" type="number" maxlength="6" placeholder="6 位验证码" />
          <button
            class="btn btn-ghost"
            style="width: auto; padding: 0 24rpx; margin: 0;"
            :class="{ 'btn-disabled': !phoneValid || countdown > 0 || sending }"
            @tap="onSendCode"
          >
            {{ countdown > 0 ? `${countdown}s` : '发送验证码' }}
          </button>
        </view>
      </view>
      <button class="btn btn-primary" :class="{ 'btn-disabled': !phoneValid || !codeValid || verifying }" @tap="onVerify">
        {{ verifying ? '验证中...' : stage === 'current' ? '验证当前账号' : '验证待合并账号' }}
      </button>
    </view>

    <view v-if="canOpen" class="card">
      <view class="list-title">第 3 步 · 发起合并</view>
      <view class="muted" style="margin-bottom: 16rpx;">两张身份凭据均已就绪，合并申请审核通过后数据将并入当前账号。</view>
      <button class="btn btn-primary" @tap="onOpenMerge">提交合并申请</button>
    </view>

    <view class="card">
      <view class="list-title">合并记录</view>
      <view v-if="requests.length === 0" class="empty">暂无合并记录</view>
      <view v-for="item in requests" :key="item.id" class="cell" style="align-items: flex-start;">
        <view style="flex: 1;">
          <view style="font-weight: 600;">申请 #{{ item.id }} · {{ statusText(item.status) }}</view>
          <view class="muted">创建于 {{ formatTime(item.createdAt) }}</view>
          <view v-if="item.reason" class="muted">原因：{{ item.reason }}</view>
        </view>
        <view v-if="item.status === 'PENDING'" class="tag tag-danger" @tap.stop="onCancel(item)">撤销</view>
      </view>
    </view>
  </view>
</template>
