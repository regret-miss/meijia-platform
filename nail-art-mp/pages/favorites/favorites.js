import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getHeaderTopPx } from '../../utils/layout.js'
import { navigateSmart } from '../../utils/nailHelpers.js'

const FALLBACK_IMG = '/static/images/nail-1.jpg'
const FALLBACK_AVATAR = '/static/images/avatar-1.jpg'

Page({
  data: {
    headerTopPx: getHeaderTopPx(),
    svg: UI_SVGS,
    activeTab: 'goods',
    favoriteGoods: [],
    favoriteNotes: [],
    colorCards: [
      {
        id: 'cc-1',
        name: '春日青提冰萃色系',
        desc: '冷白皮 / 黄一白显白首选 · 高透玻璃珠磁粉',
        prompt: '春日青提冰萃绿 + 玻璃珠猫眼 + 高透冰晶封层，清透显白',
        colors: ['#A9E38B', '#1E2328', '#49A328', '#E5F7DC']
      },
      {
        id: 'cc-2',
        name: '海盐蜜桃腮红色系',
        desc: '自然气血感通勤裸粉 · 月光仙女极光粉',
        prompt: '海盐蜜桃裸粉腮红渐变 + 细闪极光月光粉，温柔通勤显白',
        colors: ['#F9DCE3', '#F4AFC1', '#D98EA4', '#FFF5F8']
      },
      {
        id: 'cc-3',
        name: '焦糖琥珀富家千金色系',
        desc: '秋冬氛围感玳瑁晕染 · 24K金箔碎钻',
        prompt: '焦糖琥珀玳瑁晕染 + 24K细碎金箔 + 轻奢玻璃光泽，氛围感富家千金',
        colors: ['#D99B66', '#8C522B', '#F5E4D3', '#C99846']
      }
    ]
  },
  onShow() {
    this.loadFavorites()
  },
  async loadFavorites() {
    try {
      const [favs, posts, products] = await Promise.all([
        nailApi.listFavorites().catch(() => []),
        nailApi.listPosts('all', 50).catch(() => []),
        nailStore.products && nailStore.products.length
          ? Promise.resolve(nailStore.products)
          : nailApi.listProducts().catch(() => [])
      ])
      if (products && products.length) nailStore.products = products
      const prodMap = {}
      ;(products || []).forEach((p) => { prodMap[String(p.id)] = p })

      const goods = (favs || []).map((f) => {
        const matched = prodMap[String(f.targetId)] || null
        const rawTitle = (f.title || '').trim()
        const safeName = (!rawTitle || /^\?+$/.test(rawTitle))
          ? ((matched && matched.name) || '手工定制穿戴甲')
          : rawTitle
        return {
          id: String(f.targetId),
          name: safeName,
          subtitle: f.subtitle || (matched && matched.subtitle) || '手工定制 · 赠果冻胶工具包',
          shape: (matched && matched.shape) || '杏仁甲',
          lengthLabel: (matched && matched.lengthLabel) || '中长款 16mm',
          sales: (matched && matched.sales) || '手工高定',
          price: Math.round((f.priceCent || (matched && matched.priceCent) || 0) / 100),
          priceCent: f.priceCent || (matched && matched.priceCent) || 0,
          image: resolveMediaUrl(f.coverUrl) || (matched && matched.image) || FALLBACK_IMG
        }
      })

      const notes = (posts || []).filter((p) => p.starred).map((p) => ({
        id: String(p.id),
        title: p.title || '美甲墙实拍笔记',
        topicTag: p.topicTag || '#穿戴甲实拍',
        author: p.authorName || 'LUMI 体验官',
        avatar: resolveMediaUrl(p.authorAvatar) || FALLBACK_AVATAR,
        likes: p.likeCount || 0,
        linkedProductThumb: resolveMediaUrl((p.images && p.images[0]) || p.linkedProductThumb) || FALLBACK_IMG
      }))

      this.setData({ favoriteGoods: goods, favoriteNotes: notes })
    } catch (e) {}
  },
  switchTab(e) {
    this.setData({ activeTab: e.currentTarget.dataset.tab })
  },
  goBack() {
    wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
  },
  goShop() {
    navigateSmart('/pages/products/products')
  },
  goForum() {
    navigateSmart('/pages/forum/forum')
  },
  openProduct(e) {
    const id = e.currentTarget.dataset.id
    if (!id) return
    nailStore.currentDetailProductId = id
    wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
  },
  async removeFavorite(e) {
    if (this._mutatingFav) return
    const id = String(e.currentTarget.dataset.id || '')
    if (!id) return
    const item = (this.data.favoriteGoods || []).find((g) => g.id === id)
    this._mutatingFav = true
    try {
      await nailApi.toggleFavorite({
        targetId: id,
        title: (item && item.name) || '',
        subtitle: (item && item.subtitle) || '',
        coverUrl: (item && item.image) || '',
        priceCent: (item && item.priceCent) || 0
      })
      const next = (this.data.favoriteGoods || []).filter((g) => g.id !== id)
      this.setData({ favoriteGoods: next })
      wx.showToast({ title: '已取消收藏', icon: 'none' })
    } catch (err) {
      wx.showToast({ title: getFriendlyErrorMessage(err, '取消收藏失败'), icon: 'none' })
    } finally {
      this._mutatingFav = false
    }
  },
  async addToCart(e) {
    if (this._addingCart) return
    const id = e.currentTarget.dataset.id
    const item = (this.data.favoriteGoods || []).find((g) => String(g.id) === String(id))
    this._addingCart = true
    try {
      await nailApi.addCartItem(id, undefined, 1, (item && item.image) || '')
      wx.showToast({ title: '已加入购物车', icon: 'success' })
    } catch (err) {
      wx.showToast({ title: getFriendlyErrorMessage(err, '加购失败'), icon: 'none' })
    } finally {
      this._addingCart = false
    }
  },
  openNote(e) {
    const id = e.currentTarget.dataset.id || ''
    if (id) {
      wx.navigateTo({ url: `/pages/forum-detail/forum-detail?id=${id}` })
    }
  },
  copyColorHex(e) {
    const hex = e.currentTarget.dataset.hex
    if (!hex) return
    wx.setClipboardData({
      data: hex,
      success: () => wx.showToast({ title: `已复制色号 ${hex}`, icon: 'none' })
    })
  },
  useColorCardInAi(e) {
    const prompt = e.currentTarget.dataset.prompt
    if (prompt) {
      nailStore.pendingAiDraft = { prompt }
    }
    navigateSmart('/pages/ai/ai')
  }
})
