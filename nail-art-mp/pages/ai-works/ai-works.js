import { nailStore } from '../../utils/mockData.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getNavMetrics } from '../../utils/layout.js'
import { navigateSmart, formatDateTime } from '../../utils/nailHelpers.js'

const navMetrics = getNavMetrics()
const HIDDEN_WORKS_KEY = 'lumi_hidden_ai_works_v1'
const VIEW_MODE_KEY = 'lumi_ai_works_view_mode_v1'

const FALLBACK_NAIL_IMAGES = [
  '/static/images/nail-1.jpg',
  '/static/images/nail-2.jpg',
  '/static/images/nail-3.jpg',
  '/static/images/nail-4.jpg',
  '/static/images/nail-5.jpg',
  '/static/images/nail-6.jpg'
]

const svgUri = (raw) => `data:image/svg+xml;utf8,${encodeURIComponent(raw)}`

const ICONS = {
  back: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#171513" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M15 18l-6-6 6-6"/></svg>'),
  sparkGold: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#F3E2BE" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l2.1 6.4L20.5 11.5l-6.4 2.1L12 20l-2.1-6.4L3.5 11.5l6.4-2.1z"/></svg>'),
  sparkDark: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A7843" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l2.1 6.4L20.5 11.5l-6.4 2.1L12 20l-2.1-6.4L3.5 11.5l6.4-2.1z"/></svg>'),
  grid: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#4D473F" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7.5" height="7.5" rx="1.5"/><rect x="13.5" y="3" width="7.5" height="7.5" rx="1.5"/><rect x="3" y="13.5" width="7.5" height="7.5" rx="1.5"/><rect x="13.5" y="13.5" width="7.5" height="7.5" rx="1.5"/></svg>'),
  list: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#4D473F" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="7" rx="1.8"/><rect x="3" y="13.5" width="18" height="6.5" rx="1.8"/></svg>'),
  trash: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FAF4E8" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><polyline points="3 6 5 6 21 6"/><path d="M8 6V4a1 1 0 0 1 1-1h6a1 1 0 0 1 1 1v2"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/></svg>'),
  zoom: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FAF4E8" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 3 21 3 21 9"/><polyline points="9 21 3 21 3 15"/><line x1="21" y1="3" x2="14" y2="10"/><line x1="3" y1="21" x2="10" y2="14"/></svg>'),
  download: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#2B2621" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>'),
  share: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#2B2621" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M4 12v7a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-7"/><polyline points="16 6 12 2 8 6"/><line x1="12" y1="2" x2="12" y2="15"/></svg>'),
  wand: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#2B2621" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M15 4V2"/><path d="M15 16v-2"/><path d="M8 9h2"/><path d="M20 9h2"/><path d="M17.8 11.8L19 13"/><path d="M17.8 6.2L19 5"/><path d="M3 21l9-9"/><path d="M12.2 6.2L11 5"/></svg>'),
  copy: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8478" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>')
}

const SHAPE_LABEL_MAP = {
  ALMOND: '杏仁甲',
  SHORT_ALMOND: '短杏仁',
  COFFIN: '芭蕾甲',
  BALLERINA: '芭蕾甲',
  SHORT_ROUND: '短方圆',
  SQUOVAL: '短方圆',
  ROUND: '圆润短甲',
  OVAL: '长椭圆',
  SQUARE: '法式方甲',
  STILETTO: '修长尖甲'
}

function formatShapeLabel(raw) {
  const s = String(raw || '').trim()
  if (!s) return '杏仁甲'
  const upper = s.toUpperCase().replace(/[\s-]+/g, '_')
  if (SHAPE_LABEL_MAP[upper]) return SHAPE_LABEL_MAP[upper]
  return s
}

function extractTitle(prompt) {
  const text = String(prompt || '').trim()
  if (!text) return 'AI 高定穿戴甲'
  const firstClause = text.split(/[，。、；,!！?？\n]/)[0].trim()
  if (firstClause && firstClause.length >= 4 && firstClause.length <= 16) {
    return firstClause
  }
  return text.length > 15 ? `${text.slice(0, 15)}…` : text
}

function readHiddenWorks() {
  try {
    const arr = wx.getStorageSync(HIDDEN_WORKS_KEY)
    return Array.isArray(arr) ? arr.map(String) : []
  } catch (e) {
    return []
  }
}

function readViewMode() {
  try {
    const mode = wx.getStorageSync(VIEW_MODE_KEY)
    return mode === 'grid' ? 'grid' : 'editorial'
  } catch (e) {
    return 'editorial'
  }
}

