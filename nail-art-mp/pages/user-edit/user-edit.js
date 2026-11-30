import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage, isWechatAuthorized } from '../../utils/api.js'
import { getNavMetrics } from '../../utils/layout.js'
import {
  navigateSmart,
  NAIL_SIZE_PRESETS,
  showNailMeasureGuide,
  isValidCnPhone,
  pickWeChatAddress
} from '../../utils/nailHelpers.js'

const navMetrics = getNavMetrics()

function parseCustomMm(sizeStr) {
  const m = String(sizeStr || '').match(/(\d+(?:\.\d+)?)\s*\/\s*(\d+(?:\.\d+)?)\s*\/\s*(\d+(?:\.\d+)?)\s*\/\s*(\d+(?:\.\d+)?)\s*\/\s*(\d+(?:\.\d+)?)/)
  if (m) return [m[1], m[2], m[3], m[4], m[5]]
  return ['16', '12', '13', '12', '9']
}

Page({
  data: {
    svg: UI_SVGS,
    navPaddingTop: navMetrics.navPaddingTop,
    navBarHeight: navMetrics.navBarHeight,
    saving: false,
    dirty: false,
    wechatAuthorized: false,
    customSizeMode: false,
    fingerLabels: ['拇指', '食指', '中指', '无名', '小指'],
    customMm: ['16', '12', '13', '12', '9'],
    form: {
      nickname: '',
      avatar: '',
      gender: '女',
      phone: '',
      address: '',
      bio: '',
      nailSize: '',
      preferredShape: '',
      skinTone: ''
    },
    presetAvatars: [
      '/static/images/avatar-1.jpg',
      '/static/images/avatar-2.jpg',
      '/static/images/avatar-3.jpg',
      '/static/images/avatar-4.jpg'
    ],
    genderOptions: ['女', '男', '保密'],
    sizeOptions: NAIL_SIZE_PRESETS,
    shapeOptions: ['杏仁甲', '短方圆', '芭蕾甲', '水滴甲', '长椭圆甲'],
    skinOptions: ['冷一白', '黄一白', '自然暖肤', '健康小麦']
  },

  async onLoad() {
    this.setData({ form: { ...nailStore.userProfile }, wechatAuthorized: isWechatAuthorized() })
    try {
      const p = await nailApi.getProfile()
      if (p) {
        const nailSize = p.nailSize || 'M码 (16/12/13/12/9mm)'
        const isPreset = NAIL_SIZE_PRESETS.some((s) => s.value === nailSize)
        const rawAddr = (p.address || '').trim()
        const cleanAddr = rawAddr === '湖南 · 长沙市岳麓区梅溪湖文化艺术街区' ? '' : rawAddr
        this.setData({
          customSizeMode: !isPreset && /自定义/.test(nailSize),
          customMm: parseCustomMm(nailSize),
          form: {
            ...this.data.form,
            nickname: p.nickname || '',
            avatar: resolveMediaUrl(p.avatarUrl) || this.data.form.avatar,
            gender: p.gender || '女',
            phone: p.phone || '',
            address: cleanAddr,
            bio: p.bio || '',
            nailSize,
            preferredShape: p.preferredShape || '杏仁甲',
            skinTone: p.skinTone || '黄一白'
          }
        })
      }
    } catch (e) {}
  },

  onUnload() {
    if (this._saveBackTimer) {
      clearTimeout(this._saveBackTimer)
      this._saveBackTimer = null
    }
  },

  goBack() {
    if (this.data.dirty && !this.data.saving) {
      wx.showModal({
        title: '尚未保存修改',
        content: '你有未保存的个人与手寸档案修改，确认放弃吗？',
        confirmText: '放弃离开',
        cancelText: '继续编辑',
        success: (res) => {
          if (res.confirm) {
            wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
          }
        }
      })
      return
    }
    wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
  },

  openMeasureGuide() {
    showNailMeasureGuide()
  },

  async importWeChatAddress() {
    try {
      const picked = await pickWeChatAddress()
      const updates = { dirty: true }
      if (picked.address) updates['form.address'] = picked.address
      if (picked.phone) updates['form.phone'] = picked.phone
      if (picked.recipient && !this.data.form.nickname) updates['form.nickname'] = picked.recipient
      this.setData(updates)
      wx.showToast({ title: '已导入微信收货地址', icon: 'success' })
    } catch (e) {
      if (e && e.message === 'CANCELLED') return
      wx.showToast({ title: (e && e.message) || '导入失败，请手动输入', icon: 'none' })
    }
  },

  async onChooseWeChatAvatar(e) {
    const tempPath = e && e.detail && e.detail.avatarUrl
    if (!tempPath) return
    wx.showLoading({ title: '同步微信头像...' })
    try {
      const url = await nailApi.uploadImage(tempPath)
      this.setData({ 'form.avatar': url, dirty: true })
      wx.showToast({ title: '微信头像已同步', icon: 'success' })
    } catch (err) {
      this.setData({ 'form.avatar': tempPath, dirty: true })
      wx.showToast({ title: getFriendlyErrorMessage(err, '头像已暂存'), icon: 'none' })
    } finally {
      wx.hideLoading()
    }
  },

  chooseLocalAvatar() {
    wx.chooseImage({
      count: 1,
      sizeType: ['compressed'],
      sourceType: ['album', 'camera'],
      success: async (res) => {
        if (res.tempFilePaths && res.tempFilePaths[0]) {
          wx.showLoading({ title: '上传头像中...' })
          try {
            const url = await nailApi.uploadImage(res.tempFilePaths[0])
            this.setData({ 'form.avatar': url, dirty: true })
            wx.showToast({ title: '头像上传成功', icon: 'success' })
          } catch (e) {
            wx.showToast({ title: getFriendlyErrorMessage(e, '头像上传失败'), icon: 'none' })
          } finally {
            wx.hideLoading()
          }
        }
      }
    })
  },

  selectPresetAvatar(e) {
    this.setData({ 'form.avatar': e.currentTarget.dataset.url, dirty: true })
  },
  onNicknameInput(e) { this.setData({ 'form.nickname': e.detail.value, dirty: true }) },
  onPhoneInput(e) { this.setData({ 'form.phone': e.detail.value, dirty: true }) },
  onAddressInput(e) { this.setData({ 'form.address': e.detail.value, dirty: true }) },
  onBioInput(e) { this.setData({ 'form.bio': e.detail.value, dirty: true }) },
  selectGender(e) { this.setData({ 'form.gender': e.currentTarget.dataset.val, dirty: true }) },
  selectSize(e) {
    const val = e.currentTarget.dataset.val
    this.setData({
      customSizeMode: false,
      'form.nailSize': val,
      customMm: parseCustomMm(val),
      dirty: true
    })
  },
  enableCustomSize() {
    const mm = this.data.customMm || ['16', '12', '13', '12', '9']
    this.setData({
      customSizeMode: true,
      'form.nailSize': `自定义 (${mm.join('/')}mm)`,
      dirty: true
    })
  },
  onCustomMmInput(e) {
    const idx = Number(e.currentTarget.dataset.idx)
    const val = String(e.detail.value || '').replace(/[^\d.]/g, '').slice(0, 4)
    const next = (this.data.customMm || ['16', '12', '13', '12', '9']).slice()
    next[idx] = val
    this.setData({
      customMm: next,
      'form.nailSize': `自定义 (${next.map((v) => v || '0').join('/')}mm)`,
      dirty: true
    })
  },
  selectShape(e) { this.setData({ 'form.preferredShape': e.currentTarget.dataset.val, dirty: true }) },
  selectSkin(e) { this.setData({ 'form.skinTone': e.currentTarget.dataset.val, dirty: true }) },

  async saveProfile() {
    if (this.data.saving) return
    const f = this.data.form
    const nickname = String(f.nickname || '').trim()
    const phone = String(f.phone || '').trim()
    if (!nickname) {
      wx.showToast({ title: '请输入昵称', icon: 'none' })
      return
    }
    if (phone && !isValidCnPhone(phone)) {
      wx.showToast({ title: '请输入正确的 11 位手机号', icon: 'none' })
      return
    }
    if (this.data.customSizeMode) {
      const validAll = (this.data.customMm || []).every((v) => Number(v) >= 6 && Number(v) <= 22)
      if (!validAll) {
        wx.showToast({ title: '五指宽度请输入 6~22 mm 之间的数值', icon: 'none' })
        return
      }
    }
    this.setData({ saving: true })
    try {
      const updated = await nailApi.updateProfile({
        nickname,
        avatarUrl: f.avatar,
        gender: f.gender,
        phone,
        address: String(f.address || '').trim(),
        bio: String(f.bio || '').trim(),
        nailSize: f.nailSize,
        preferredShape: f.preferredShape,
        skinTone: f.skinTone
      })
      nailStore.userProfile = {
        ...nailStore.userProfile,
        ...f,
        nickname: updated.nickname || nickname,
        phone,
        address: String(f.address || '').trim(),
        avatar: resolveMediaUrl(updated.avatarUrl) || f.avatar
      }
      this.setData({ dirty: false })
      wx.showToast({ title: '档案已同步保存', icon: 'success' })
      this._saveBackTimer = setTimeout(() => {
        wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
      }, 450)
    } catch (e) {
      wx.showToast({ title: getFriendlyErrorMessage(e, '保存失败，请重试'), icon: 'none' })
    } finally {
      this.setData({ saving: false })
    }
  },

  handleLogout() {
    wx.showModal({
      title: '退出微信授权登录',
      content: '退出后将清除本机登录态，下次点击个人主页头像即可重新一键授权登录。',
      confirmText: '确认退出',
      cancelText: '取消',
      success: async (res) => {
        if (!res.confirm) return
        await nailApi.logout()
        this.setData({ wechatAuthorized: false })
        wx.showToast({ title: '已退出登录', icon: 'none' })
        setTimeout(() => {
          wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
        }, 450)
      }
    })
  }
})
