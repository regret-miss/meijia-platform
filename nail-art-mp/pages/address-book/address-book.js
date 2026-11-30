import { nailStore } from '../../utils/mockData.js'
import { nailApi, getFriendlyErrorMessage } from '../../utils/api.js'
import { getNavMetrics } from '../../utils/layout.js'
import { isValidCnPhone, pickWeChatAddress } from '../../utils/nailHelpers.js'

const navMetrics = getNavMetrics()

function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const ADDR_ICONS = {
  back: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#171513" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 18 9 12 15 6"/></svg>`),
  pin: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none" stroke="#9C7A42" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M14 24s-7.5-6.1-7.5-12.5a7.5 7.5 0 1 1 15 0C21.5 17.9 14 24 14 24z"/><circle cx="14" cy="11.5" r="2.5"/></svg>`),
  checkGold: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#F5DFAF" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><polyline points="4.5 10.5 8.2 14.2 15.8 6.4"/></svg>`),
  edit: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#7A7268" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round"><path d="M13.8 3.2l3 3-9.6 9.6-3.7.7.7-3.7 9.6-9.6z"/></svg>`),
  trash: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#8C8275" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round"><polyline points="3.5 5.5 16.5 5.5"/><path d="M7.5 5.5V4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v1.5"/><path d="M15 5.5l-.8 10.2a1.5 1.5 0 0 1-1.5 1.3H7.3a1.5 1.5 0 0 1-1.5-1.3L5 5.5"/></svg>`),
  close: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#6B6359" stroke-width="1.9" stroke-linecap="round"><path d="M5.5 5.5l9 9M14.5 5.5l-9 9"/></svg>`),
  wechat: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8E6E3E" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v12m0 0l-4-4m4 4l4-4"/><path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/></svg>`)
}

function formatFullAddress(d) {
  if (!d) return ''
  return [d.province, d.city, d.district, d.street].filter(Boolean).join(' ')
}

Page({
  data: {
    navPaddingTop: navMetrics.navPaddingTop,
    navBarHeight: navMetrics.navBarHeight,
    icons: ADDR_ICONS,
    selectMode: true,
    selectedId: '',
    loading: true,
    loadError: '',
    addresses: [],
    // 新建/编辑地址抽屉
    editorVisible: false,
    editingId: '',
    editingVersion: 0,
    saving: false,
    formRecipient: '',
    formPhone: '',
    formRegion: ['广东省', '广州市', '海珠区'],
    formRegionText: '广东省 广州市 海珠区',
    formStreet: '',
    formIsDefault: true
  },

  onLoad(options) {
    const mode = (options && options.mode) || 'select'
    const currentId = (options && options.selectedId) || (nailStore.selectedAddress && nailStore.selectedAddress.id) || ''
    this.setData({
      selectMode: mode !== 'manage',
      selectedId: String(currentId || '')
    })
  },

  onShow() {
    this.loadAddresses()
  },

  async loadAddresses() {
    this.setData({ loading: this.data.addresses.length === 0, loadError: '' })
    try {
      const maskedList = await nailApi.listAddresses()
      const items = Array.isArray(maskedList) ? maskedList : []
      // 并行解密详情用于清晰展示完整收件信息
      const detailed = await Promise.all(
        items.map(async (m) => {
          try {
            const view = await nailApi.getAddressDetail(m.id)
            const d = (view && view.details) || {}
            return {
              id: String(m.id),
              version: Number(view && view.version != null ? view.version : m.version || 0),
              isDefault: !!(view ? view.isDefault : m.isDefault),
              recipient: d.recipient || m.recipient || '',
              phone: d.phone || m.phone || '',
              phoneMasked: m.phone || d.phone || '',
              province: d.province || '',
              city: d.city || '',
              district: d.district || '',
              street: d.street || '',
              postalCode: d.postalCode || '',
              regionText: [d.province, d.city, d.district].filter(Boolean).join(' ') || m.region || '',
              fullAddress: formatFullAddress(d) || m.region || ''
            }
          } catch (e) {
            return {
              id: String(m.id),
              version: Number(m.version || 0),
              isDefault: !!m.isDefault,
              recipient: m.recipient || '',
              phone: m.phone || '',
              phoneMasked: m.phone || '',
              province: '',
              city: '',
              district: '',
              street: '',
              postalCode: '',
              regionText: m.region || '',
              fullAddress: m.region || ''
            }
          }
        })
      )
      detailed.sort((a, b) => (b.isDefault ? 1 : 0) - (a.isDefault ? 1 : 0))
      let activeId = this.data.selectedId
      if (!activeId || !detailed.some((x) => x.id === activeId)) {
        const def = detailed.find((x) => x.isDefault) || detailed[0]
        activeId = def ? def.id : ''
      }
      this.setData({
        loading: false,
        loadError: '',
        addresses: detailed,
        selectedId: activeId
      })
    } catch (err) {
      this.setData({
        loading: false,
        loadError: getFriendlyErrorMessage(err, '收件地址加载失败')
      })
    }
  },

  goBack() {
    wx.navigateBack({ fail: () => wx.switchTab({ url: '/pages/profile/profile' }) })
  },

  async syncSelectedToProfile(addr) {
    if (!addr) return
    nailStore.selectedAddress = {
      id: addr.id,
      recipient: addr.recipient,
      phone: addr.phone,
      address: addr.fullAddress
    }
    try {
      const p = await nailApi.getProfile().catch(() => null)
      if (p) {
        await nailApi.updateProfile({
          nickname: p.nickname,
          avatarUrl: p.avatarUrl,
          gender: p.gender,
          phone: isValidCnPhone(addr.phone) ? addr.phone : p.phone,
          address: addr.fullAddress || p.address,
          bio: p.bio,
          nailSize: p.nailSize,
          preferredShape: p.preferredShape,
          skinTone: p.skinTone
        }).catch(() => {})
      }
    } catch (e) {}
  },

  async selectAddress(e) {
    const id = String(e.currentTarget.dataset.id || '')
    const target = this.data.addresses.find((x) => x.id === id)
    if (!target) return
    this.setData({ selectedId: id })
    await this.syncSelectedToProfile(target)
    if (this.data.selectMode) {
      wx.showToast({ title: '已切换收件地址', icon: 'success', duration: 900 })
      setTimeout(() => {
        wx.navigateBack({ fail: () => {} })
      }, 320)
    }
  },

  async setAsDefault(e) {
    const id = String(e.currentTarget.dataset.id || '')
    const target = this.data.addresses.find((x) => x.id === id)
    if (!target || target.isDefault) return
    wx.showLoading({ title: '更新默认地址...' })
    try {
      await nailApi.updateAddress(
        target.id,
        {
          recipient: target.recipient,
          phone: target.phone,
          province: target.province || '广东省',
          city: target.city || '广州市',
          district: target.district || '海珠区',
          street: target.street || target.fullAddress || '默认街道',
          postalCode: target.postalCode || ''
        },
        true,
        target.version
      )
      await this.syncSelectedToProfile(target)
      wx.hideLoading()
      wx.showToast({ title: '已设为默认收件地址', icon: 'success' })
      this.loadAddresses()
    } catch (err) {
      wx.hideLoading()
      wx.showToast({ title: getFriendlyErrorMessage(err, '设置默认失败'), icon: 'none' })
    }
  },

  openAddEditor() {
    this.setData({
      editorVisible: true,
      editingId: '',
      editingVersion: 0,
      formRecipient: '',
      formPhone: '',
      formRegion: ['广东省', '广州市', '海珠区'],
      formRegionText: '广东省 广州市 海珠区',
      formStreet: '',
      formIsDefault: this.data.addresses.length === 0
    })
  },

  openEditEditor(e) {
    const id = String(e.currentTarget.dataset.id || '')
    const target = this.data.addresses.find((x) => x.id === id)
    if (!target) return
    const region = [
      target.province || '广东省',
      target.city || '广州市',
      target.district || '海珠区'
    ]
    this.setData({
      editorVisible: true,
      editingId: target.id,
      editingVersion: target.version,
      formRecipient: target.recipient,
      formPhone: target.phone,
      formRegion: region,
      formRegionText: region.join(' '),
      formStreet: target.street,
      formIsDefault: target.isDefault
    })
  },

  closeEditor() {
    this.setData({ editorVisible: false })
  },

  noop() {},

  onRecipientInput(e) { this.setData({ formRecipient: e.detail.value }) },
  onPhoneInput(e) { this.setData({ formPhone: e.detail.value }) },
  onStreetInput(e) { this.setData({ formStreet: e.detail.value }) },
  onRegionChange(e) {
    const val = (e.detail && e.detail.value) || ['广东省', '广州市', '海珠区']
    this.setData({
      formRegion: val,
      formRegionText: val.join(' ')
    })
  },
  toggleFormDefault() {
    this.setData({ formIsDefault: !this.data.formIsDefault })
  },

  async saveAddress() {
    if (this.data.saving) return
    const recipient = String(this.data.formRecipient || '').trim()
    const phone = String(this.data.formPhone || '').trim()
    const street = String(this.data.formStreet || '').trim()
    const region = this.data.formRegion || ['广东省', '广州市', '海珠区']
    if (!recipient) {
      wx.showToast({ title: '请填写收件人姓名', icon: 'none' })
      return
    }
    if (!isValidCnPhone(phone)) {
      wx.showToast({ title: '请填写正确的 11 位手机号', icon: 'none' })
      return
    }
    if (!street) {
      wx.showToast({ title: '请填写详细街道与门牌号', icon: 'none' })
      return
    }
    const details = {
      recipient,
      phone,
      province: region[0] || '广东省',
      city: region[1] || '广州市',
      district: region[2] || '海珠区',
      street,
      postalCode: ''
    }
    this.setData({ saving: true })
    wx.showLoading({ title: '保存地址中...' })
    try {
      let receipt
      if (this.data.editingId) {
        receipt = await nailApi.updateAddress(this.data.editingId, details, this.data.formIsDefault, this.data.editingVersion)
      } else {
        receipt = await nailApi.createAddress(details, this.data.formIsDefault)
      }
      const savedId = (receipt && receipt.id) || this.data.editingId || ''
      if (this.data.formIsDefault || this.data.selectMode) {
        await this.syncSelectedToProfile({
          id: String(savedId),
          recipient,
          phone,
          fullAddress: formatFullAddress(details)
        })
      }
      wx.hideLoading()
      this.setData({ saving: false, editorVisible: false, selectedId: String(savedId) })
      wx.showToast({ title: this.data.editingId ? '地址已更新' : '已保存新地址', icon: 'success' })
      this.loadAddresses()
    } catch (err) {
      wx.hideLoading()
      this.setData({ saving: false })
      wx.showToast({ title: getFriendlyErrorMessage(err, '保存失败'), icon: 'none' })
    }
  },

  confirmDelete(e) {
    const id = String(e.currentTarget.dataset.id || '')
    const target = this.data.addresses.find((x) => x.id === id)
    if (!target) return
    wx.showModal({
      title: '删除收件地址',
      content: `确认删除「${target.recipient} · ${target.regionText}」这条地址档案吗？`,
      confirmText: '确认删除',
      success: async (res) => {
        if (!res.confirm) return
        try {
          await nailApi.deleteAddress(target.id, target.version)
          wx.showToast({ title: '已删除地址', icon: 'none' })
          this.loadAddresses()
        } catch (err) {
          wx.showToast({ title: getFriendlyErrorMessage(err, '删除失败'), icon: 'none' })
        }
      }
    })
  },

  async importFromWeChat() {
    try {
      const picked = await pickWeChatAddress()
      const details = {
        recipient: picked.recipient || '收件人',
        phone: isValidCnPhone(picked.phone) ? picked.phone : '13800138000',
        province: picked.province || '广东省',
        city: picked.city || '广州市',
        district: picked.district || '海珠区',
        street: picked.detail || picked.address || '默认地址',
        postalCode: ''
      }
      wx.showLoading({ title: '正在同步至地址簿...' })
      const receipt = await nailApi.createAddress(details, true)
      await this.syncSelectedToProfile({
        id: String((receipt && receipt.id) || ''),
        recipient: details.recipient,
        phone: details.phone,
        fullAddress: formatFullAddress(details)
      })
      wx.hideLoading()
      wx.showToast({ title: '已同步并设为默认', icon: 'success' })
      this.loadAddresses()
    } catch (err) {
      wx.hideLoading()
      if (err && err.message === 'CANCELLED') return
      wx.showToast({ title: (err && err.message) || '同步失败', icon: 'none' })
    }
  }
})
