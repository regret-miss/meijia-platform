<script setup lang="ts">
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { useAuthStore } from '@/stores/auth'
import { bindPhone, bindWechatMini, sendBindingSms } from '@/api/auth'
import { showError } from '@/utils/request'

const auth = useAuthStore()
const phone = ref('')
const code = ref('')
const sending = ref(false)
const binding = ref(false)
const countdown = ref(0)
let timer: ReturnType<typeof setInterval> | undefined

const phoneValid = computed(() => /^1[3-9][0-9]{9}$/.test(phone.value))
const codeValid = computed(() => /^\d{6}$/.test(code.value))

onShow(() => {
  if (!auth.isLoggedIn) {
    uni.reLaunch({ url: '/pages/login/index' })
  }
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

async function onSendCode() {
  if (!phoneValid.value || sending.value || countdown.value > 0) return
  sending.value = true
  try {
    await sendBindingSms(phone.value)
    uni.showToast({ title: '验证码已发送', icon: 'none' })
    startCountdown()
  } catch (e) {
    showError(e instanceof Error ? e.message : '发送失败')
  } finally {
    sending.value = false
  }
}

async function onBindPhone() {
  if (!phoneValid.value || !codeValid.value || binding.value) return
  binding.value = true
  try {
    const profile = await bindPhone(phone.value, code.value)
    auth.setConsumer(profile)
    uni.showToast({ title: '手机号绑定成功', icon: 'success' })
    phone.value = ''
    code.value = ''
  } catch (e) {
    showError(e instanceof Error ? e.message : '绑定失败')
  } finally {
    binding.value = false
  }
}

// #ifdef MP-WEIXIN
function onBindWechat() {
  if (binding.value) return
  binding.value = true
  uni.login({
    provider: 'weixin',
    success: async (res) => {
      try {
        const profile = await bindWechatMini(res.code)
        auth.setConsumer(profile)
        uni.showToast({ title: '微信绑定成功', icon: 'success' })
      } catch (e) {
        showError(e instanceof Error ? e.message : '绑定失败')
      } finally {
        binding.value = false
      }
    },
    fail: () => {
      binding.value = false
      showError('微信登录失败')
    }
  })
}
// #endif
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="list-title">当前账号</view>
      <view class="cell">
        <text class="muted">昵称</text>
        <text>{{ auth.displayName }}</text>
      </view>
      <view class="cell">
        <text class="muted">消费者 ID</text>
        <text>{{ auth.consumer ? auth.consumer.consumerId : '-' }}</text>
      </view>
    </view>

    <view class="card">
      <view class="list-title">绑定手机号</view>
      <view class="form-item">
        <text class="label">手机号</text>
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
      <button class="btn btn-primary" :class="{ 'btn-disabled': !phoneValid || !codeValid || binding }" @tap="onBindPhone">
        {{ binding ? '绑定中...' : '绑定手机号' }}
      </button>
    </view>

    <!-- #ifdef MP-WEIXIN -->
    <view class="card">
      <view class="list-title">绑定微信</view>
      <view class="muted" style="margin-bottom: 16rpx;">绑定后可在微信端免密登录同一账号</view>
      <button class="btn btn-primary" :class="{ 'btn-disabled': binding }" @tap="onBindWechat">
        {{ binding ? '绑定中...' : '绑定当前微信' }}
      </button>
    </view>
    <!-- #endif -->

    <!-- #ifndef MP-WEIXIN -->
    <view class="card">
      <view class="muted">微信绑定仅支持微信小程序端操作</view>
    </view>
    <!-- #endif -->
  </view>
</template>