Page({
  data: {
    navPaddingTop: navMetrics.navPaddingTop,
    navBarHeight: navMetrics.navBarHeight,
    icons: ICONS,
    loading: true,
    loadError: '',
    activeFilter: 'all',
    viewMode: readViewMode(),
    allWorks: [],
    works: [],
    doneCount: 0,
    featuredCount: 0
  },

  onShow() {
    this.loadWorks()
  },

  onPullDownRefresh() {
    this.loadWorks(true)
  },

  async loadWorks(fromPullDown = false) {
    this.setData({
      loading: !fromPullDown && this.data.allWorks.length === 0,
      loadError: ''
    })
    try {
      const artworks = await nailApi.listAiArtworks()
      const hidden = readHiddenWorks()
      const mapped = (artworks || [])
        .filter((a) => !hidden.includes(String(a.id)))
        .map((a, idx) => {
          const prompt = String(a.prompt || '').trim()
          const title = extractTitle(prompt)
          const isDone = a.status === 'DONE'
          const isFeatured = Boolean(a.featured)
          const rawUrl = resolveMediaUrl(a.resultImageUrl)
          return {
            id: String(a.id),
            title,
            prompt,
            showPrompt: Boolean(prompt) && prompt !== title,
            shapeRaw: a.shape || '',
            shapeLabel: formatShapeLabel(a.shape),
            createdAt: formatDateTime(a.createTime, 'short'),
            statusText: isFeatured ? '官方精选 · 2K' : (isDone ? '2K 方案已完成' : '生成异常'),
            statusType: isFeatured ? 'featured' : (isDone ? 'done' : 'failed'),
            isDone,
            isFeatured,
            image: rawUrl || FALLBACK_NAIL_IMAGES[idx % FALLBACK_NAIL_IMAGES.length],
            imageLoaded: false,
            imageFallbackUsed: !rawUrl
          }
        })

      const doneCount = mapped.filter((w) => w.isDone).length
      const featuredCount = mapped.filter((w) => w.isFeatured).length
      const filtered = this.filterList(mapped, this.data.activeFilter)

      this.setData({
        loading: false,
        loadError: '',
        allWorks: mapped,
        works: filtered,
        doneCount,
        featuredCount
      })
    } catch (e) {
      this.setData({
        loading: false,
        loadError: getFriendlyErrorMessage(e, '加载 AI 作品失败'),
        allWorks: [],
        works: []
      })
    } finally {
      if (fromPullDown) wx.stopPullDownRefresh()
    }
  },

  filterList(list, filterKey) {
    if (filterKey === 'done') return list.filter((w) => w.isDone)
    if (filterKey === 'featured') return list.filter((w) => w.isFeatured)
    return list
  },

  onSelectFilter(e) {
    const key = (e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.key) || 'all'
    if (key === this.data.activeFilter) return
    this.setData({
      activeFilter: key,
      works: this.filterList(this.data.allWorks, key)
    })
  },

  toggleViewMode() {
    const next = this.data.viewMode === 'editorial' ? 'grid' : 'editorial'
    try {
      wx.setStorageSync(VIEW_MODE_KEY, next)
    } catch (err) {}
    this.setData({ viewMode: next })
  },

  onImageLoad(e) {
    const id = String((e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.id) || '')
    if (!id) return
    const idx = (this.data.works || []).findIndex((w) => w.id === id)
    if (idx >= 0 && !this.data.works[idx].imageLoaded) {
      this.setData({ [`works[${idx}].imageLoaded`]: true })
    }
  },

  onImageError(e) {
    const id = String((e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.id) || '')
    if (!id) return
    const idx = (this.data.works || []).findIndex((w) => w.id === id)
    if (idx < 0) return
    const item = this.data.works[idx]
    if (item.imageFallbackUsed) return
    const fallback = FALLBACK_NAIL_IMAGES[idx % FALLBACK_NAIL_IMAGES.length]
    const allIdx = (this.data.allWorks || []).findIndex((w) => w.id === id)
    const patch = {
      [`works[${idx}].image`]: fallback,
      [`works[${idx}].imageLoaded`]: true,
      [`works[${idx}].imageFallbackUsed`]: true
    }
    if (allIdx >= 0) {
      patch[`allWorks[${allIdx}].image`] = fallback
      patch[`allWorks[${allIdx}].imageFallbackUsed`] = true
    }
    this.setData(patch)
  },

  retryWorks() {
    this.loadWorks()
  },

  goBack() {
    wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
  },

  goCreateNewAi() {
    navigateSmart('/pages/ai/ai')
  },

  copyPrompt(e) {
    const prompt = (e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.prompt) || ''
    if (!prompt) return
    wx.setClipboardData({
      data: String(prompt),
      success: () => wx.showToast({ title: '已复制灵感描述词', icon: 'none' })
    })
  },

  refineWork(e) {
    const { prompt, shape, image } = (e && e.currentTarget && e.currentTarget.dataset) || {}
    nailStore.pendingAiDraft = {
      prompt: prompt || '',
      shape: shape || '',
      refImage: image || '',
      refSourceLabel: '基于历史 AI 作品改款'
    }
    navigateSmart('/pages/ai/ai')
  },

  async orderCustomWork(e) {
    const { image, title } = (e && e.currentTarget && e.currentTarget.dataset) || {}
    const prods = nailStore.products && nailStore.products.length
      ? nailStore.products
      : await nailApi.listProducts().catch(() => [])
    const target = prods[0]
    if (!target || !target.id) {
      wx.showToast({ title: '商城商品加载中，请稍后重试', icon: 'none' })
      return
    }
    try {
      await nailApi.addCartItem(target.id, undefined, 1, image || target.image)
      wx.showToast({ title: `「${(title || 'AI 方案').slice(0, 8)}」已加入定制车`, icon: 'success' })
      wx.navigateTo({ url: '/pages/cart/cart' })
    } catch (err) {
      wx.showToast({ title: getFriendlyErrorMessage(err, '加入定制车失败'), icon: 'none' })
    }
  },

  deleteWork(e) {
    const id = String((e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.id) || '')
    if (!id) return
    wx.showModal({
      title: '删除作品',
      content: '确定永久删除这条 AI 作品记录吗？后台与作品集将同步移除。',
      confirmText: '删除',
      confirmColor: '#171513',
      success: async (res) => {
        if (!res.confirm) return
        wx.showLoading({ title: '正在删除...' })
        try {
          await nailApi.deleteAiArtwork(id)
          const hidden = readHiddenWorks().filter((x) => x !== id)
          try {
            wx.setStorageSync(HIDDEN_WORKS_KEY, hidden)
          } catch (err) {}
          const nextAll = (this.data.allWorks || []).filter((w) => w.id !== id)
          this.setData({
            allWorks: nextAll,
            works: this.filterList(nextAll, this.data.activeFilter),
            doneCount: nextAll.filter((w) => w.isDone).length,
            featuredCount: nextAll.filter((w) => w.isFeatured).length
          })
          wx.showToast({ title: '已同步删除', icon: 'success' })
        } catch (err) {
          wx.showToast({ title: getFriendlyErrorMessage(err, '删除失败，请稍后重试'), icon: 'none' })
        } finally {
          wx.hideLoading()
        }
      }
    })
  },

  previewWork(e) {
    const img = e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.image
    if (!img) return
    const urls = (this.data.works || []).map((w) => w.image).filter(Boolean)
    wx.previewImage({
      urls: urls.length > 0 ? urls : [img],
      current: img
    })
  },

  saveWorkImage(e) {
    const img = e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.image
    if (!img) return
    if (img.startsWith('/static/')) {
      wx.previewImage({ urls: [img], current: img })
      return
    }
    wx.showLoading({ title: '保存原图中...' })
    wx.downloadFile({
      url: img,
      success: (res) => {
        wx.hideLoading()
        if (res.statusCode === 200 && res.tempFilePath) {
          wx.saveImageToPhotosAlbum({
            filePath: res.tempFilePath,
            success: () => wx.showToast({ title: '已保存到系统相册', icon: 'success' }),
            fail: (err) => {
              if (err && err.errMsg && /auth deny|authorize/i.test(err.errMsg)) {
                wx.showModal({
                  title: '需要相册权限',
                  content: '请开启「保存到相册」权限以便保存高清 AI 美甲图。',
                  confirmText: '去开启',
                  success: (m) => { if (m.confirm) wx.openSetting() }
                })
              } else {
                wx.previewImage({ urls: [img], current: img })
              }
            }
          })
        } else {
          wx.previewImage({ urls: [img], current: img })
        }
      },
      fail: () => {
        wx.hideLoading()
        wx.previewImage({ urls: [img], current: img })
      }
    })
  },

  shareWorkToForum(e) {
    const { title, prompt, image } = (e && e.currentTarget && e.currentTarget.dataset) || {}
    nailStore.pendingPublishDraft = {
      title: title ? `AI 作品晒单 · ${title}` : 'AI 定制穿戴甲灵感',
      content: prompt ? `我的 AI 定制穿戴甲灵感：${prompt}` : '刚生成的 AI 穿戴甲效果图，求姐妹们给点建议~',
      images: image ? [image] : []
    }
    wx.navigateTo({ url: '/pages/publish/publish' })
  }
})
