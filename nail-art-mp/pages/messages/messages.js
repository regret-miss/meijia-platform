import { nailApi, getFriendlyErrorMessage } from '../../utils/api.js'
import { getNavMetrics } from '../../utils/layout.js'
import { navigateSmart } from '../../utils/nailHelpers.js'

function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const MSG_ICONS = {
  back: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#141210" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 18 9 12 15 6"/></svg>`),
  emptyBell: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48" fill="none" stroke="#A68249" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M35 20a11 11 0 1 0-22 0c0 11-5 14-5 14h32s-5-3-5-14"/><path d="M27.4 39a4 4 0 0 1-6.8 0"/><circle cx="35" cy="12" r="3" fill="#EFE8D8" stroke="#A68249"/></svg>`),
  checkAll: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A7843" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><polyline points="18 6 9 17 4 12"/><polyline points="22 10 13 21 11 19"/></svg>`),
  chevron: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A9287" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><polyline points="9 18 15 12 9 6"/></svg>`)
}

const BIZ_META = {
  ORDER: { label: '订单履约', filter: 'order', cta: '查看订单进度' },
  SHIPMENT: { label: '物流动态', filter: 'order', cta: '追踪快递进度' },
  AFTER_SALE: { label: '售后审核', filter: 'order', cta: '查看售后进度' },
  AFTERSALE: { label: '售后审核', filter: 'order', cta: '查看售后进度' },
  NEW_ARRIVAL: { label: '当季上新', filter: 'activity', cta: '前往高定展厅' },
  ACTIVITY: { label: '专属礼遇', filter: 'activity', cta: '立即查看礼遇' },
  SYSTEM: { label: '工坊公告', filter: 'system', cta: '' }
}

function formatNoticeTime(raw) {
  if (!raw) return ''
  if (typeof raw === 'number') {
    const d = new Date(raw)
    if (Number.isNaN(d.getTime())) return ''
    const pad = (n) => String(n).padStart(2, '0')
    return `${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
  }
  const s = String(raw).replace('T', ' ')
  return s.length >= 16 ? s.slice(5, 16) : s
}

const nav = getNavMetrics()

Page({
  data: {
    navPaddingTop: nav.navPaddingTop,
    navBarHeight: nav.navBarHeight,
    icons: MSG_ICONS,
    loading: true,
    loadError: '',
    activeTab: 'all',
    tabs: [
      { key: 'all', label: '全部' },
      { key: 'order', label: '订单履约' },
      { key: 'activity', label: '上新礼遇' },
      { key: 'system', label: '公告' }
    ],
    allMessages: [],
    filteredMessages: [],
    unreadCount: 0
  },

  onShow() {
    this.loadMessages()
  },

  async onPullDownRefresh() {
    await this.loadMessages()
    wx.stopPullDownRefresh()
  },

  async loadMessages() {
    this.setData({ loading: this.data.allMessages.length === 0, loadError: '' })
    try {
      const list = await nailApi.listNotifications()
      const mapped = (Array.isArray(list) ? list : []).map((n) => {
        const key = String(n.bizType || 'SYSTEM').toUpperCase()
        const meta = BIZ_META[key] || BIZ_META.SYSTEM
        return {
          id: String(n.id),
          rawId: n.id,
          bizType: key,
          filterKey: meta.filter,
          typeLabel: meta.label,
          ctaLabel: meta.cta,
          title: n.title || '工坊通知',
          content: n.body || n.content || '点击查看最新详情',
          time: formatNoticeTime(n.createTime),
          unread: !n.readFlag
        }
      })
      const unreadCount = mapped.filter((m) => m.unread).length
      this.setData(
        {
          loading: false,
          loadError: '',
          allMessages: mapped,
          unreadCount
        },
        () => this.applyFilter()
      )
    } catch (e) {
      this.setData({
        loading: false,
        allMessages: [],
        filteredMessages: [],
        unreadCount: 0,
        loadError: getFriendlyErrorMessage(e, '消息同步失败，请稍后重试')
      })
    }
  },

  applyFilter() {
    const { activeTab, allMessages } = this.data
    const filtered = activeTab === 'all'
      ? allMessages
      : allMessages.filter((m) => m.filterKey === activeTab)
    this.setData({ filteredMessages: filtered })
  },

  selectTab(e) {
    const key = e.currentTarget.dataset.key || 'all'
    if (key === this.data.activeTab) return
    this.setData({ activeTab: key }, () => this.applyFilter())
  },

  retryLoad() {
    this.loadMessages()
  },

  goBack() {
    wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
  },

  goShop() {
    navigateSmart('/pages/products/products')
  },

  goOrders() {
    wx.navigateTo({ url: '/pages/purchased/purchased' })
  },

  async tapMessage(e) {
    const id = String(e.currentTarget.dataset.id || '')
    const all = this.data.allMessages || []
    const idx = all.findIndex((m) => m.id === id)
    if (idx === -1) return
    const target = all[idx]

    if (target.unread) {
      const nextAll = all.map((m, i) => (i === idx ? { ...m, unread: false } : m))
      this.setData(
        {
          allMessages: nextAll,
          unreadCount: nextAll.filter((m) => m.unread).length
        },
        () => this.applyFilter()
      )
      const rawId = String(target.rawId || id || '').trim()
      if (/^\d+$/.test(rawId)) {
        nailApi.markNotificationsRead([rawId]).catch(() => {})
      }
    }

    if (target.bizType === 'AFTER_SALE' || target.bizType === 'AFTERSALE') {
      wx.navigateTo({ url: '/pages/purchased/purchased?filter=aftersales' })
    } else if (target.filterKey === 'order') {
      wx.navigateTo({ url: '/pages/purchased/purchased' })
    } else if (target.filterKey === 'activity') {
      navigateSmart('/pages/products/products')
    }
  },

  async markAllRead() {
    if (this.data.unreadCount <= 0) return
    const unreadIds = (this.data.allMessages || [])
      .filter((m) => m.unread)
      .map((m) => String(m.rawId || m.id || '').trim())
      .filter((s) => /^\d+$/.test(s))
    const nextAll = (this.data.allMessages || []).map((m) => ({ ...m, unread: false }))
    this.setData(
      {
        allMessages: nextAll,
        unreadCount: 0
      },
      () => this.applyFilter()
    )
    if (unreadIds.length > 0) {
      try {
        await nailApi.markNotificationsRead(unreadIds)
      } catch (err) {}
    }
    wx.showToast({ title: '已全部标记为已读', icon: 'none' })
  }
})
