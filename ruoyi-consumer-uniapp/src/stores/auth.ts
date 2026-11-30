// 登录态 store：token + 消费者信息，持久化到本地缓存
import { defineStore } from 'pinia'
import type { ConsumerProfile, SessionToken } from '@/types/consumer'
import { PROFILE_KEY, TOKEN_KEY, clearLoginState } from '@/utils/request'

function readProfile(): ConsumerProfile | null {
  const raw = uni.getStorageSync(PROFILE_KEY)
  if (!raw) return null
  try {
    const profile = raw as ConsumerProfile
    return profile && profile.consumerId ? profile : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: getTokenSafe(),
    consumer: readProfile()
  }),
  getters: {
    isLoggedIn: (state): boolean => state.token.length > 0,
    displayName: (state): string => (state.consumer && state.consumer.displayName) || '消费者'
  },
  actions: {
    /** 登录成功后写入会话 */
    setSession(session: SessionToken) {
      this.token = session.token
      // tokenName 是请求头名（X-Nail-Token），不是昵称；真实昵称由 fetchMe() 覆盖。
      this.consumer = { consumerId: session.consumerId, displayName: '消费者' }
      uni.setStorageSync(TOKEN_KEY, session.token)
      uni.setStorageSync(PROFILE_KEY, this.consumer)
    },
    setConsumer(profile: ConsumerProfile) {
      this.consumer = profile
      uni.setStorageSync(PROFILE_KEY, profile)
    },
    clear() {
      this.token = ''
      this.consumer = null
      clearLoginState()
    }
  }
})

function getTokenSafe(): string {
  const token = uni.getStorageSync(TOKEN_KEY)
  return typeof token === 'string' ? token : ''
}
