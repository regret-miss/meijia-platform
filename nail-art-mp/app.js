import { nailStore } from './utils/mockData.js'
import { ensureLogin, nailApi, resolveMediaUrl } from './utils/api.js'
import { getNavMetrics } from './utils/layout.js'

App({
  globalData: {
    store: nailStore,
    apiReady: false,
    navMetrics: null,
    splashDone: false,
    activeTab: 'home'
  },
  onLaunch() {
    this.globalData.navMetrics = getNavMetrics()
    ensureLogin()
      .then(() => Promise.all([
        nailApi.listProducts().catch(() => null),
        nailApi.getProfile().catch(() => null),
        nailApi.getAuthStatus().catch(() => null)
      ]))
      .then(([products, profile]) => {
        if (products && products.length > 0) {
          nailStore.products = products
        }
        if (profile) {
          nailStore.userProfile = {
            ...nailStore.userProfile,
            nickname: profile.nickname || nailStore.userProfile.nickname,
            avatar: resolveMediaUrl(profile.avatarUrl) || nailStore.userProfile.avatar,
            gender: profile.gender || nailStore.userProfile.gender,
            bio: profile.bio || nailStore.userProfile.bio,
            nailSize: profile.nailSize || nailStore.userProfile.nailSize,
            preferredShape: profile.preferredShape || nailStore.userProfile.preferredShape,
            skinTone: profile.skinTone || nailStore.userProfile.skinTone
          }
        }
        this.globalData.apiReady = true
      })
      .catch((err) => {
        console.warn('[LUMI NAIL] 后端启动预热降级:', err && err.message)
      })
  },
  onPageNotFound(res) {
    console.warn('[LUMI NAIL] 页面不存在，已自动回退首页:', res && res.path)
    wx.switchTab({
      url: '/pages/index/index',
      fail: () => wx.reLaunch({ url: '/pages/index/index' })
    })
  },
  onError(msg) {
    console.error('[LUMI NAIL] 全局脚本异常:', msg)
  },
  onUnhandledRejection(res) {
    console.warn('[LUMI NAIL] 未捕获异步异常:', res && res.reason)
  }
})
