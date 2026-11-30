import { nailStore } from '../../utils/mockData.js'
import { nailApi, ensureLogin, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getNavMetrics } from '../../utils/layout.js'
import { syncTabBar, formatDateTime } from '../../utils/nailHelpers.js'
import {
  getCachedLocation,
  requestWechatLocation,
  getLocationErrorMessage
} from '../../utils/location.js'

const NAIL_FALLBACK_COVERS = [
  '/static/images/nail-1.jpg',
  '/static/images/nail-2.jpg',
  '/static/images/nail-3.jpg',
  '/static/images/nail-4.jpg',
  '/static/images/nail-5.jpg',
  '/static/images/nail-6.jpg'
]

const INITIAL_FETCH_LIMIT = 24
const FETCH_LIMIT_STEP = 16
const MAX_FETCH_LIMIT = 50

function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const XHS_ICONS = {
  publish: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#181818" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <path d="M12 3.5c4.7 0 8.5 3.6 8.5 8.1 0 4.5-3.8 8.1-8.5 8.1-1.3 0-2.6-.3-3.7-.8L4.2 20l1.1-3.6c-.8-1.4-1.3-3-1.3-4.8 0-4.5 3.8-8.1 8-8.1z"/>
    <path d="M12 8.4v6.4M8.8 11.6h6.4"/>
  </svg>`),
  search: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#181818" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <circle cx="10.8" cy="10.8" r="6.8"/>
    <path d="M16 16l4.4 4.4"/>
  </svg>`),
  heartOutline: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#666666" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
    <path d="M12 20.4s-7.4-4.7-9.2-9.2C1.4 7.7 3.8 4.4 7.4 4.4c2 0 3.7 1.1 4.6 2.6.9-1.5 2.6-2.6 4.6-2.6 3.6 0 6 3.3 4.6 6.8-1.8 4.5-9.2 9.2-9.2 9.2z"/>
  </svg>`),
  heartFilled: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FF2442">
    <path d="M12 20.6s-7.6-4.8-9.4-9.4C1.2 7.6 3.6 4.2 7.3 4.2c2.1 0 3.8 1.1 4.7 2.7.9-1.6 2.6-2.7 4.7-2.7 3.7 0 6.1 3.4 4.7 7-1.8 4.6-9.4 9.4-9.4 9.4z"/>
  </svg>`),
  gallery: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#FFFFFF" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">
    <rect x="3" y="5" width="11" height="11" rx="2"/>
    <path d="M7 3h8a2 2 0 0 1 2 2v8"/>
  </svg>`),
  pin: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FF2442">
    <path d="M12 2.5C7.9 2.5 4.5 5.8 4.5 9.9c0 5.4 7.5 11.6 7.5 11.6s7.5-6.2 7.5-11.6c0-4.1-3.4-7.4-7.5-7.4zm0 10.1a2.7 2.7 0 1 1 0-5.4 2.7 2.7 0 0 1 0 5.4z"/>
  </svg>`),
  pinLarge: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FF2442" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <path d="M12 21s-7-5.9-7-11.2a7 7 0 1 1 14 0C19 15.1 12 21 12 21z"/>
    <circle cx="12" cy="9.8" r="2.6"/>
  </svg>`),
  pinWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="#FFFFFF">
    <path d="M10 2.2A5.8 5.8 0 0 0 4.2 8c0 4.3 5.8 9.8 5.8 9.8s5.8-5.5 5.8-9.8A5.8 5.8 0 0 0 10 2.2zm0 8a2.2 2.2 0 1 1 0-4.4 2.2 2.2 0 0 1 0 4.4z"/>
  </svg>`),
  caretDown: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" fill="none" stroke="#181818" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <polyline points="4 6 8 10 12 6"/>
  </svg>`)
}

function formatLikesCount(n) {
  const num = Number(n) || 0
  if (num >= 10000) {
    const val = (num / 10000).toFixed(1)
    return `${val.endsWith('.0') ? val.slice(0, -2) : val}万`
  }
  return String(num)
}

function parseTimestamp(str) {
  if (!str) return 0
  const normalized = String(str).replace('T', ' ').replace(/-/g, '/')
  const t = Date.parse(normalized)
  return Number.isNaN(t) ? 0 : t
}

function computeHotScore(p) {
  return (p.likes || 0) * 3 + (p.stars || 0) * 4 + (p.commentCount || 0) * 5 + (p.views || 0) * 0.2
}

const nav = getNavMetrics()

Page({
  data: {
    navPaddingTop: nav.navPaddingTop,
    navBarHeight: nav.navBarHeight,
    xhsIcons: XHS_ICONS,
    loading: true,
    refreshing: false,
    loadingMore: false,
    loadError: '',
    liveToastText: '',
    loadMoreText: '上拉刷新更多灵感',
    activeTopTab: 'discover',
    topTabs: [
      { key: 'follow', label: '关注' },
      { key: 'discover', label: '发现' },
      { key: 'hot', label: '热门' },
      { key: 'local', label: '同城' }
    ],
    // 微信地理位置与同城状态
    userLocation: null,
    localCity: '',
    locating: false,
    locationError: '',
    posts: [],
    leftPosts: [],
    rightPosts: []
  },

  onLoad() {
    this._fetchLimit = INITIAL_FETCH_LIMIT
    this._fetchSeq = 0
    const cached = getCachedLocation()
    if (cached && cached.city) {
      this.setData({
        userLocation: cached,
        localCity: cached.city
      })
    }
  },

  onShow() {
    syncTabBar(this, 'forum')
    const pending = nailStore.pendingForumSearch
    if (pending) {
      nailStore.pendingForumSearch = null
      const q = pending.topic || pending.keyword || ''
      if (q) {
        wx.navigateTo({ url: `/pages/forum-search/forum-search?q=${encodeURIComponent(q)}` })
      }
    }
    // 若刚从高奢选城页切换或重新定位返回，同步最新城市并刷新同城流
    if (nailStore.forumLocationChanged) {
      nailStore.forumLocationChanged = false
      const latestLoc = getCachedLocation()
      if (latestLoc && latestLoc.city) {
        this.setData(
          {
            activeTopTab: 'local',
            userLocation: latestLoc,
            localCity: latestLoc.city,
            locationError: ''
          },
          () => {
            this.rebuildMasonry()
            this.loadCommunity({ silent: false, reason: 'local' })
            this.showLiveToast(`已切换至 ${latestLoc.city} 同城`)
          }
        )
        return
      }
    }

    // 仅首次进入无数据时加载，或刚发布新笔记后按需同步，不定时打断阅读
    if (this.data.posts.length === 0) {
      this.loadCommunity({ silent: false, reason: 'init' })
    } else if (nailStore.forumNeedRefresh) {
      nailStore.forumNeedRefresh = false
      this.loadCommunity({ silent: false, reason: 'pull' })
    } else {
      // 从详情页返回时只同步本地缓存的点赞/隐藏状态，不重新拉接口跳动列表
      this.syncLocalPostStates()
    }
  },

  onHide() {
    this.clearLiveToastTimer()
  },

  onUnload() {
    this.clearLiveToastTimer()
    if (this._likeAnimTimer) {
      clearTimeout(this._likeAnimTimer)
      this._likeAnimTimer = null
    }
  },

  syncLocalPostStates() {
    const storeList = nailStore.posts || []
    if (!storeList.length || !this.data.posts.length) return
    const map = new Map(storeList.map((p) => [String(p.id), p]))
    let changed = false
    const next = this.data.posts.map((p) => {
      const latest = map.get(String(p.id))
      if (!latest) return p
      if (latest.liked !== p.liked || latest.likes !== p.likes || latest.followed !== p.followed) {
        changed = true
        const likes = latest.likes != null ? latest.likes : p.likes
        return {
          ...p,
          liked: !!latest.liked,
          followed: latest.followed != null ? !!latest.followed : p.followed,
          likes,
          likesText: formatLikesCount(likes)
        }
      }
      return p
    })
    if (changed) {
      this.setData({ posts: next }, () => this.rebuildMasonry())
    }
  },

  clearLiveToastTimer() {
    if (this._liveToastTimer) {
      clearTimeout(this._liveToastTimer)
      this._liveToastTimer = null
    }
  },

  showLiveToast(text) {
    if (!text) return
    this.clearLiveToastTimer()
    this.setData({ liveToastText: text })
    this._liveToastTimer = setTimeout(() => {
      this.setData({ liveToastText: '' })
      this._liveToastTimer = null
    }, 2200)
  },

  // 拉起微信地理位置授权并实时更新同城流
  async triggerLocationAuth(arg) {
    const opts = arg && typeof arg === 'object' && !arg.type && !arg.currentTarget ? arg : {}
    const allowOpenSetting = opts.allowOpenSetting !== false
    if (this.data.locating) return
    this.setData({ locating: true, locationError: '' })
    try {
      const loc = await requestWechatLocation({ allowOpenSetting })
      this.setData(
        {
          locating: false,
          userLocation: loc,
          localCity: loc.city,
          locationError: '',
          cityPickerOpen: false
        },
        () => {
          this.rebuildMasonry()
          this.loadCommunity({ silent: false, reason: 'local' })
          this.showLiveToast(
            loc.reusedRecent
              ? `当前位于 ${loc.city} · 已为你刷新同城灵感`
              : `已定位至 ${loc.city} · 正在刷同城灵感`
          )
        }
      )
    } catch (err) {
      this.setData({
        locating: false,
        locationError: getLocationErrorMessage(err)
      })
    }
  },

  openCityPicker() {
    wx.navigateTo({ url: '/pages/city-picker/city-picker' })
  },

  async loadCommunity({ silent = false, reason = 'manual', limit = null } = {}) {
    const seq = (this._fetchSeq || 0) + 1
    this._fetchSeq = seq
    const targetLimit = Math.min(MAX_FETCH_LIMIT, limit || this._fetchLimit || INITIAL_FETCH_LIMIT)

    if (!silent) {
      this.setData({
        loading: this.data.posts.length === 0,
        refreshing: this.data.posts.length > 0,
        loadError: ''
      })
    }

    try {
      await ensureLogin().catch(() => {})
      const posts = await nailApi.listPosts('all', targetLimit)
      if (seq !== this._fetchSeq) return

      const heights = ['tall', 'medium', 'square', 'tall-sm']
      const mappedPosts = (posts || []).map((p, idx) => {
        const imgs = (p.images || []).map((u) => resolveMediaUrl(u)).filter(Boolean)
        const cover = imgs[0] || resolveMediaUrl(p.linkedProductThumb) || NAIL_FALLBACK_COVERS[idx % NAIL_FALLBACK_COVERS.length]
        const likes = p.likeCount || 0
        return {
          id: String(p.id),
          authorId: String(p.authorId || ''),
          type: p.postType || 'photo',
          title: p.title || '',
          content: p.content || '',
          topicTag: p.topicTag || '#穿戴甲日常',
          category: p.category || 'daily',
          city: p.city || p.location || '',
          latitude: p.latitude != null ? p.latitude : null,
          longitude: p.longitude != null ? p.longitude : null,
          author: p.authorName || 'LUMI 体验官',
          avatar: resolveMediaUrl(p.authorAvatar) || '/static/images/avatar-1.jpg',
          time: formatDateTime(p.createTime, 'date'),
          createTs: parseTimestamp(p.createTime),
          likes,
          likesText: formatLikesCount(likes),
          stars: p.starCount || 0,
          views: p.viewCount || 0,
          liked: !!p.liked,
          starred: !!p.starred,
          followed: !!p.followed,
          pinned: !!p.pinned,
          commentCount: p.commentCount || 0,
          images: imgs.length ? imgs : [cover],
          cover,
          imageCount: imgs.length || 1,
          aspectClass: heights[idx % heights.length],
          linkedProductId: p.linkedProductId || '',
          linkedProductName: p.linkedProductName || '',
          linkedProductPrice: Math.round((p.linkedProductPriceCent || 0) / 100),
          linkedProductThumb: resolveMediaUrl(p.linkedProductThumb) || cover
        }
      })

      const prevCount = (this.data.posts || []).length
      const prevIds = new Set((this.data.posts || []).map((item) => item.id))
      const newCount = mappedPosts.filter((item) => !prevIds.has(item.id)).length

      nailStore.posts = mappedPosts
      this._fetchLimit = targetLimit

      const loadMoreText = mappedPosts.length < targetLimit
        ? '— 已经到底啦 · 点击可刷新 —'
        : '上拉加载更多'

      this.setData(
        {
          loading: false,
          refreshing: false,
          loadingMore: false,
          loadError: '',
          posts: mappedPosts,
          loadMoreText
        },
        () => this.rebuildMasonry()
      )

      if (reason === 'pull') {
        this.showLiveToast(newCount > 0 ? `为你更新了 ${newCount} 篇新笔记` : '已是最新内容')
      } else if (reason === 'reachBottom' && newCount > 0) {
        this.showLiveToast(`又加载了 ${newCount} 篇笔记`)
      }
    } catch (e) {
      if (seq !== this._fetchSeq) return
      const msg = getFriendlyErrorMessage(e, '美甲墙加载失败，请稍后重试')
      const fallback = (nailStore.posts || []).map((p) => ({
        ...p,
        likesText: p.likesText || formatLikesCount(p.likes)
      }))
      this.setData(
        {
          loading: false,
          refreshing: false,
          loadingMore: false,
          loadError: fallback.length ? '' : msg,
          posts: fallback
        },
        () => this.rebuildMasonry()
      )
    }
  },

  async onPullDownRefresh() {
    if (this.data.activeTopTab === 'local' && !this.data.userLocation) {
      await this.triggerLocationAuth({ allowOpenSetting: true })
    } else {
      await this.loadCommunity({ silent: false, reason: 'pull' })
    }
    wx.stopPullDownRefresh()
  },

  async onReachBottom() {
    if (this.data.activeTopTab === 'local' && !this.data.userLocation) return
    if (this.data.loadingMore || this.data.loading) return
    const nextLimit = Math.min(MAX_FETCH_LIMIT, (this._fetchLimit || INITIAL_FETCH_LIMIT) + FETCH_LIMIT_STEP)
    this.setData({ loadingMore: true })
    await this.loadCommunity({ silent: true, reason: 'reachBottom', limit: nextLimit })
  },

  onManualLoadMore() {
    this.onReachBottom()
  },

  retryCommunity() {
    this.loadCommunity({ silent: false, reason: 'retry' })
  },

  rebuildMasonry() {
    const topTab = this.data.activeTopTab || 'discover'
    let storedHidden = []
    try {
      const saved = wx.getStorageSync('lumi_hidden_posts_v1')
      if (Array.isArray(saved)) storedHidden = saved
    } catch (e) {}
    const hidden = Array.from(new Set([
      ...(Array.isArray(nailStore.hiddenPostIds) ? nailStore.hiddenPostIds : []),
      ...storedHidden
    ]))
    const userLoc = this.data.userLocation

    let filtered = (this.data.posts || []).filter((p) => !hidden.includes(String(p.id)))

    if (topTab === 'follow') {
      filtered = filtered
        .filter((p) => p.followed || p.liked || p.starred)
        .sort((a, b) => (b.createTs || 0) - (a.createTs || 0))
    } else if (topTab === 'hot') {
      filtered = [...filtered].sort((a, b) => computeHotScore(b) - computeHotScore(a))
    } else if (topTab === 'local') {
      if (!userLoc) {
        this.setData({ leftPosts: [], rightPosts: [] })
        return
      }
      const cityKey = String(userLoc.city || '')
      const provKey = String(userLoc.province || '')
      filtered = filtered
        .map((p) => {
          const textBlob = `${p.city} ${p.title} ${p.content} ${p.topicTag}`
          const exactCityHit = cityKey && textBlob.includes(cityKey)
          const sameProvinceHit = provKey && (textBlob.includes(provKey) || (provKey === '湖南' && /湘绣|湖湘|苗银/.test(textBlob)))
          return {
            ...p,
            _localPriority: exactCityHit ? 2 : (sameProvinceHit ? 1 : 0),
            distanceLabel: exactCityHit ? `${cityKey}实拍` : (sameProvinceHit ? `${provKey}推荐` : '')
          }
        })
        .sort((a, b) => {
          if (b._localPriority !== a._localPriority) return b._localPriority - a._localPriority
          return (b.createTs || 0) - (a.createTs || 0)
        })
    } else {
      filtered = [...filtered].sort((a, b) => {
        if (a.pinned !== b.pinned) return a.pinned ? -1 : 1
        return (b.createTs || 0) - (a.createTs || 0)
      })
    }

    const leftPosts = []
    const rightPosts = []
    filtered.forEach((item, idx) => {
      const withMotion = {
        ...item,
        // 仅对首屏前 6 张施加极轻的交错延迟（上限 200ms），自然不拖沓
        enterDelayMs: idx < 6 ? idx * 40 : 0
      }
      if (idx % 2 === 0) leftPosts.push(withMotion)
      else rightPosts.push(withMotion)
    })
    this.setData({ leftPosts, rightPosts })
  },

  selectTopTab(e) {
    const key = e.currentTarget.dataset.key || 'discover'
    const isSame = key === this.data.activeTopTab

    if (key === 'local') {
      if (isSame && this.data.userLocation) {
        // 已在同城 Tab 时，再次点击城市名（如「湘潭 ⌄」）直接进入高奢独立选城页
        this.openCityPicker()
        return
      }
      this.setData({ activeTopTab: 'local' }, () => {
        wx.pageScrollTo({ scrollTop: 0, duration: 200 })
        if (!this.data.userLocation) {
          this.triggerLocationAuth({ allowOpenSetting: true })
        } else {
          this.rebuildMasonry()
          this.loadCommunity({ silent: false, reason: 'tab' })
        }
      })
      return
    }

    if (isSame) {
      // 小红书经典交互：再次点击当前 Tab 平滑回顶并手动刷新
      wx.pageScrollTo({ scrollTop: 0, duration: 240 })
      this.loadCommunity({ silent: false, reason: 'pull' })
      return
    }

    this.setData({ activeTopTab: key }, () => {
      this.rebuildMasonry()
      wx.pageScrollTo({ scrollTop: 0, duration: 200 })
      this.loadCommunity({ silent: false, reason: 'tab' })
    })
  },

  goSearchPage() {
    wx.navigateTo({ url: '/pages/forum-search/forum-search' })
  },

  openPostDetail(e) {
    const id = e.currentTarget.dataset.id
    if (id) {
      wx.navigateTo({ url: `/pages/forum-detail/forum-detail?id=${id}` })
      return
    }
    const first = this.data.posts[0]
    if (first) wx.navigateTo({ url: `/pages/forum-detail/forum-detail?id=${first.id}` })
  },

  goPublishPage() {
    wx.navigateTo({ url: '/pages/publish/publish' })
  },

  goPublish() {
    this.goPublishPage()
  },

  async toggleLikePost(e) {
    const id = String(e.currentTarget.dataset.id || '')
    if (!id) return
    try {
      const res = await nailApi.reactPost(id, 'LIKE')
      const nowLiked = !!res.active
      const posts = (this.data.posts || []).map((p) => {
        if (p.id !== id) return p
        const nextLikes = res.likeCount != null ? res.likeCount : p.likes
        return {
          ...p,
          liked: nowLiked,
          justLiked: nowLiked,
          likes: nextLikes,
          likesText: formatLikesCount(nextLikes)
        }
      })
      nailStore.posts = posts
      this.setData({ posts }, () => this.rebuildMasonry())
      if (nowLiked) {
        if (this._likeAnimTimer) clearTimeout(this._likeAnimTimer)
        this._likeAnimTimer = setTimeout(() => {
          const cleared = (this.data.posts || []).map((p) => (p.justLiked ? { ...p, justLiked: false } : p))
          this.setData({ posts: cleared }, () => this.rebuildMasonry())
          this._likeAnimTimer = null
        }, 460)
      }
    } catch (err) {}
  },

  onShareAppMessage() {
    return {
      title: 'LUMI 美甲墙 · 真实上手实拍与高定灵感社区',
      path: '/pages/forum/forum'
    }
  },

  onShareTimeline() {
    return {
      title: 'LUMI 美甲墙 · 高定手工穿戴甲实拍社区'
    }
  }
})
