import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import {
  nailApi,
  resolveMediaUrl,
  getAuthMeta,
  isWechatAuthorized,
  getFriendlyErrorMessage,
  getClientDeviceInfo
} from '../../utils/api.js'
import { getHeaderTopPx } from '../../utils/layout.js'
import { navigateSmart, syncTabBar, showNailMeasureGuide, formatDateTime } from '../../utils/nailHelpers.js'
import {
  buildMainCurveSvg,
  REPORT_MOOD_MASCOT,
  PROFILE_TICKET_CARD_SVG,
  DOCK_FAV_ICON,
  DOCK_HISTORY_ICON,
  DOCK_AI_ICON,
  DOCK_ORDER_ICON,
  BADGE_SHAPE_GEM
} from '../../utils/reportAssets.js'

const FALLBACK_IMG = '/static/images/nail-1.jpg'

function currentYearMonthLabel() {
  const now = new Date()
  return `${now.getFullYear()}年${now.getMonth() + 1}月`
}
const BELL_HUB_SVG = `data:image/svg+xml;utf8,${encodeURIComponent(
  '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#181C19" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round"><path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.73 21a2 2 0 0 1-3.46 0"/></svg>'
)}`

Page({
  data: {
    headerTopPx: getHeaderTopPx(),
    svg: UI_SVGS,
    bellHubIcon: BELL_HUB_SVG,
    userProfile: nailStore.userProfile,
    wechatAuthorized: false,
    authOpenidMasked: '',
    authLoginCount: 0,
    authLoading: false,
    activeCollectionTab: 'fav',
    products: nailStore.products,
    favCount: 0,
    historyCount: 0,
    aiCount: 0,
    cartCount: 0,
    unreadCount: 0,
    noticeTotalCount: 0,
    latestNoticeTitle: '订单履约、售后审核与当季上新动态',
    latestNoticeTime: '',
    orderCount: 0,
    unpaidCount: 0,
    makingCount: 0,
    shippingCount: 0,
    afterSaleCount: 0,
    aiPointsRemaining: 100,
    orderDigit1: '0',
    orderDigit2: '0',
    recentProducts: [],
    favCollectionList: [],
    aiCollectionList: [],
    collectionList: [],
    ticketCardSvg: PROFILE_TICKET_CARD_SVG,
    dockIcons: {
      fav: DOCK_FAV_ICON,
      history: DOCK_HISTORY_ICON,
      ai: DOCK_AI_ICON,
      order: DOCK_ORDER_ICON
    },
    badgeGemIcon: BADGE_SHAPE_GEM,
    // 完整版 Nail Report 美甲报告海报数据
    reportPeriod: 'month',
    reportPeriodTitle: '本月已试',
    reportPeriods: [
      { key: 'day', label: '日' },
      { key: 'week', label: '周' },
      { key: 'month', label: '月' },
      { key: 'year', label: '年' }
    ],
    reportCurveSvg: buildMainCurveSvg([0, 0, 0, 0, 0, 0]),
    reportMoodMascot: REPORT_MOOD_MASCOT,
    reportYearMonth: currentYearMonthLabel(),
    reportTriedCount: 0,
    reportRank: 1,
    reportTopViews: 0,
    reportTopProductId: '',
    reportTopKind: 'product',
    reportTopTitle: '还没有探索记录',
    reportTopSub: '逛逛商城点亮你的本命款',
    reportTopCover: FALLBACK_IMG,
    reportCovers: [FALLBACK_IMG, '/static/images/nail-2.jpg', '/static/images/nail-3.jpg'],
    reportTopList: [{ idx: 1, title: '去商城浏览心仪穿戴甲' }],
    reportMoodPct: 0,
    reportMoodLabel: '高定',
    reportKeyword: '杏仁甲',
    reportKeywordShort: '杏仁',
    reportKeywordCount: 0
  },

  async onShow() {
    syncTabBar(this, 'profile')
    const cachedAuth = getAuthMeta()
    if (cachedAuth) {
      this.setData({
        wechatAuthorized: isWechatAuthorized(),
        authOpenidMasked: cachedAuth.openidMasked || '',
        authLoginCount: Number(cachedAuth.loginCount || 0)
      })
    }
    try {
      const period = this.data.reportPeriod || 'month'
      const [authStatus, profile, products, favs, history, artworks, orders, afterSales, quotaRes, cart, unreadRes, notices, summary] = await Promise.all([
        nailApi.getAuthStatus().catch(() => null),
        nailApi.getProfile().catch(() => null),
        nailApi.listProducts().catch(() => null),
        nailApi.listFavorites().catch(() => []),
        nailApi.listHistory().catch(() => []),
        nailApi.listAiArtworks().catch(() => []),
        nailApi.listOrders().catch(() => []),
        nailApi.listMyAfterSales().catch(() => []),
        nailApi.getAiQuota().catch(() => null),
        nailApi.getCart().catch(() => null),
        nailApi.getUnreadNotificationCount().catch(() => ({ unread: 0 })),
        nailApi.listNotifications().catch(() => []),
        nailApi.getReportSummary(period).catch(() => null)
      ])

      if (products && products.length) nailStore.products = products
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

      const prods = nailStore.products || []
      const user = nailStore.userProfile
      const p0 = prods[0] || { id: '', name: '手工定制穿戴甲', image: FALLBACK_IMG }
      const p1 = prods[1] || p0

      // 统计订单四态数量
      let unpaidCount = 0
      let makingCount = 0
      let shippingCount = 0
      ;(orders || []).forEach((v) => {
        const o = v.order || v
        if (o.orderStatus === 'CANCELLED') return
        if (o.paymentStatus !== 'PAID' && o.paymentStatus !== 'PART_REFUNDED' && o.paymentStatus !== 'REFUNDED') {
          unpaidCount += 1
        } else if (o.fulfillmentStatus === 'SHIPPED') {
          shippingCount += 1
        } else if (o.orderStatus !== 'COMPLETED' && o.fulfillmentStatus !== 'RECEIVED') {
          makingCount += 1
        }
      })

      const recentProducts = (history || []).slice(0, 6).map((h) => ({
        id: String(h.id),
        productId: String(h.productId),
        title: (h.title || '定制穿戴甲').split(' · ')[0],
        priceStr: `¥${Math.round((h.priceCent || 0) / 100)}`,
        cover: resolveMediaUrl(h.coverUrl) || p0.image
      }))

      const favList = (favs || []).length
        ? favs.map((f) => ({
            id: String(f.id),
            kind: 'product',
            title: f.title || '收藏穿戴甲',
            sub: f.subtitle || '已收藏款式',
            cover: resolveMediaUrl(f.coverUrl) || p0.image,
            productId: f.targetId
          }))
        : [
            { id: 'col-empty-fav', kind: 'product', title: p0.name, sub: '暂未收藏，为你推荐当季高定', cover: p0.image, productId: p0.id }
          ]

      const aiList = (artworks || []).length
        ? artworks.map((a) => ({
            id: `ai-${a.id}`,
            kind: 'ai',
            title: (a.prompt || 'AI 定制穿戴甲').slice(0, 20),
            sub: `${a.shape || '杏仁甲'} · ${formatDateTime(a.createTime, 'date')}`,
            cover: resolveMediaUrl(a.resultImageUrl) || FALLBACK_IMG,
            productId: ''
          }))
        : [
            { id: 'col-empty-ai', kind: 'ai', title: '还没有 AI 作品', sub: '点击右上角 + 立即 2K 个性化生图', cover: p1.image, productId: '' }
          ]

      const activeTab = this.data.activeCollectionTab || 'fav'
      const orderNum = (orders || []).length
      const orderPad = String(Math.min(99, orderNum)).padStart(2, '0')
      const quotaLeft = quotaRes && quotaRes.remaining != null ? Number(quotaRes.remaining) : 10

      const noticeList = Array.isArray(notices) ? notices : []
      const unreadFromList = noticeList.filter((n) => !n.readFlag).length
      const serverUnread = unreadRes && unreadRes.unread != null ? Number(unreadRes.unread) : unreadFromList
      const latestUnread = noticeList.find((n) => !n.readFlag) || noticeList[0] || null
      const latestNoticeTitle = latestUnread
        ? (latestUnread.title || latestUnread.body || latestUnread.content || '系统通知')
        : '订单履约、售后审核与当季上新动态'
      const latestNoticeTime = latestUnread && latestUnread.createTime
        ? formatDateTime(latestUnread.createTime, 'short')
        : ''

      const updates = {
        userProfile: { ...user },
        wechatAuthorized: authStatus ? Boolean(authStatus.wechatAuthorized) : isWechatAuthorized(),
        authOpenidMasked: (authStatus && authStatus.openidMasked) || (cachedAuth && cachedAuth.openidMasked) || '',
        authLoginCount: (authStatus && Number(authStatus.loginCount || 0)) || (cachedAuth && Number(cachedAuth.loginCount || 0)) || 0,
        products: prods,
        favCount: (favs || []).length,
        historyCount: (history || []).length,
        aiCount: (artworks || []).length,
        cartCount: Number((cart && cart.totalQty) || 0),
        unreadCount: serverUnread,
        noticeTotalCount: noticeList.length,
        latestNoticeTitle,
        latestNoticeTime,
        orderCount: orderNum,
        unpaidCount,
        makingCount,
        shippingCount,
        afterSaleCount: (afterSales || []).length,
        aiPointsRemaining: quotaLeft * 10,
        orderDigit1: orderPad[0],
        orderDigit2: orderPad[1],
        recentProducts,
        favCollectionList: favList,
        aiCollectionList: aiList,
        collectionList: activeTab === 'custom' ? aiList : favList
      }

      if (summary) {
        Object.assign(updates, this.buildReportPatch(summary, prods, user))
      }

      this.setData(updates)
    } catch (e) {}
  },

  buildReportPatch(summary, prods, user) {
    const p0 = (prods && prods[0]) || { id: '', name: '手工定制穿戴甲', image: FALLBACK_IMG }
    const p1 = (prods && prods[1]) || { image: '/static/images/nail-2.jpg' }
    const p2 = (prods && prods[2]) || { image: '/static/images/nail-3.jpg' }
    const series = Array.isArray(summary.series) && summary.series.length >= 2 ? summary.series : [0, 0, 0, 0, 0, 0]
    const topItems = Array.isArray(summary.topItems) ? summary.topItems : []
    const top0 = topItems[0] || null
    const covers = [
      (topItems[0] && resolveMediaUrl(topItems[0].cover)) || p0.image || FALLBACK_IMG,
      (topItems[1] && resolveMediaUrl(topItems[1].cover)) || p1.image || '/static/images/nail-2.jpg',
      (topItems[2] && resolveMediaUrl(topItems[2].cover)) || p2.image || '/static/images/nail-3.jpg'
    ]
    const topList = topItems.length
      ? topItems.slice(0, 3).map((item, idx) => ({
          idx: idx + 1,
          title: (item.title || '定制穿戴甲').split(' · ')[0]
        }))
      : [{ idx: 1, title: p0.name.split(' · ')[0] || '逛逛商城发现高定新款' }]
    const kw = summary.keyword || (user && user.preferredShape) || '杏仁甲'
    return {
      reportPeriod: summary.period || this.data.reportPeriod || 'month',
      reportPeriodTitle: summary.periodTitle || '本月已试',
      reportCurveSvg: buildMainCurveSvg(series),
      reportTriedCount: Number(summary.triedCount || 0),
      reportRank: Number(summary.rank || 1),
      reportTopViews: top0 ? Number(top0.views || 0) : Number(summary.triedCount || 0),
      reportTopProductId: top0 ? String(top0.productId || '') : String(p0.id || ''),
      reportTopKind: (top0 && top0.kind) || 'product',
      reportTopTitle: top0 ? (top0.title || '定制穿戴甲').split(' · ')[0] : '还没有探索记录',
      reportTopSub: top0 ? `${top0.sub || '手工高定'} · 点击查看款式` : '逛逛商城点亮你的本命款',
      reportTopCover: covers[0],
      reportCovers: covers,
      reportTopList: topList,
      reportMoodPct: Number(summary.moodPercent || 0),
      reportMoodLabel: summary.moodLabel || '高定',
      reportKeyword: kw,
      reportKeywordShort: String(kw).slice(0, 2) || '杏仁',
      reportKeywordCount: Number(summary.keywordCount || 0)
    }
  },

  noop() {},

  async switchReportPeriod(e) {
    const period = e.currentTarget.dataset.period || 'month'
    if (period === this.data.reportPeriod) return
    this.setData({ reportPeriod: period })
    try {
      const summary = await nailApi.getReportSummary(period)
      if (summary) {
        this.setData(this.buildReportPatch(summary, this.data.products, this.data.userProfile))
      }
    } catch (err) {}
  },

  openTopReportItem() {
    const id = this.data.reportTopProductId
    if (this.data.reportTopKind === 'ai') {
      wx.navigateTo({ url: '/pages/ai-works/ai-works' })
      return
    }
    if (id) {
      nailStore.currentDetailProductId = id
      wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
    } else {
      this.openNailReport()
    }
  },

  openOrderByFilter(e) {
    const filter = e.currentTarget.dataset.filter || 'all'
    wx.navigateTo({ url: `/pages/purchased/purchased?filter=${filter}` })
  },

  openMeasureGuide() {
    showNailMeasureGuide()
  },

  openSupportConcierge() {
    wx.navigateTo({ url: '/pages/support/support' })
  },

  openNailReport() {
    wx.navigateTo({ url: `/pages/nail-report/nail-report?period=${this.data.reportPeriod}` })
  },

  switchColTab(e) {
    const tab = e.currentTarget.dataset.tab || 'fav'
    this.setData({
      activeCollectionTab: tab,
      collectionList: tab === 'custom' ? this.data.aiCollectionList : this.data.favCollectionList
    })
  },

  goTab(e) {
    const { url } = e.currentTarget.dataset
    if (!url) return
    navigateSmart(url)
  },

  openProdDetail(e) {
    const kind = e.currentTarget.dataset.kind
    if (kind === 'ai') {
      wx.navigateTo({ url: '/pages/ai-works/ai-works' })
      return
    }
    const id = e.currentTarget.dataset.id || (nailStore.products[0] && nailStore.products[0].id)
    if (!id) return
    nailStore.currentDetailProductId = id
    wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
  },

  onProfileCardTap() {
    if (!this.data.wechatAuthorized) {
      this.autoWechatAuthorize()
      return
    }
    this.openUserEdit()
  },

  _requestWxLoginCode() {
    return new Promise((resolve, reject) => {
      wx.login({
        success: (res) => (res && res.code ? resolve(res.code) : reject(new Error('获取微信登录凭证失败'))),
        fail: (err) => reject(new Error((err && err.errMsg) || '微信登录调用失败'))
      })
    })
  },

  _tryGetWechatProfile() {
    return new Promise((resolve) => {
      if (typeof wx.getUserProfile !== 'function') {
        resolve(null)
        return
      }
      wx.getUserProfile({
        desc: '用于完善您的 LUMI NAIL 会员头像与昵称',
        lang: 'zh_CN',
        success: (res) => resolve((res && res.userInfo) || null),
        fail: (err) => {
          const msg = String((err && err.errMsg) || '')
          if (/deny|cancel/i.test(msg)) {
            resolve({ cancelled: true })
          } else {
            resolve(null)
          }
        }
      })
    })
  },

  /**
   * 直接调用微信原生授权接口完成一键登录（不弹自定义页面/半屏）：
   * 1. wx.getUserProfile 获取微信头像、昵称与性别（取消或拒绝时明确提示）；
   * 2. wx.login 获取凭证并调用后端 /open/nail/auth/wechat-mini/authorize 落库与记审计；
   * 3. 任何网络/凭据/服务端异常均清晰提示原因。
   */
  async autoWechatAuthorize() {
    if (this.data.authLoading) return
    this.setData({ authLoading: true })
    let loadingShown = false
    try {
      const wxUser = await this._tryGetWechatProfile()
      if (wxUser && wxUser.cancelled) {
        wx.showToast({ title: '已取消微信授权', icon: 'none' })
        return
      }

      wx.showLoading({ title: '微信授权登录中...', mask: true })
      loadingShown = true

      const code = await this._requestWxLoginCode()
      const rawNick = wxUser && wxUser.nickName ? String(wxUser.nickName).trim() : ''
      const rawAvatar = wxUser && wxUser.avatarUrl ? String(wxUser.avatarUrl).trim() : ''

      const authRes = await nailApi.authorizeWechat({
        code,
        nickname: rawNick,
        avatarUrl: rawAvatar,
        agreedTerms: true,
        termsVersion: 'v1.0',
        deviceInfo: getClientDeviceInfo()
      })

      if (!authRes || !authRes.token) {
        throw new Error('服务端未返回有效登录凭证，请稍后重试')
      }

      if (wxUser && (wxUser.gender === 1 || wxUser.gender === 2)) {
        const gLabel = wxUser.gender === 1 ? '男' : '女'
        nailApi.updateProfile({
          nickname: (authRes && authRes.nickname) || rawNick || '小甲',
          avatarUrl: (authRes && authRes.avatarUrl) || rawAvatar || '',
          gender: gLabel
        }).catch(() => {})
      }

      const nextNick = (authRes.nickname && authRes.nickname !== '新用户')
        ? authRes.nickname
        : (rawNick || '小甲')
      const nextAvatar = resolveMediaUrl(authRes.avatarUrl || rawAvatar) || nailStore.userProfile.avatar

      nailStore.userProfile = {
        ...nailStore.userProfile,
        nickname: nextNick,
        avatar: nextAvatar
      }
      this.setData({
        wechatAuthorized: true,
        authOpenidMasked: authRes.openidMasked || '',
        authLoginCount: Number(authRes.loginCount || 1),
        userProfile: { ...nailStore.userProfile }
      })

      wx.hideLoading()
      loadingShown = false
      wx.showToast({ title: '微信授权登录成功', icon: 'success', duration: 1500 })
      this.onShow()
    } catch (err) {
      if (loadingShown) wx.hideLoading()
      const msg = getFriendlyErrorMessage(err, '微信授权登录失败，请检查网络或服务状态')
      wx.showToast({ title: msg, icon: 'none', duration: 2400 })
    } finally {
      this.setData({ authLoading: false })
    }
  },

  openUserEdit() {
    wx.navigateTo({ url: '/pages/user-edit/user-edit' })
  },

  onShareAppMessage() {
    return {
      title: `${(this.data.userProfile && this.data.userProfile.nickname) || '我'}的 LUMI 指尖美学主页`,
      path: '/pages/index/index'
    }
  },
  onShareTimeline() {
    return {
      title: 'LUMI NAIL · 专属手寸档案与美甲报告'
    }
  }
})
