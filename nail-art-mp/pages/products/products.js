import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getHeaderTopPx } from '../../utils/layout.js'
import { navigateSmart, syncTabBar, setTabBarHidden, showNailMeasureGuide } from '../../utils/nailHelpers.js'

Page({
  data: {
    headerTopPx: getHeaderTopPx(),
    svg: UI_SVGS,
    activeCat: 'all',
    searchQuery: '',
    searchFocus: false,
    loading: true,
    loadError: '',
    cartCount: 0,
    unreadCount: 0,
    userNailSize: 'M码 (16/12/13/12/9mm)',
    iconCategories: [
      { key: 'cat-eye', label: '晶石猫眼', sub: '追光玻璃珠', icon: UI_SVGS.catIcon1 },
      { key: 'aurora', label: '冰透极光', sub: '月光仙女粉', icon: UI_SVGS.catIcon2 },
      { key: 'wedding', label: '轻奢婚甲', sub: '立体山茶花', icon: UI_SVGS.catIcon3 },
      { key: 'french', label: '法式腮红', sub: '温柔气血感', icon: UI_SVGS.catIcon4 },
      { key: 'y2k', label: '千禧辣妹', sub: '液态银星轨', icon: UI_SVGS.catIcon5 }
    ],
    allProducts: [],
    filteredList: [],
    promoBanners: [],
    // 快捷加购 SKU / 手寸确认抽屉（避免盲加错误尺码）
    skuSheetOpen: false,
    skuSheetProduct: null,
    skuSheetOptions: [],
    skuSheetSelectedId: '',
    skuSheetLoading: false
  },

  onShow() {
    syncTabBar(this, 'products')
    if (nailStore.pendingProductSearchFocus) {
      nailStore.pendingProductSearchFocus = false
      this.setData({ searchFocus: true })
    }
    this.syncFromBackend()
  },

  onHide() {
    if (this.data.skuSheetOpen) {
      this.setData({ skuSheetOpen: false })
    }
    setTabBarHidden(this, false)
  },

  onUnload() {
    setTabBarHidden(this, false)
  },

  showWorkshopTrust() {
    wx.showModal({
      title: '长沙非遗手作工坊直出',
      content: '所有高定穿戴甲均由长沙梅溪湖非遗手作工坊按你的手寸档案 1v1 定制绘制，48 小时内封层质检并发出，顺丰防震礼盒包邮。',
      showCancel: false,
      confirmText: '知道了'
    })
  },

  refreshBanners(products) {
    if (!products || products.length === 0) {
      this.setData({ promoBanners: [] })
      return
    }
    const p0 = products[0]
    const p1 = products[1] || p0
    const p2 = products[2] || p0
    this.setData({
      promoBanners: [
        { bannerKey: 'fallback-0', id: p0.id, title: '当季非遗高定', sub: p0.name, cta: '立即选购', img: UI_SVGS.shopHeroBanner, linkUrl: '' },
        { bannerKey: 'fallback-1', id: p1.id, title: p1.name.split(' · ')[0], sub: p1.subtitle || '纯手工定制', cta: '去看看', img: p1.image, linkUrl: '' },
        { bannerKey: 'fallback-2', id: p2.id, title: p2.name.split(' · ')[0], sub: p2.subtitle || '精选推荐', cta: '去看看', img: p2.image, linkUrl: '' }
      ]
    })
  },

  async syncFromBackend() {
    this.setData({ loading: this.data.allProducts.length === 0, loadError: '' })
    try {
      const [products, banners] = await Promise.all([
        nailApi.listProducts(),
        nailApi.listBanners('SHOP_BANNER').catch(() => [])
      ])
      nailStore.products = products
      this.setData({ allProducts: products, loading: false, loadError: '' })
      if (banners && banners.length > 0) {
        this.setData({
          promoBanners: banners.map((b, idx) => ({
            bannerKey: String(b.id || idx),
            id: b.linkedProductId || (products[0] && products[0].id) || '',
            title: String(b.title || '').replace('鲜甲', '高定'),
            sub: b.subtitle || '纯手工定制',
            cta: b.ctaText || '去看看',
            img: resolveMediaUrl(b.imageUrl) || UI_SVGS.shopHeroBanner,
            linkUrl: b.linkUrl || ''
          }))
        })
      } else {
        this.refreshBanners(products)
      }
      this.filterProducts()
    } catch (e) {
      const msg = getFriendlyErrorMessage(e, '商品列表加载失败，请稍后重试')
      this.setData({ loading: false, loadError: msg, allProducts: [], filteredList: [] })
    }
    nailApi.getCart()
      .then((cart) => {
        if (cart) this.setData({ cartCount: cart.totalQty || 0 })
      })
      .catch(() => {})
    nailApi.getUnreadNotificationCount()
      .then((res) => {
        this.setData({ unreadCount: Number((res && res.unread) || 0) })
      })
      .catch(() => {})
    nailApi.getProfile()
      .then((p) => {
        if (p && p.nailSize) this.setData({ userNailSize: p.nailSize })
      })
      .catch(() => {})
  },

  async onPullDownRefresh() {
    await this.syncFromBackend()
    wx.stopPullDownRefresh()
  },

  retryLoad() {
    this.syncFromBackend()
  },

  selectCat(e) {
    const key = e.currentTarget.dataset.key
    this.setData({
      activeCat: this.data.activeCat === key ? 'all' : key
    })
    this.filterProducts()
  },

  resetCat() {
    this.setData({ activeCat: 'all', searchQuery: '' })
    this.filterProducts()
  },

  onSearchInput(e) {
    this.setData({ searchQuery: e.detail.value }, () => this.filterProducts())
  },

  clearSearchQuery() {
    this.setData({ searchQuery: '' }, () => this.filterProducts())
  },

  doSearch() {
    this.setData({ searchFocus: false })
    this.filterProducts()
  },

  filterProducts() {
    const { activeCat, searchQuery, allProducts } = this.data
    const q = (searchQuery || '').trim().toLowerCase()
    const list = (allProducts || []).map((p, index) => ({
      ...p,
      shortName: p.name.split(' · ')[0] || p.name,
      shortDesc: (p.subtitle || '').slice(0, 14),
      priceStr: Number(p.price || 0).toFixed(2),
      specBadge: p.tag || (index === 0 ? '非遗高定' : '手工定制')
    })).filter((p) => {
      const catOk = activeCat === 'all' || p.category === activeCat
      const searchable = `${p.name || ''} ${p.subtitle || ''} ${p.shape || ''} ${p.categoryLabel || ''} ${p.tag || ''}`.toLowerCase()
      const qOk = !q || searchable.includes(q)
      return catOk && qOk
    })
    this.setData({ filteredList: list })
  },

  onTapBanner(e) {
    const link = (e.currentTarget.dataset.link || '').trim()
    if (link && link.startsWith('/pages/')) {
      navigateSmart(link)
      return
    }
    const id = e.currentTarget.dataset.id
    if (id) this.openDetail(e)
  },

  openDetail(e) {
    const id = e.currentTarget.dataset.id
    nailStore.currentDetailProductId = id
    wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
  },

  openProductDetail(e) {
    this.openDetail(e)
  },

  // 点击 '+' 打开轻量规格与手寸确认抽屉，杜绝盲加错误尺码
  async quickAddCart(e) {
    const id = e.currentTarget.dataset.id
    const prod = (this.data.allProducts || []).find((p) => String(p.id) === String(id))
    if (!prod) return
    setTabBarHidden(this, true)
    this.setData({
      skuSheetOpen: true,
      skuSheetProduct: prod,
      skuSheetOptions: [],
      skuSheetSelectedId: '',
      skuSheetLoading: true
    })
    try {
      const detail = await nailApi.getProductDetail(prod.id)
      const skus = ((detail && detail.skus) || []).map((s) => ({
        ...s,
        skuIdStr: String(s.skuId),
        priceStr: ((s.priceCent || 0) / 100).toFixed(2)
      }))
      this.setData({
        skuSheetOptions: skus,
        skuSheetSelectedId: skus[0] ? skus[0].skuIdStr : '',
        skuSheetLoading: false
      })
    } catch (err) {
      this.setData({ skuSheetLoading: false })
    }
  },

  quickAddToCart(e) {
    this.quickAddCart(e)
  },

  selectSheetSku(e) {
    const id = String(e.currentTarget.dataset.id || '')
    if (id) this.setData({ skuSheetSelectedId: id })
  },

  closeSkuSheet() {
    this.setData({ skuSheetOpen: false })
    setTabBarHidden(this, false)
  },

  noop() {},

  openMeasureGuide() {
    showNailMeasureGuide()
  },

  goEditHandSize() {
    this.setData({ skuSheetOpen: false })
    setTabBarHidden(this, false)
    wx.navigateTo({ url: '/pages/user-edit/user-edit' })
  },

  async confirmSheetAddCart() {
    if (this._addingCart) return
    const prod = this.data.skuSheetProduct
    if (!prod) return
    this._addingCart = true
    try {
      const cart = await nailApi.addCartItem(prod.id, this.data.skuSheetSelectedId || undefined, 1, prod.image)
      this.setData({
        cartCount: cart.totalQty || 0,
        skuSheetOpen: false
      })
      setTabBarHidden(this, false)
      wx.showToast({ title: '已按档案手寸加购', icon: 'success' })
    } catch (err) {
      wx.showToast({ title: getFriendlyErrorMessage(err, '加购失败'), icon: 'none' })
    } finally {
      this._addingCart = false
    }
  },

  goCart() {
    wx.navigateTo({ url: '/pages/cart/cart' })
  },
  goCartPage() {
    this.goCart()
  },
  goMessagesPage() {
    wx.navigateTo({ url: '/pages/messages/messages' })
  },
  onShareAppMessage() {
    return {
      title: 'LUMI NAIL · 长沙非遗手工高定穿戴甲商城',
      path: '/pages/products/products'
    }
  },
  onShareTimeline() {
    return {
      title: 'LUMI NAIL · 手工高定穿戴甲当季上新'
    }
  }
})
