import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, resolveMediaUrl } from '../../utils/api.js'
import { getHeaderTopPx } from '../../utils/layout.js'
import { navigateSmart, formatDateTime } from '../../utils/nailHelpers.js'

Page({
  data: {
    headerTopPx: getHeaderTopPx(),
    svg: UI_SVGS,
    totalCount: 0,
    handProfileText: 'M码 (16/12/13/12/9mm) · 黄一白',
    historyGroups: []
  },
  onShow() {
    this.loadHistory()
  },
  async loadHistory() {
    try {
      const [rows, profile] = await Promise.all([
        nailApi.listHistory().catch(() => []),
        nailApi.getProfile().catch(() => null)
      ])
      const sizeStr = (profile && profile.nailSize) || nailStore.userProfile.nailSize || 'M码 (16/12/13/12/9mm)'
      const skinStr = (profile && profile.skinTone) || nailStore.userProfile.skinTone || '黄一白'
      const list = (rows || []).map((r) => ({
        id: String(r.productId),
        name: r.title || '定制穿戴甲',
        shape: r.shapeLabel || '杏仁甲',
        lengthLabel: r.historyType === 'TRYON' ? 'AI 试戴' : '商品浏览',
        price: Math.round((r.priceCent || 0) / 100),
        image: resolveMediaUrl(r.coverUrl) || '/static/images/nail-1.jpg',
        tryTime: formatDateTime(r.lastViewedAt, 'full'),
        matchScore: '契合你的甲型档案'
      }))
      this.setData({
        totalCount: list.length,
        handProfileText: `${sizeStr} · ${skinStr}`,
        historyGroups: list.length ? [{ dateLabel: `最近足迹 · 共 ${list.length} 款`, items: list }] : []
      })
    } catch (e) {}
  },
  goBack() {
    wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
  },
  goEditHandProfile() {
    wx.navigateTo({ url: '/pages/user-edit/user-edit' })
  },
  openProduct(e) {
    const id = e.currentTarget.dataset.id
    if (!id) return
    nailStore.currentDetailProductId = id
    wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
  },
  reTryInAi(e) {
    const { name, shape } = (e && e.currentTarget && e.currentTarget.dataset) || {}
    if (name) {
      nailStore.pendingAiDraft = {
        prompt: `${name} 同款风格穿戴甲，高定精致光疗质感，显白清透`,
        shape: shape || ''
      }
    }
    navigateSmart('/pages/ai/ai')
  },
  clearHistory() {
    if (this.data.totalCount === 0) {
      wx.showToast({ title: '暂无可清空记录', icon: 'none' })
      return
    }
    wx.showModal({
      title: '清空浏览足迹',
      content: '确认清空所有浏览与试戴历史记录吗？',
      confirmText: '确认清空',
      success: async (res) => {
        if (!res.confirm) return
        try {
          await nailApi.clearHistory()
          this.setData({ totalCount: 0, historyGroups: [] })
          wx.showToast({ title: '已清空浏览足迹', icon: 'none' })
        } catch (e) {
          wx.showToast({ title: '清空失败', icon: 'none' })
        }
      }
    })
  }
})
