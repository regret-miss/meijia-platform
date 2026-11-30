import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getNavMetrics } from '../../utils/layout.js'
import { navigateSmart, isValidCnPhone, pickWeChatAddress } from '../../utils/nailHelpers.js'

const PLACEHOLDER_ADDRESS = '湖南 · 长沙市岳麓区梅溪湖文化艺术街区'
const navMetrics = getNavMetrics()

function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const BAG_ICONS = {
  back: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#171513" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 18 9 12 15 6"/></svg>`),
  trash: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#7A7268" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round"><polyline points="3 6 5 6 21 6"/><path d="M8 6V4a1 1 0 0 1 1-1h6a1 1 0 0 1 1 1v2"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/></svg>`),
  close: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#9B9286" stroke-width="1.8" stroke-linecap="round"><path d="M5.5 5.5l9 9M14.5 5.5l-9 9"/></svg>`),
  checkGold: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#F5DFAF" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><polyline points="4.5 10.5 8.2 14.2 15.8 6.4"/></svg>`),
  spark: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9C7A42" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l2.2 6.2L20.5 11.5l-6.3 2.3L12 20l-2.2-6.2L3.5 11.5l6.3-2.3L12 3z"/></svg>`),
  pin: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9C7A42" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M12 21s-6.5-5.3-6.5-10.8a6.5 6.5 0 1 1 13 0C18.5 15.7 12 21 12 21z"/><circle cx="12" cy="10.2" r="2.2"/></svg>`),
  ruler: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9C7A42" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="8" width="18" height="8" rx="2"/><line x1="7" y1="8" x2="7" y2="11.5"/><line x1="11" y1="8" x2="11" y2="12.5"/><line x1="15" y1="8" x2="15" y2="11.5"/></svg>`),
  bag: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 36 36" fill="none" stroke="#9C7A42" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M8.5 13h19l1.8 16.5a2 2 0 0 1-2 2.2H8.7a2 2 0 0 1-2-2.2L8.5 13z"/><path d="M13 13V10.5a5 5 0 0 1 10 0V13"/></svg>`)
}

function splitPrice(cent) {
  const str = ((Number(cent) || 0) / 100).toFixed(2)
  const parts = str.split('.')
  return { full: str, intPart: parts[0], decPart: `.${parts[1]}` }
}

