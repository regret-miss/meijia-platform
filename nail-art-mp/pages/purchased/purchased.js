import { nailStore } from '../../utils/mockData.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getNavMetrics } from '../../utils/layout.js'
import { navigateSmart, formatDateTime } from '../../utils/nailHelpers.js'

function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const ORD_ICONS = {
  back: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#141210" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 18 9 12 15 6"/></svg>`),
  close: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#141210" stroke-width="1.6" stroke-linecap="round"><line x1="6" y1="6" x2="18" y2="18"/><line x1="18" y1="6" x2="6" y2="18"/></svg>`),
  box: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A7843" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z"/><polyline points="3.27 6.96 12 12.01 20.73 6.96"/><line x1="12" y1="22.08" x2="12" y2="12"/></svg>`),
  emptyBox: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48" fill="none" stroke="#A68249" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M40 31V17a3 3 0 0 0-1.5-2.6l-13-7.5a3 3 0 0 0-3 0l-13 7.5A3 3 0 0 0 8 17v14a3 3 0 0 0 1.5 2.6l13 7.5a3 3 0 0 0 3 0l13-7.5A3 3 0 0 0 40 31z"/><polyline points="8.6 15.6 24 24.4 39.4 15.6"/><line x1="24" y1="41.5" x2="24" y2="24.4"/></svg>`),
  shield: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A7843" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/></svg>`),
  chevron: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A9287" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><polyline points="9 18 15 12 9 6"/></svg>`)
}

const AFTERSALE_LABELS = {
  APPLIED: '售后审核中',
  PROCESSING: '售后处理中',
  WAITING_CUSTOMER: '待补充凭证',
  RESOLVED: '售后已完成',
  REJECTED: '售后已驳回',
  CLOSED: '售后已关闭'
}

function resolveOrderMeta(o) {
  const os = o.orderStatus || 'PENDING_PAYMENT'
  const ps = o.paymentStatus || 'UNPAID'
  const fs = o.fulfillmentStatus || 'UNASSIGNED'
  const as = o.afterSaleStatus || 'NONE'
  let key = 'making'
  let text = '处理中'
  let tone = 'gold'
  if (os === 'CANCELLED') {
    key = 'done'
    text = '已取消'
    tone = 'muted'
  } else if (ps !== 'PAID' && ps !== 'PART_REFUNDED' && ps !== 'REFUNDED') {
    key = 'unpaid'
    text = '待支付'
    tone = 'warm'
  } else if (fs === 'SHIPPED') {
    key = 'shipping'
    text = '顺丰派送中'
    tone = 'gold'
  } else if (os === 'COMPLETED' || fs === 'RECEIVED') {
    key = 'done'
    text = '已签收完成'
    tone = 'muted'
  } else if (fs === 'IN_PRODUCTION') {
    key = 'making'
    text = '工坊精雕制作中'
    tone = 'gold'
  } else {
    key = 'making'
    text = '待工坊排期制作'
    tone = 'gold'
  }
  const asLabel = as !== 'NONE' ? (AFTERSALE_LABELS[as] || `售后(${as})`) : ''
  const canPay = os === 'PENDING_PAYMENT' && ps === 'UNPAID'
  const canCancel = os === 'PENDING_PAYMENT'
  const canConfirmReceive = fs === 'SHIPPED' && os !== 'CANCELLED'
  const canAfterSale = (os === 'CONFIRMED' || os === 'COMPLETED')
    && (fs === 'SHIPPED' || fs === 'RECEIVED')
    && (ps === 'PAID' || ps === 'PART_REFUNDED')
    && as === 'NONE'
  return { key, text, tone, asLabel, canPay, canCancel, canConfirmReceive, canAfterSale }
}

const nav = getNavMetrics()

