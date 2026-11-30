import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getHeaderTopPx } from '../../utils/layout.js'
import { navigateSmart, syncTabBar } from '../../utils/nailHelpers.js'

Page({
  data: {
    headerTopPx: getHeaderTopPx(),
    showSplash: false,
    splashReady: false,
    loading: false,
    loadError: '',
    products: [],
    featuredProductId: '',
    featuredProductImg: '/static/images/nail-1.jpg',
    featuredProductName: '加载中...',
    featuredProductSub: '手工高定穿戴甲',
    featuredProductPrice: '199',
    productCountText: '精选新款',
    cartCount: 0,
    orderCount: 0,
    aiArtworkCount: 0,
    svg: UI_SVGS,
    fanActiveIdx: 1,
    fanCards: [
      { id: 'fan-0', postId: '', img: UI_SVGS.fanPhoto1, tag: '#非遗穿戴甲', likes: '♡ 126', slotClass: 'fan-left' },
      { id: 'fan-1', postId: '', img: UI_SVGS.fanPhoto2, tag: '#苗银纹样', likes: '♡ 89', slotClass: 'fan-center' },
      { id: 'fan-2', postId: '', img: UI_SVGS.fanPhoto3, tag: '#甲型选择', likes: '♡ 64', slotClass: 'fan-right' }
    ]
  },
  onLoad() {
    const app = getApp()
    const needSplash = !(app && app.globalData && app.globalData.splashDone)
    if (needSplash) {
      this.setData({ showSplash: true, splashReady: false })
      this._setBar({ current: 'home', hidden: true, orbHidden: true, orbLanded: false })
    }
  },
  onShow() {
    if (!this.data.showSplash) {
      syncTabBar(this, 'home')
      this.startFanTimer()
    } else {
      // 开屏期间只让自定义底栏透明隐藏（无位移/无缩放），不启动扇形轮播以免收尾时触发重排抖动
      this._setBar({ current: 'home', hidden: true, orbHidden: true, orbLanded: false })
    }
    this.syncHomeData()
  },
  _setBar(patch) {
    try {
      const bar = typeof this.getTabBar === 'function' ? this.getTabBar() : null
      if (bar && typeof bar.setData === 'function') bar.setData(patch)
    } catch (e) {}
  },
  onSplashDockStart() {
    // 底栏柔和浮现，居中圆钮保持隐身，等待小露米精确落位
    this._setBar({ current: 'home', hidden: false, orbHidden: true, orbLanded: false })
  },
  onSplashDockLand() {
    // 精确落位瞬间亮出真实「AI定制」圆钮并执行单次柔和微落
    this._setBar({ orbHidden: false, orbLanded: true })
  },
  onSplashDone() {
    const app = getApp()
    if (app && app.globalData) app.globalData.splashDone = true
    this.setData({ showSplash: false })
    this.startFanTimer()
  },
  async syncHomeData() {
    this.setData({ loading: true, loadError: '' })
    let productsErr = null
    const [products, posts, orders, artworks, cart] = await Promise.all([
      nailApi.listProducts().catch((e) => { productsErr = e; return [] }),
      nailApi.listPosts('all', 3).catch(() => []),
      nailApi.listOrders().catch(() => []),
      nailApi.listAiArtworks().catch(() => []),
      nailApi.getCart().catch(() => null)
    ])
    const updates = {
      loading: false,
      loadError: productsErr && (!products || products.length === 0) ? getFriendlyErrorMessage(productsErr, '首页数据加载失败') : '',
      orderCount: (orders || []).length,
      aiArtworkCount: (artworks || []).length,
      cartCount: Number((cart && cart.totalQty) || 0)
    }
    if (products && products.length > 0) {
      nailStore.products = products
      const p0 = products[0]
      updates.products = products
      updates.featuredProductId = String(p0.id)
      updates.featuredProductImg = p0.image
      updates.featuredProductName = (p0.name || '').slice(0, 12)
      updates.featuredProductSub = p0.subtitle ? p0.subtitle.slice(0, 14) : '纯手工高定定制'
      updates.featuredProductPrice = Number(p0.price || 0).toFixed(0)
      updates.productCountText = `在售 ${products.length} 款`
    } else if (!updates.featuredProductId && productsErr) {
      updates.featuredProductName = '暂未加载到商品'
      updates.featuredProductSub = '下拉刷新重试连接'
    }
    if (posts && posts.length >= 1) {
      const slotOrder = ['fan-left', 'fan-center', 'fan-right']
      const cards = [0, 1, 2].map((i) => {
        const post = posts[i % posts.length]
        return {
          id: `fan-${post.id}-${i}`,
          postId: String(post.id),
          img: resolveMediaUrl((post.images && post.images[0]) || post.linkedProductThumb) || UI_SVGS.fanPhoto1,
          tag: post.topicTag || '#穿戴甲日常',
          likes: `♡ ${post.likeCount || 0}`,
          slotClass: slotOrder[i]
        }
      })
      updates.fanCards = cards
      updates.fanActiveIdx = 1
    }
    updates.splashReady = true
    this.setData(updates)
  },
  async onPullDownRefresh() {
    await this.syncHomeData()
    wx.stopPullDownRefresh()
  },
  retryHome() {
    this.syncHomeData()
  },
  onHide() {
    this.stopFanTimer()
  },
  onUnload() {
    this.stopFanTimer()
  },
  startFanTimer() {
    this.stopFanTimer()
    this._fanTimer = setInterval(() => this.rotateFanCards(1), 3200)
  },
  stopFanTimer() {
    if (this._fanTimer) {
      clearInterval(this._fanTimer)
      this._fanTimer = null
    }
  },
  rotateFanCards(step = 1) {
    const nextCenter = (this.data.fanActiveIdx + step + 3) % 3
    this.applyFanCenter(nextCenter)
  },
  applyFanCenter(centerIdx) {
    const updated = this.data.fanCards.map((card, idx) => {
      const offset = (idx - centerIdx + 3) % 3
      const slotClass = offset === 0 ? 'fan-center' : offset === 1 ? 'fan-right' : 'fan-left'
      return { ...card, slotClass }
    })
    this.setData({ fanActiveIdx: centerIdx, fanCards: updated })
  },
  onTapFanCard(e) {
    const idx = Number(e.currentTarget.dataset.idx)
    if (idx === this.data.fanActiveIdx) {
      const card = this.data.fanCards[idx]
      if (card && card.postId) {
        wx.navigateTo({ url: `/pages/forum-detail/forum-detail?id=${card.postId}` })
        return
      }
      navigateSmart('/pages/forum/forum')
      return
    }
    this.applyFanCenter(idx)
    this.startFanTimer()
  },
  onFanTouchStart(e) {
    if (e.touches && e.touches[0]) this._touchStartX = e.touches[0].clientX
  },
  onFanTouchEnd(e) {
    if (this._touchStartX == null || !e.changedTouches || !e.changedTouches[0]) return
    const dx = e.changedTouches[0].clientX - this._touchStartX
    this._touchStartX = null
    if (Math.abs(dx) > 25) {
      this.rotateFanCards(dx < 0 ? 1 : -1)
      this.startFanTimer()
    }
  },
  goFeaturedProduct() {
    const id = this.data.featuredProductId || (this.data.products[0] && this.data.products[0].id)
    if (id) {
      wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
    } else {
      navigateSmart('/pages/products/products')
    }
  },
  goPublish() {
    wx.navigateTo({ url: '/pages/publish/publish' })
  },
  goSearchShop() {
    nailStore.pendingProductSearchFocus = true
    navigateSmart('/pages/products/products')
  },
  goSubPage(e) {
    const { url } = e.currentTarget.dataset
    if (!url) return
    navigateSmart(url)
  },
  goTab(e) {
    const { url } = e.currentTarget.dataset
    if (!url) return
    navigateSmart(url)
  },
  onShareAppMessage() {
    return {
      title: 'LUMI NAIL · 指尖美学手工高定穿戴甲',
      path: '/pages/index/index'
    }
  },
  onShareTimeline() {
    return {
      title: 'LUMI NAIL · 非遗手工穿戴甲与 AI 灵感工坊'
    }
  }
})