Page({
  data: {
    navPaddingTop: navMetrics.navPaddingTop,
    navBarHeight: navMetrics.navBarHeight,
    headerTopPx: navMetrics.headerTopPx,
    svg: UI_SVGS,
    icons: BAG_ICONS,
    loading: true,
    loadError: '',
    cartItems: [],
    allChecked: true,
    checkedCount: 0,
    totalCount: 0,
    totalPriceStr: '0.00',
    totalInt: '0',
    totalDec: '.00',
    userAddress: '',
    recipient: '',
    phone: '',
    nailSize: 'M码 (16/12/13/12/9mm)',
    submitting: false
  },

  onShow() {
    this.syncCart()
    if (nailStore.selectedAddress && nailStore.selectedAddress.address) {
      this.setData({
        recipient: nailStore.selectedAddress.recipient || this.data.recipient,
        phone: nailStore.selectedAddress.phone || this.data.phone,
        userAddress: nailStore.selectedAddress.address
      })
    }
    nailApi.getProfile()
      .then((p) => {
        if (p) {
          const rawAddr = (p.address || '').trim()
          const picked = nailStore.selectedAddress
          this.setData({
            userAddress: (picked && picked.address) || (rawAddr === PLACEHOLDER_ADDRESS ? '' : rawAddr),
            recipient: (picked && picked.recipient) || (p.nickname || '').trim(),
            phone: (picked && picked.phone) || (p.phone || '').trim(),
            nailSize: p.nailSize || this.data.nailSize
          })
        }
      })
      .catch(() => {})
  },

  onUnload() {
    if (this._navTimer) {
      clearTimeout(this._navTimer)
      this._navTimer = null
    }
  },

  applyCartSummary(summary) {
    const items = ((summary && summary.items) || []).map((c) => {
      const p = splitPrice(c.priceCent || 0)
      return {
        id: c.id,
        productId: c.productId,
        skuId: c.skuId,
        name: c.productName,
        spec: c.skuName || '手工定制',
        price: (c.priceCent || 0) / 100,
        priceStr: p.full,
        priceInt: p.intPart,
        priceDec: p.decPart,
        image: resolveMediaUrl(c.imageUrl) || '/static/images/nail-1.jpg',
        qty: c.qty,
        checked: c.checked
      }
    })
    const checkedCount = items.reduce((acc, it) => acc + (it.checked ? Number(it.qty || 1) : 0), 0)
    const totalCount = items.reduce((acc, it) => acc + Number(it.qty || 1), 0)
    const total = splitPrice((summary && summary.checkedAmountCent) || 0)
    this.setData({
      cartItems: items,
      allChecked: !!(summary && summary.allChecked),
      checkedCount,
      totalCount,
      totalPriceStr: total.full,
      totalInt: total.intPart,
      totalDec: total.decPart
    })
  },

  async syncCart() {
    this.setData({ loading: this.data.cartItems.length === 0, loadError: '' })
    try {
      const summary = await nailApi.getCart()
      this.applyCartSummary(summary)
      this.setData({ loading: false, loadError: '' })
    } catch (e) {
      const msg = getFriendlyErrorMessage(e, '购物袋加载失败')
      this.setData({ loading: false, loadError: msg })
      wx.showToast({ title: msg, icon: 'none' })
    }
  },

  retryCart() {
    this.syncCart()
  },

  goBack() {
    wx.navigateBack({
      fail: () => navigateSmart('/pages/products/products')
    })
  },

  openAddressBook() {
    wx.navigateTo({ url: '/pages/address-book/address-book?mode=select' })
  },

  goEditAddress() {
    wx.navigateTo({ url: '/pages/user-edit/user-edit' })
  },

  async importWeChatAddress() {
    try {
      const picked = await pickWeChatAddress()
      this.setData({
        recipient: picked.recipient || this.data.recipient,
        phone: picked.phone || this.data.phone,
        userAddress: picked.address || this.data.userAddress
      })
      const p = await nailApi.getProfile().catch(() => null)
      if (p) {
        await nailApi.updateProfile({
          nickname: p.nickname,
          avatarUrl: p.avatarUrl,
          gender: p.gender,
          phone: picked.phone || p.phone,
          address: picked.address || p.address,
          bio: p.bio,
          nailSize: p.nailSize,
          preferredShape: p.preferredShape,
          skinTone: p.skinTone
        }).catch(() => {})
      }
      wx.showToast({ title: '已导入微信收货地址', icon: 'success' })
    } catch (e) {
      if (e && e.message === 'CANCELLED') return
      wx.showToast({ title: (e && e.message) || '导入失败，请手动填写', icon: 'none' })
    }
  },

  showDeliveryInfo() {
    wx.showModal({
      title: 'LUMI ATELIER 高定礼遇',
      content: '纯手工穿戴甲下单后 24–48 小时内由长沙非遗工坊按你的手寸档案完成精雕封层并发出，默认顺丰防震礼盒包邮，随盒附赠果冻胶与卸甲工具包，签收 7 日内支持手寸微调重做。',
      showCancel: false,
      confirmText: '知道了'
    })
  },

  async toggleItemCheck(e) {
    if (this._mutating) return
    const id = e.currentTarget.dataset.id
    const target = this.data.cartItems.find((c) => String(c.id) === String(id) || String(c.productId) === String(id))
    if (!target) return
    this._mutating = true
    try {
      const summary = await nailApi.updateCartItem(target.id, target.qty, !target.checked)
      this.applyCartSummary(summary)
    } catch (err) {
      wx.showToast({ title: getFriendlyErrorMessage(err, '更新勾选状态失败'), icon: 'none' })
    } finally {
      this._mutating = false
    }
  },

  async toggleAllCheck() {
    if (this._mutating || this.data.cartItems.length === 0) return
    this._mutating = true
    try {
      const summary = await nailApi.checkAllCart(!this.data.allChecked)
      this.applyCartSummary(summary)
    } catch (err) {
      wx.showToast({ title: getFriendlyErrorMessage(err, '全选操作失败'), icon: 'none' })
    } finally {
      this._mutating = false
    }
  },

  removeSingleItem(e) {
    if (this._mutating) return
    const id = e.currentTarget.dataset.id
    const target = this.data.cartItems.find((c) => String(c.id) === String(id))
    if (!target) return
    wx.showModal({
      title: '移出购物袋',
      content: `确认将「${target.name}」移出购物袋吗？`,
      confirmText: '移出',
      success: async (res) => {
        if (!res.confirm) return
        this._mutating = true
        try {
          const summary = await nailApi.removeCartItem(target.id)
          this.applyCartSummary(summary)
          wx.showToast({ title: '已移出购物袋', icon: 'none' })
        } catch (err) {
          wx.showToast({ title: getFriendlyErrorMessage(err, '移除失败'), icon: 'none' })
        } finally {
          this._mutating = false
        }
      }
    })
  },

  async minusItem(e) {
    if (this._mutating) return
    const id = e.currentTarget.dataset.id
    const target = this.data.cartItems.find((c) => String(c.id) === String(id) || String(c.productId) === String(id))
    if (!target) return
    if (target.qty <= 1) {
      this.removeSingleItem({ currentTarget: { dataset: { id: target.id } } })
      return
    }
    this._mutating = true
    try {
      const summary = await nailApi.updateCartItem(target.id, target.qty - 1, target.checked)
      this.applyCartSummary(summary)
    } catch (err) {
      wx.showToast({ title: getFriendlyErrorMessage(err, '更新数量失败'), icon: 'none' })
    } finally {
      this._mutating = false
    }
  },

  async plusItem(e) {
    if (this._mutating) return
    const id = e.currentTarget.dataset.id
    const target = this.data.cartItems.find((c) => String(c.id) === String(id) || String(c.productId) === String(id))
    if (!target) return
    if (target.qty >= 20) {
      wx.showToast({ title: '单款最多加购 20 件', icon: 'none' })
      return
    }
    this._mutating = true
    try {
      const summary = await nailApi.updateCartItem(target.id, target.qty + 1, target.checked)
      this.applyCartSummary(summary)
    } catch (err) {
      wx.showToast({ title: getFriendlyErrorMessage(err, '更新数量失败'), icon: 'none' })
    } finally {
      this._mutating = false
    }
  },

  clearCart() {
    if (this.data.cartItems.length === 0 || this._mutating) return
    wx.showModal({
      title: '清空购物袋',
      content: '确认移除购物袋中的全部穿戴甲款式吗？',
      confirmText: '确认清空',
      success: async (res) => {
        if (!res.confirm) return
        this._mutating = true
        try {
          const summary = await nailApi.clearCart()
          this.applyCartSummary(summary)
          wx.showToast({ title: '已清空购物袋', icon: 'none' })
        } catch (err) {
          wx.showToast({ title: getFriendlyErrorMessage(err, '清空失败'), icon: 'none' })
        } finally {
          this._mutating = false
        }
      }
    })
  },

  openProductDetail(e) {
    const id = e.currentTarget.dataset.id
    nailStore.currentDetailProductId = id
    wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
  },

  goShop() {
    navigateSmart('/pages/products/products')
  },

  goAiStudio() {
    navigateSmart('/pages/ai/ai')
  },

  handleCheckout() {
    const checked = this.data.cartItems.filter((c) => c.checked)
    if (checked.length === 0) {
      wx.showToast({ title: '请先勾选要结算的穿戴甲', icon: 'none' })
      return
    }
    if (this.data.submitting) return

    const recipient = String(this.data.recipient || '').trim()
    const phone = String(this.data.phone || '').trim()
    const address = String(this.data.userAddress || '').trim()
    if (!address || !isValidCnPhone(phone)) {
      wx.showModal({
        title: '请先完善收货信息',
        content: !address
          ? '尚未填写收货地址，请先一键导入微信地址或在个人档案中补充。'
          : '尚未填写有效的 11 位联系电话，无法接收顺丰发货通知。',
        confirmText: '去完善',
        cancelText: '微信导入',
        success: (m) => {
          if (m.confirm) this.goEditAddress()
          else this.importWeChatAddress()
        }
      })
      return
    }

    wx.showModal({
      title: '确认提交高定订单并支付',
      content: `共 ${checked.length} 款（${this.data.checkedCount} 件），合计 ¥${this.data.totalPriceStr}\n手寸档案：${this.data.nailSize}\n收货人：${recipient || '买家'} ${phone}\n地址：${address}`,
      confirmText: '立即支付',
      success: async (res) => {
        if (!res.confirm) return
        this.setData({ submitting: true })
        wx.showLoading({ title: '下单支付中...' })
        try {
          const order = await nailApi.checkoutCart({
            recipient: recipient || '买家',
            phone,
            address,
            mockPayNow: true
          })
          wx.hideLoading()
          wx.showToast({
            title: order.paymentStatus === 'PAID' ? '支付成功，工坊已接单' : '订单已提交',
            icon: 'success'
          })
          this.syncCart()
          this._navTimer = setTimeout(() => {
            wx.navigateTo({ url: '/pages/purchased/purchased' })
          }, 600)
        } catch (err) {
          wx.hideLoading()
          wx.showToast({ title: getFriendlyErrorMessage(err, '下单失败'), icon: 'none' })
        } finally {
          this.setData({ submitting: false })
        }
      }
    })
  }
})