Page({
  data: {
    navPaddingTop: nav.navPaddingTop,
    navBarHeight: nav.navBarHeight,
    icons: ORD_ICONS,
    activeFilter: 'all',
    filterTabs: [
      { key: 'all', label: '全部' },
      { key: 'unpaid', label: '待支付' },
      { key: 'making', label: '制作中' },
      { key: 'shipping', label: '派送中' },
      { key: 'done', label: '已完成' }
    ],
    loading: true,
    loadError: '',
    orders: [],
    filteredOrders: [],
    afterSaleCount: 0,
    // 订单详情抽屉（含制作进度 + 物流）
    detailModalVisible: false,
    detailLoading: false,
    detailOrder: null,
    detailItems: [],
    detailShipment: null,
    detailProduction: null,
    // 申请售后弹窗（支持真实图片凭证上传）
    afterSaleModalVisible: false,
    afterSaleOrderId: '',
    afterSaleOrderNo: '',
    afterSaleType: 'FULL_REFUND',
    afterSaleTypes: [
      { key: 'FULL_REFUND', label: '全额退款' },
      { key: 'REDO', label: '免费重做' },
      { key: 'PART_REFUND', label: '部分退款' }
    ],
    afterSaleReason: '',
    afterSaleEvidence: [],
    uploadingEvidence: false,
    afterSaleSubmitting: false,
    // 我的售后进度抽屉
    afterSaleListVisible: false,
    afterSaleList: [],
    afterSaleListLoading: false
  },

  onLoad(options) {
    if (options && options.filter) {
      const f = String(options.filter)
      if (f === 'aftersales') {
        this._openAfterSalesOnShow = true
      } else if (['all', 'unpaid', 'making', 'shipping', 'done'].includes(f)) {
        this.setData({ activeFilter: f })
      }
    }
  },

  onShow() {
    this.loadOrders()
    if (this._openAfterSalesOnShow) {
      this._openAfterSalesOnShow = false
      this.openMyAfterSales()
    }
  },

  async onPullDownRefresh() {
    await this.loadOrders()
    wx.stopPullDownRefresh()
  },

  async loadOrders() {
    this.setData({ loading: this.data.orders.length === 0, loadError: '' })
    try {
      const [list, afterSales] = await Promise.all([
        nailApi.listOrders(),
        nailApi.listMyAfterSales().catch(() => [])
      ])
      const defaultImg = (nailStore.products[0] && nailStore.products[0].image) || '/static/images/nail-1.jpg'
      const mapped = (Array.isArray(list) ? list : []).map((v) => {
        const o = v.order || v
        const meta = resolveOrderMeta(o)
        let snap = null
        let addrSnap = null
        try { snap = o.priceSnapshot ? JSON.parse(o.priceSnapshot) : null } catch (e) {}
        try { addrSnap = o.addressSnapshot ? JSON.parse(o.addressSnapshot) : null } catch (e) {}
        const firstLine = snap && Array.isArray(snap.items) && snap.items[0] ? snap.items[0] : null
        const totalQty = snap && Array.isArray(snap.items)
          ? snap.items.reduce((acc, it) => acc + (Number(it.quantity) || 1), 0)
          : 1
        const amountCent = o.totalAmount != null ? o.totalAmount : (o.itemAmount || 0)
        const pid = (firstLine && firstLine.productId) || (nailStore.products[0] && nailStore.products[0].id) || ''
        const matchedProd = (nailStore.products || []).find((p) => String(p.id) === String(pid))
        const coverImg = (firstLine && firstLine.imageUrl && resolveMediaUrl(firstLine.imageUrl))
          || (matchedProd && matchedProd.image)
          || defaultImg
        return {
          orderId: String(o.id),
          orderNo: o.shortNo || o.orderNo || String(o.id),
          fullOrderNo: o.orderNo || String(o.id),
          orderStatus: o.orderStatus || '',
          paymentStatus: o.paymentStatus || '',
          fulfillmentStatus: o.fulfillmentStatus || '',
          afterSaleStatus: o.afterSaleStatus || 'NONE',
          afterSaleLabel: meta.asLabel,
          statusKey: meta.key,
          statusTone: meta.tone,
          statusText: meta.asLabel ? `${meta.text} · ${meta.asLabel}` : meta.text,
          canPay: meta.canPay,
          canCancel: meta.canCancel,
          canConfirmReceive: meta.canConfirmReceive,
          canAfterSale: meta.canAfterSale,
          productId: String(pid),
          name: (firstLine && firstLine.name) || `高定穿戴甲订单 #${o.shortNo || o.id}`,
          spec: `共 ${totalQty} 件 · ${o.paymentStatus === 'PAID' ? '已支付' : (o.paymentStatus === 'REFUNDED' ? '已退款' : '待支付')}`,
          price: (Number(amountCent || 0) / 100).toFixed(2),
          totalAmountCent: amountCent,
          qty: totalQty,
          image: coverImg,
          createTime: formatDateTime(o.createTime, 'full'),
          recipient: (addrSnap && addrSnap.recipient) || '',
          phone: (addrSnap && addrSnap.phone) || '',
          address: (addrSnap && addrSnap.address) || '',
          expressInfo: addrSnap && addrSnap.address ? `收货地址：${addrSnap.address}` : `当前进度：${meta.text}`
        }
      })
      this.setData(
        {
          loading: false,
          loadError: '',
          orders: mapped,
          afterSaleCount: Array.isArray(afterSales) ? afterSales.length : 0
        },
        () => this.applyFilter()
      )
    } catch (e) {
      this.setData({
        loading: false,
        loadError: getFriendlyErrorMessage(e, '订单加载失败，请稍后重试'),
        orders: [],
        filteredOrders: []
      })
    }
  },

  retryOrders() {
    this.loadOrders()
  },

  goBack() {
    wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
  },

  goShop() {
    navigateSmart('/pages/products/products')
  },

  switchFilter(e) {
    const f = e.currentTarget.dataset.filter || e.currentTarget.dataset.key || 'all'
    if (f === this.data.activeFilter) return
    this.setData({ activeFilter: f }, () => this.applyFilter())
  },

  applyFilter() {
    const f = this.data.activeFilter
    const list = f === 'all' ? this.data.orders : this.data.orders.filter((o) => o.statusKey === f)
    this.setData({ filteredOrders: list })
  },

  openProduct(e) {
    const id = e.currentTarget.dataset.id
    if (id) wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
  },

  buyAgain(e) {
    this.openProduct(e)
  },

  openOrderConcierge(e) {
    const ds = (e && e.currentTarget && e.currentTarget.dataset) || {}
    const params = []
    if (ds.orderId) params.push(`orderId=${encodeURIComponent(ds.orderId)}`)
    if (ds.orderNo) params.push(`orderNo=${encodeURIComponent(ds.orderNo)}`)
    if (ds.status) params.push(`orderStatus=${encodeURIComponent(ds.status)}`)
    if (ds.name) params.push(`productName=${encodeURIComponent(ds.name)}`)
    if (ds.image) params.push(`productCover=${encodeURIComponent(ds.image)}`)
    wx.navigateTo({ url: `/pages/support/support?${params.join('&')}` })
  },

  goReviewInForum(e) {
    const { id, name, image } = (e && e.currentTarget && e.currentTarget.dataset) || {}
    nailStore.pendingPublishDraft = {
      title: name ? `上手实拍 · ${String(name).slice(0, 14)}` : '',
      content: name ? `刚收到「${name}」，贴合度与光泽都很惊艳，来给姐妹们晒个实拍！` : '',
      images: image ? [image] : [],
      linkedProductId: id ? String(id) : ''
    }
    wx.navigateTo({ url: '/pages/publish/publish' })
  },

  async openOrderDetail(e) {
    const orderId = String(e.currentTarget.dataset.orderId || '')
    const base = this.data.orders.find((o) => o.orderId === orderId)
    if (!base) return
    this.setData({
      detailModalVisible: true,
      detailLoading: true,
      detailOrder: base,
      detailItems: [],
      detailShipment: null,
      detailProduction: null
    })
    try {
      const [detail, shipment, production] = await Promise.all([
        nailApi.getOrderDetail(orderId).catch(() => null),
        nailApi.getOrderShipment(orderId).catch(() => null),
        nailApi.getOrderProduction(orderId).catch(() => null)
      ])
      const items = (detail && detail.items ? detail.items : []).map((it) => ({
        id: String(it.id),
        name: it.name,
        quantity: it.quantity || 1,
        unitPriceStr: ((it.unitAmount || 0) / 100).toFixed(2),
        amountStr: ((it.amount || 0) / 100).toFixed(2)
      }))
      this.setData({
        detailItems: items,
        detailShipment: shipment || null,
        detailProduction: production || null,
        detailLoading: false
      })
    } catch (err) {
      this.setData({ detailLoading: false })
    }
  },

  closeDetailModal() {
    this.setData({ detailModalVisible: false })
  },

  noop() {},

  async payOrderNow(e) {
    if (this._orderActionBusy) return
    const orderId = String(e.currentTarget.dataset.orderId || '')
    if (!orderId) return
    this._orderActionBusy = true
    wx.showLoading({ title: '支付中...' })
    try {
      await nailApi.mockPayOrder(orderId)
      wx.hideLoading()
      wx.showToast({ title: '支付成功', icon: 'success' })
      this.setData({ detailModalVisible: false })
      this.loadOrders()
    } catch (err) {
      wx.hideLoading()
      wx.showToast({ title: getFriendlyErrorMessage(err, '支付失败'), icon: 'none' })
    } finally {
      this._orderActionBusy = false
    }
  },

  handleCancelOrder(e) {
    if (this._orderActionBusy) return
    const orderId = String(e.currentTarget.dataset.orderId || '')
    if (!orderId) return
    wx.showModal({
      title: '取消订单',
      content: '确认要取消该待支付订单吗？',
      confirmText: '确认取消',
      success: async (res) => {
        if (!res.confirm) return
        this._orderActionBusy = true
        wx.showLoading({ title: '取消中...' })
        try {
          await nailApi.cancelOrder(orderId, '买家在小程序主动取消')
          wx.hideLoading()
          wx.showToast({ title: '订单已取消', icon: 'success' })
          this.setData({ detailModalVisible: false })
          this.loadOrders()
        } catch (err) {
          wx.hideLoading()
          wx.showToast({ title: getFriendlyErrorMessage(err, '取消失败'), icon: 'none' })
        } finally {
          this._orderActionBusy = false
        }
      }
    })
  },

  handleConfirmReceive(e) {
    if (this._orderActionBusy) return
    const orderId = String(e.currentTarget.dataset.orderId || '')
    if (!orderId) return
    wx.showModal({
      title: '确认收货',
      content: '确认已收到穿戴甲包裹并验收无误吗？',
      confirmText: '确认收货',
      success: async (res) => {
        if (!res.confirm) return
        this._orderActionBusy = true
        wx.showLoading({ title: '提交中...' })
        try {
          await nailApi.confirmReceiveOrder(orderId)
          wx.hideLoading()
          wx.showToast({ title: '已确认收货', icon: 'success' })
          this.setData({ detailModalVisible: false })
          this.loadOrders()
        } catch (err) {
          wx.hideLoading()
          wx.showToast({ title: getFriendlyErrorMessage(err, '确认收货失败'), icon: 'none' })
        } finally {
          this._orderActionBusy = false
        }
      }
    })
  },

  openAfterSaleModal(e) {
    const orderId = String(e.currentTarget.dataset.orderId || '')
    const target = this.data.orders.find((o) => o.orderId === orderId)
    if (!target) return
    this.setData({
      detailModalVisible: false,
      afterSaleModalVisible: true,
      afterSaleOrderId: target.orderId,
      afterSaleOrderNo: target.orderNo,
      afterSaleType: 'FULL_REFUND',
      afterSaleReason: '',
      afterSaleEvidence: []
    })
  },

  closeAfterSaleModal() {
    this.setData({ afterSaleModalVisible: false })
  },

  selectAfterSaleType(e) {
    this.setData({ afterSaleType: e.currentTarget.dataset.type || 'FULL_REFUND' })
  },

  onAfterSaleReasonInput(e) {
    this.setData({ afterSaleReason: e.detail.value })
  },

  chooseAfterSaleEvidence() {
    if (this.data.uploadingEvidence) return
    const remain = Math.max(1, 3 - (this.data.afterSaleEvidence || []).length)
    wx.chooseImage({
      count: remain,
      sizeType: ['compressed'],
      success: async (res) => {
        const paths = (res && res.tempFilePaths) || []
        if (!paths.length) return
        this.setData({ uploadingEvidence: true })
        wx.showLoading({ title: '上传凭证中...' })
        const added = []
        for (const p of paths) {
          try {
            const uploaded = await nailApi.uploadAfterSaleEvidence(p)
            added.push({
              localPath: p,
              fileKey: uploaded.fileKey,
              mediaType: uploaded.mediaType || 'image/jpeg'
            })
          } catch (err) {
            wx.showToast({ title: getFriendlyErrorMessage(err, '部分凭证上传失败'), icon: 'none' })
          }
        }
        wx.hideLoading()
        this.setData({
          uploadingEvidence: false,
          afterSaleEvidence: (this.data.afterSaleEvidence || []).concat(added).slice(0, 3)
        })
      }
    })
  },

  removeAfterSaleEvidence(e) {
    const idx = Number(e.currentTarget.dataset.idx)
    const next = (this.data.afterSaleEvidence || []).slice()
    next.splice(idx, 1)
    this.setData({ afterSaleEvidence: next })
  },

  async submitAfterSale() {
    const reason = (this.data.afterSaleReason || '').trim()
    if (!reason) {
      wx.showToast({ title: '请填写售后说明', icon: 'none' })
      return
    }
    if (this.data.afterSaleSubmitting) return
    this.setData({ afterSaleSubmitting: true })
    wx.showLoading({ title: '提交售后中...' })
    try {
      const orderId = this.data.afterSaleOrderId
      const type = this.data.afterSaleType
      let items = []
      if (type !== 'FULL_REFUND') {
        const detail = await nailApi.getOrderDetail(orderId)
        items = ((detail && detail.items) || []).map((it) => ({
          orderItemId: String(it.id),
          quantity: it.quantity || 1,
          amount: it.amount || 0
        }))
      }
      const evidence = (this.data.afterSaleEvidence || []).map((ev) => ({
        fileKey: ev.fileKey,
        mediaType: ev.mediaType
      }))
      await nailApi.applyAfterSale({
        orderId: String(orderId),
        type,
        reason,
        items,
        evidence
      })
      wx.hideLoading()
      wx.showToast({ title: '售后申请已提交', icon: 'success' })
      this.setData({ afterSaleModalVisible: false })
      this.loadOrders()
    } catch (err) {
      wx.hideLoading()
      wx.showToast({ title: getFriendlyErrorMessage(err, '售后提交失败'), icon: 'none' })
    } finally {
      this.setData({ afterSaleSubmitting: false })
    }
  },

  async openMyAfterSales() {
    this.setData({ afterSaleListVisible: true, afterSaleListLoading: true })
    try {
      const list = await nailApi.listMyAfterSales()
      const typeLabel = { FULL_REFUND: '全额退款', REDO: '免费重做', PART_REFUND: '部分退款' }
      const mapped = (Array.isArray(list) ? list : []).map((a) => ({
        id: String(a.id),
        afterSaleNo: a.afterSaleNo || String(a.id),
        orderId: String(a.orderId || ''),
        typeLabel: typeLabel[a.type] || a.type || '售后',
        status: a.status || 'APPLIED',
        statusText: AFTERSALE_LABELS[a.status] || a.status || '处理中',
        canSupplement: a.status === 'WAITING_CUSTOMER' || a.status === 'APPLIED',
        reason: a.reason || '',
        createTime: formatDateTime(a.createTime, 'full')
      }))
      this.setData({ afterSaleList: mapped, afterSaleListLoading: false })
    } catch (err) {
      this.setData({ afterSaleList: [], afterSaleListLoading: false })
      wx.showToast({ title: getFriendlyErrorMessage(err, '售后记录加载失败'), icon: 'none' })
    }
  },

  closeMyAfterSales() {
    this.setData({ afterSaleListVisible: false })
  },

  supplementAfterSaleEvidence(e) {
    const afterSaleId = String(e.currentTarget.dataset.id || '')
    if (!afterSaleId) return
    wx.chooseImage({
      count: 1,
      sizeType: ['compressed'],
      success: async (res) => {
        const localPath = res && res.tempFilePaths && res.tempFilePaths[0]
        if (!localPath) return
        wx.showLoading({ title: '补传凭证中...' })
        try {
          const uploaded = await nailApi.uploadAfterSaleEvidence(localPath)
          await nailApi.addAfterSaleEvidence(afterSaleId, uploaded.fileKey, uploaded.mediaType || 'image/jpeg')
          wx.hideLoading()
          wx.showToast({ title: '凭证补传成功', icon: 'success' })
          this.openMyAfterSales()
        } catch (err) {
          wx.hideLoading()
          wx.showToast({ title: getFriendlyErrorMessage(err, '凭证补传失败'), icon: 'none' })
        }
      }
    })
  }
})
