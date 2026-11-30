import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getNavMetrics } from '../../utils/layout.js'
import { navigateSmart, showNailMeasureGuide } from '../../utils/nailHelpers.js'

const navMetrics = getNavMetrics()

Page({
  data: {
    navPaddingTop: navMetrics.navPaddingTop,
    navBarHeight: navMetrics.navBarHeight,
    svg: UI_SVGS,
    product: null,
    gallery: [],
    currentSlide: 0,
    skus: [],
    selectedSkuId: '',
    selectedSkuName: '',
    selectedStock: 0,
    shortName: '',
    priceStr: '0.00',
    qty: 1,
    cartCount: 0,
    isWished: false,
    userNailSize: 'M码 (16/12/13/12/9mm)',
    userShape: '杏仁甲',
    matchedSizeHint: '',
    userAddress: '',
    deliveryEtaText: '长沙非遗工坊 48 小时内手绘发出 · 顺丰包邮'
  },

  onLoad(options) {
    try {
      wx.showShareMenu({ withShareTicket: true, menus: ['shareAppMessage', 'shareTimeline'] })
    } catch (e) {}
    const id = (options && options.id) || nailStore.currentDetailProductId || (nailStore.products[0] && nailStore.products[0].id) || ''
    this._productId = id
    if (id) this.loadProduct(id)
  },

  onShow() {
    this.syncProfileAndCart()
  },

  onUnload() {
    if (this._cartNavTimer) {
      clearTimeout(this._cartNavTimer)
      this._cartNavTimer = null
    }
  },

  syncProfileAndCart() {
    nailApi.getProfile()
      .then((p) => {
        if (p) {
          const rawAddr = (p.address || '').trim()
          const cleanAddr = rawAddr === '湖南 · 长沙市岳麓区梅溪湖文化艺术街区' ? '' : rawAddr
          this.setData({
            userAddress: cleanAddr,
            userNailSize: p.nailSize || this.data.userNailSize,
            userShape: p.preferredShape || this.data.userShape
          })
          this.autoMatchSkuByProfile(this.data.skus, p)
        }
      })
      .catch(() => {})
    nailApi.getCart()
      .then((cart) => {
        if (cart) this.setData({ cartCount: Number(cart.totalQty || 0) })
      })
      .catch(() => {})
  },

  autoMatchSkuByProfile(skus, profile) {
    if (!Array.isArray(skus) || skus.length === 0 || !profile) return
    const pref = `${profile.preferredShape || ''} ${profile.nailSize || ''}`
    let matched = null
    if (/芭蕾|长|18mm/.test(pref)) {
      matched = skus.find((s) => /加长|长款/.test(s.name || ''))
    } else if (/短|XS|S码/.test(pref)) {
      matched = skus.find((s) => /标准|短款/.test(s.name || ''))
    }
    if (matched) {
      this.setData({
        selectedSkuId: String(matched.skuId),
        selectedSkuName: matched.name,
        selectedStock: matched.stockQuantity,
        priceStr: ((matched.priceCent || 0) / 100).toFixed(2),
        'product.price': (matched.priceCent || 0) / 100,
        'product.priceCent': matched.priceCent,
        matchedSizeHint: `已按档案匹配：${profile.nailSize || 'M码'} · ${matched.name}`
      })
    } else {
      this.setData({
        matchedSizeHint: `下单将按你的手寸档案制作：${profile.nailSize || 'M码'}`
      })
    }
  },

  buildGallery(cover, prodIndex = 0) {
    const extras = ['/static/images/nail-1.jpg', '/static/images/nail-2.jpg', '/static/images/nail-3.jpg']
    const list = [cover]
    extras.forEach((img, idx) => {
      if (img !== cover && list.length < 3 && (idx + prodIndex) % 2 === 0) {
        list.push(img)
      }
    })
    if (list.length < 2) {
      const next = extras.find((e) => e !== cover)
      if (next) list.push(next)
    }
    return list
  },

  async loadProduct(id) {
    const localIdx = (nailStore.products || []).findIndex((p) => String(p.id) === String(id))
    const localProd = localIdx >= 0 ? nailStore.products[localIdx] : nailStore.products[0]
    if (localProd) {
      this.setData({
        product: localProd,
        gallery: this.buildGallery(localProd.image || '/static/images/nail-1.jpg', Math.max(0, localIdx)),
        currentSlide: 0,
        shortName: localProd.name.split(' · ')[0] || localProd.name,
        priceStr: Number(localProd.price || 0).toFixed(2)
      })
    }

    if (/^\d+$/.test(String(id))) {
      try {
        const detail = await nailApi.getProductDetail(id)
        if (detail && detail.product) {
          const skus = (detail.skus || []).map((s) => ({
            ...s,
            skuIdStr: String(s.skuId),
            priceStr: ((s.priceCent || 0) / 100).toFixed(2)
          }))
          const firstSku = skus[0]
          const priceYuan = firstSku ? firstSku.priceCent / 100 : detail.product.minPriceCent / 100
          const cover = resolveMediaUrl(detail.product.coverUrl) || (localProd && localProd.image) || '/static/images/nail-1.jpg'
          const merged = {
            ...(localProd || {}),
            id: String(detail.product.productId),
            name: detail.product.name,
            subtitle: detail.product.description || '纯手工高定穿戴甲 · 赠果冻胶工具包',
            price: priceYuan,
            priceCent: firstSku ? firstSku.priceCent : detail.product.minPriceCent,
            image: cover,
            shape: (localProd && localProd.shape) || '杏仁甲',
            lengthLabel: (localProd && localProd.lengthLabel) || '中长款 (16mm)',
            commentCount: (localProd && localProd.commentCount) || 32
          }
          this.setData({
            product: merged,
            gallery: this.buildGallery(cover, Math.max(0, localIdx)),
            skus,
            selectedSkuId: firstSku ? String(firstSku.skuId) : '',
            selectedSkuName: firstSku ? firstSku.name : '',
            selectedStock: firstSku ? firstSku.stockQuantity : 0,
            shortName: merged.name.split(' · ')[0] || merged.name,
            priceStr: priceYuan.toFixed(2)
          })
          this.syncProfileAndCart()
          nailApi.checkFavorite(merged.id).then((r) => this.setData({ isWished: !!(r && r.favored) })).catch(() => {})
          nailApi.recordHistory({
            historyType: 'VIEW',
            productId: merged.id,
            title: merged.name,
            coverUrl: merged.image,
            priceCent: merged.priceCent,
            shapeLabel: merged.shape || '杏仁甲'
          }).catch(() => {})
        }
      } catch (e) {
        wx.showToast({ title: getFriendlyErrorMessage(e, '商品详情加载失败'), icon: 'none' })
      }
    }
  },

  onGalleryChange(e) {
    this.setData({ currentSlide: e.detail.current || 0 })
  },

  selectSku(e) {
    const skuId = String(e.currentTarget.dataset.id)
    const sku = (this.data.skus || []).find((s) => String(s.skuId) === skuId)
    if (!sku) return
    this.setData({
      selectedSkuId: skuId,
      selectedSkuName: sku.name,
      selectedStock: sku.stockQuantity,
      priceStr: ((sku.priceCent || 0) / 100).toFixed(2),
      'product.price': (sku.priceCent || 0) / 100,
      'product.priceCent': sku.priceCent
    })
  },

  openMeasureGuide() {
    showNailMeasureGuide()
  },

  goEditAddress() {
    wx.navigateTo({ url: '/pages/user-edit/user-edit' })
  },

  goCartPage() {
    wx.navigateTo({ url: '/pages/cart/cart' })
  },

  goAiRedesign() {
    const p = this.data.product
    if (!p) return
    nailStore.pendingAiDraft = {
      prompt: `参考「${p.name}」进行个性化改款，保留高级工艺与光泽，适配我的肤色`,
      refImage: p.image,
      refSourceLabel: `商城款：${this.data.shortName || p.name}`,
      shape: p.shape || ''
    }
    navigateSmart('/pages/ai/ai')
  },

  goBack() {
    wx.navigateBack({
      fail: () => navigateSmart('/pages/products/products')
    })
  },

  async toggleWish() {
    if (this._togglingWish) return
    const prod = this.data.product
    if (!prod) return
    this._togglingWish = true
    try {
      const res = await nailApi.toggleFavorite({
        targetId: prod.id,
        title: prod.name,
        subtitle: prod.subtitle,
        coverUrl: prod.image,
        priceCent: prod.priceCent || Math.round(prod.price * 100)
      })
      const isWished = !!(res && res.favored)
      this.setData({ isWished })
      wx.showToast({ title: isWished ? '已收藏该款式' : '已取消收藏', icon: 'none' })
    } catch (e) {
      wx.showToast({ title: getFriendlyErrorMessage(e, '收藏操作失败'), icon: 'none' })
    } finally {
      this._togglingWish = false
    }
  },

  previewProductImage() {
    const list = this.data.gallery && this.data.gallery.length ? this.data.gallery : (this.data.product ? [this.data.product.image] : [])
    if (list.length) {
      wx.previewImage({ urls: list, current: list[this.data.currentSlide] || list[0] })
    }
  },

  showDeliveryInfo() {
    wx.showModal({
      title: '手工定制与履约说明',
      content: '纯手工手绘穿戴甲下单后 24-48 小时内由长沙非遗工坊按你的手寸档案完成制作、封层质检并发出，默认顺丰防震礼盒包邮，随盒附赠果冻胶、酒精棉片、搓条与卸甲棒。',
      showCancel: false,
      confirmText: '知道了'
    })
  },

  showCareGuide() {
    wx.showModal({
      title: '穿戴甲佩戴与保养指南',
      content: '1. 酒精棉片清洁本甲油脂并擦干；\n2. 选择贴合甲床弧度的果冻胶轻压排空；\n3. 贴合甲片后用力按压 30 秒，3 小时内尽量少碰温水；\n4. 卸除时温水浸泡 3 分钟，用橘木棒沿边缘轻撬即可反复佩戴。',
      showCancel: false,
      confirmText: '收下指南'
    })
  },

  minusQty() {
    if (this.data.qty <= 1) return
    this.setData({ qty: this.data.qty - 1 })
  },

  plusQty() {
    const maxStock = Number(this.data.selectedStock || 0)
    if (this.data.skus && this.data.skus.length > 0 && maxStock > 0 && this.data.qty >= maxStock) {
      wx.showToast({ title: `当前规格仅剩 ${maxStock} 件`, icon: 'none' })
      return
    }
    this.setData({ qty: this.data.qty + 1 })
  },

  goForumComment() {
    if (!this.data.product) return
    const q = encodeURIComponent(this.data.shortName || '')
    wx.navigateTo({ url: `/pages/forum-search/forum-search?q=${q}` })
  },

  openSupportConcierge() {
    const prod = this.data.product || {}
    const params = []
    if (prod.name || this.data.shortName) {
      params.push(`productName=${encodeURIComponent(prod.name || this.data.shortName)}`)
    }
    if (this.data.priceStr && this.data.priceStr !== '0.00') {
      params.push(`productPrice=${encodeURIComponent(this.data.priceStr)}`)
    }
    if (prod.image) {
      params.push(`productCover=${encodeURIComponent(prod.image)}`)
    }
    const qs = params.length ? `?${params.join('&')}` : ''
    wx.navigateTo({ url: `/pages/support/support${qs}` })
  },

  async addToCartOnly() {
    if (this._addingCart) return
    const prod = this.data.product
    if (!prod) return
    if (this.data.skus && this.data.skus.length > 0 && Number(this.data.selectedStock || 0) <= 0) {
      wx.showToast({ title: '当前规格暂时缺货，请切换其他规格', icon: 'none' })
      return
    }
    this._addingCart = true
    try {
      const cart = await nailApi.addCartItem(prod.id, this.data.selectedSkuId || undefined, this.data.qty, prod.image)
      this.setData({ cartCount: Number((cart && cart.totalQty) || (this.data.cartCount + this.data.qty)) })
      wx.showToast({ title: '已加入购物车', icon: 'success' })
    } catch (e) {
      wx.showToast({ title: getFriendlyErrorMessage(e, '加购失败'), icon: 'none' })
    } finally {
      this._addingCart = false
    }
  },

  async buyNow() {
    if (this._addingCart) return
    const prod = this.data.product
    if (!prod) return
    if (this.data.skus && this.data.skus.length > 0 && Number(this.data.selectedStock || 0) <= 0) {
      wx.showToast({ title: '当前规格暂时缺货，请切换其他规格', icon: 'none' })
      return
    }
    this._addingCart = true
    try {
      await nailApi.addCartItem(prod.id, this.data.selectedSkuId || undefined, this.data.qty, prod.image)
      wx.navigateTo({ url: '/pages/cart/cart' })
    } catch (e) {
      wx.showToast({ title: getFriendlyErrorMessage(e, '提交失败'), icon: 'none' })
    } finally {
      this._addingCart = false
    }
  },

  addToCartAndGo() {
    this.buyNow()
  },

  onShareAppMessage() {
    const p = this.data.product
    return {
      title: p ? `${p.name} · ¥${this.data.priceStr} 手工高定穿戴甲` : 'LUMI NAIL · 手工高定穿戴甲',
      path: p ? `/pages/product-detail/product-detail?id=${p.id}` : '/pages/products/products',
      imageUrl: p ? p.image : undefined
    }
  },
  onShareTimeline() {
    const p = this.data.product
    return {
      title: p ? `${p.name} · ¥${this.data.priceStr}` : 'LUMI NAIL · 手工高定穿戴甲',
      query: p ? `id=${p.id}` : '',
      imageUrl: p ? p.image : undefined
    }
  }
})
