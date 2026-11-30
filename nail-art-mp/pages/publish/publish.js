import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, getFriendlyErrorMessage } from '../../utils/api.js'
import { getHeaderTopPx } from '../../utils/layout.js'
import { navigateSmart } from '../../utils/nailHelpers.js'

const PUBLISH_DRAFT_KEY = 'lumi_publish_draft_v1'

const TOPIC_LABEL = {
  daily: '美甲日常',
  match: '找搭子',
  qa: '问答',
  review: '吐槽'
}

Page({
  data: {
    headerTopPx: getHeaderTopPx(),
    svg: UI_SVGS,
    submitting: false,
    title: '',
    content: '',
    images: [],
    topic: 'daily',
    topics: [
      { key: 'daily', label: '美甲日常' },
      { key: 'match', label: '找搭子' },
      { key: 'qa', label: '问答' },
      { key: 'review', label: '吐槽' }
    ],
    products: [],
    linkedIndex: -1
  },

  async onLoad() {
    let incomingLinkedProductId = ''
    if (nailStore.pendingPublishDraft) {
      const draft = nailStore.pendingPublishDraft
      nailStore.pendingPublishDraft = null
      incomingLinkedProductId = draft.linkedProductId ? String(draft.linkedProductId) : ''
      this.setData({
        title: draft.title || '',
        content: draft.content || '',
        images: Array.isArray(draft.images) ? draft.images.slice(0, 4) : []
      })
    } else {
      // 恢复未发布的本地草稿，避免误触返回丢稿
      try {
        const saved = wx.getStorageSync(PUBLISH_DRAFT_KEY)
        if (saved && (saved.title || saved.content || (saved.images && saved.images.length))) {
          this.setData({
            title: saved.title || '',
            content: saved.content || '',
            images: Array.isArray(saved.images) ? saved.images.slice(0, 4) : [],
            topic: saved.topic || 'daily'
          })
          wx.showToast({ title: '已恢复上次未发布草稿', icon: 'none' })
        }
      } catch (e) {}
    }

    try {
      const list = await nailApi.listProducts()
      if (list && list.length) nailStore.products = list
    } catch (e) {}

    const products = (nailStore.products || []).map((p) => ({
      ...p,
      shortName: p.name.split(' · ')[0] || p.name
    }))
    let linkedIndex = -1
    if (incomingLinkedProductId) {
      linkedIndex = products.findIndex((p) => String(p.id) === incomingLinkedProductId)
    }
    this.setData({ products, linkedIndex })
  },

  onUnload() {
    if (this._pubBackTimer) {
      clearTimeout(this._pubBackTimer)
      this._pubBackTimer = null
    }
  },

  persistDraft() {
    try {
      wx.setStorageSync(PUBLISH_DRAFT_KEY, {
        title: this.data.title,
        content: this.data.content,
        images: this.data.images,
        topic: this.data.topic
      })
    } catch (e) {}
  },

  clearDraft() {
    try { wx.removeStorageSync(PUBLISH_DRAFT_KEY) } catch (e) {}
  },

  goBack() {
    wx.navigateBack({ fail: () => navigateSmart('/pages/forum/forum') })
  },

  onTitleInput(e) {
    this.setData({ title: e.detail.value }, () => this.persistDraft())
  },
  onContentInput(e) {
    this.setData({ content: e.detail.value }, () => this.persistDraft())
  },
  selectTopic(e) {
    this.setData({ topic: e.currentTarget.dataset.key }, () => this.persistDraft())
  },
  selectProduct(e) {
    const idx = Number(e.currentTarget.dataset.index)
    this.setData({ linkedIndex: this.data.linkedIndex === idx ? -1 : idx })
  },
  chooseImages() {
    wx.chooseImage({
      count: 4 - this.data.images.length,
      sizeType: ['compressed'],
      success: async (res) => {
        const paths = (res && res.tempFilePaths) || []
        if (!paths.length) return
        wx.showLoading({ title: '上传图片中...' })
        const uploaded = []
        for (const p of paths) {
          try {
            const url = await nailApi.uploadImage(p)
            uploaded.push(url)
          } catch (e) {
            wx.showToast({ title: '部分图片上传失败', icon: 'none' })
          }
        }
        wx.hideLoading()
        if (uploaded.length) {
          this.setData(
            { images: this.data.images.concat(uploaded).slice(0, 4) },
            () => this.persistDraft()
          )
        }
      }
    })
  },
  removeImage(e) {
    const idx = Number(e.currentTarget.dataset.index)
    const images = this.data.images.slice()
    images.splice(idx, 1)
    this.setData({ images }, () => this.persistDraft())
  },

  async submit() {
    if (this.data.submitting) return
    const title = (this.data.title || '').trim()
    if (!title) {
      wx.showToast({ title: '请填写标题', icon: 'none' })
      return
    }
    const linked = this.data.linkedIndex >= 0 ? this.data.products[this.data.linkedIndex] : null
    const topicKey = this.data.topic
    const topicLabel = TOPIC_LABEL[topicKey] || '美甲日常'
    const fallbackImg = linked ? linked.image : '/static/images/nail-1.jpg'

    this.setData({ submitting: true })
    try {
      await nailApi.createPost({
        title,
        content: (this.data.content || '').trim() || title,
        category: topicKey,
        postType: 'photo',
        topicTag: '#' + topicLabel,
        images: this.data.images.length ? this.data.images : [fallbackImg],
        linkedProductId: linked && /^\d+$/.test(String(linked.id)) ? String(linked.id) : undefined,
        linkedProductName: linked ? linked.name : '',
        linkedProductPriceCent: linked ? (linked.priceCent || Math.round(linked.price * 100)) : 0,
        linkedProductThumb: fallbackImg
      })
      this.clearDraft()
      nailStore.forumNeedRefresh = true
      wx.showToast({ title: '已发布至美甲墙', icon: 'success' })
      this._pubBackTimer = setTimeout(() => {
        wx.navigateBack({ fail: () => navigateSmart('/pages/forum/forum') })
      }, 500)
    } catch (e) {
      wx.showToast({ title: getFriendlyErrorMessage(e, '发布失败'), icon: 'none' })
    } finally {
      this.setData({ submitting: false })
    }
  }
})
