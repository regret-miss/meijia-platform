<script setup lang="ts">
import { computed, ref } from 'vue'
import { onUnload } from '@dcloudio/uni-app'
import { useAuthStore } from '@/stores/auth'
import { fetchMe, sendSmsCode, smsLogin, wechatMiniLogin } from '@/api/auth'
import { listConsentStates } from '@/api/privacy'
import type { AgreementType } from '@/types/consumer'
import { showError } from '@/utils/request'

const auth = useAuthStore()
const phone = ref('')
const code = ref('')
const sending = ref(false)
const logging = ref(false)
const countdown = ref(0)
const devCode = ref('')
/** 本地联调时后端会把验证码随响应回显（生产通道不会），这里只在开关打开时展示。 */
const showDevCode = import.meta.env.VITE_SHOW_DEV_CODE === 'true'
let timer: ReturnType<typeof setInterval> | undefined

const phoneValid = computed(() => /^1[3-9][0-9]{9}$/.test(phone.value))
const codeValid = computed(() => /^\d{6}$/.test(code.value))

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

onUnload(() => {
  if (timer) clearInterval(timer)
})

async function onSendCode() {
  if (!phoneValid.value || sending.value || countdown.value > 0) return
  sending.value = true
  try {
    const result = await sendSmsCode(phone.value)
    devCode.value = showDevCode && result && result.devCode ? result.devCode : ''
    uni.showToast({ title: '验证码已发送', icon: 'none' })
    startCountdown()
  } catch (e) {
    showError(e instanceof Error ? e.message : '验证码发送失败')
  } finally {
    sending.value = false
  }
}

async function afterLogin() {
  try {
    const me = await fetchMe()
    auth.setConsumer(me)
  } catch {
    // 拉取资料失败不阻塞登录
  }
  let needAgree = true
  try {
    const states = await listConsentStates()
    const accepted = new Set(states.filter((s) => s.accepted).map((s) => s.type))
    needAgree = (['TERMS', 'PRIVACY', 'HAND_PHOTO'] as AgreementType[]).some((t) => !accepted.has(t))
  } catch {
    needAgree = true
  }
  uni.reLaunch({ url: needAgree ? '/pages/agreements/index' : '/pages/home/index' })
}

async function onSmsLogin() {
  if (!phoneValid.value || !codeValid.value || logging.value) return
  logging.value = true
  try {
    const session = await smsLogin(phone.value, code.value)
    auth.setSession(session)
    await afterLogin()
  } catch (e) {
    showError(e instanceof Error ? e.message : '登录失败')
  } finally {
    logging.value = false
  }
}

// #ifdef MP-WEIXIN
function onWechatLogin() {
  if (logging.value) return
  logging.value = true
  uni.login({
    provider: 'weixin',
    success: async (res) => {
      try {
        const session = await wechatMiniLogin(res.code)
        auth.setSession(session)
        await afterLogin()
      } catch (e) {
        showError(e instanceof Error ? e.message : '微信登录失败')
      } finally {
        logging.value = false
      }
    },
    fail: () => {
      logging.value = false
      showError('微信登录失败')
    }
  })
}
// #endif
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="list-title">欢迎来到湖湘非遗定制穿戴甲</view>
      <view class="muted">登录后可使用设计、下单、售后等功能</view>
    </view>

    <view class="card">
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
      <view v-if="devCode" class="muted">本地联调验证码：{{ devCode }}</view>
      <button
        class="btn btn-primary"
        :class="{ 'btn-disabled': !phoneValid || !codeValid || logging }"
        @tap="onSmsLogin"
      >
        {{ logging ? '登录中...' : '短信登录' }}
      </button>
    </view>

    <!-- #ifdef MP-WEIXIN -->
    <view class="card">
      <button class="btn btn-ghost" :class="{ 'btn-disabled': logging }" @tap="onWechatLogin">微信一键登录</button>
    </view>
    <!-- #endif -->

    <view class="muted" style="text-align: center;">登录即代表同意《用户协议》与《隐私政策》</view>
  </view>
</template>
