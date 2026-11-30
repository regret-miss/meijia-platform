import { nailStore } from '../../utils/mockData.js'
import { nailApi, ensureLogin, resolveMediaUrl } from '../../utils/api.js'
import { getNavMetrics } from '../../utils/layout.js'
import { navigateSmart } from '../../utils/nailHelpers.js'

const HISTORY_STORAGE_KEY = 'lumi_forum_search_history_v1'
const MAX_HISTORY_COUNT = 15

const NAIL_FALLBACK_COVERS = [
  '/static/images/nail-1.jpg',
  '/static/images/nail-2.jpg',
  '/static/images/nail-3.jpg',
  '/static/images/nail-4.jpg',
  '/static/images/nail-5.jpg',
  '/static/images/nail-6.jpg'
]

const CURATED_GUESS_POOL = [
  { keyword: '湘绣缠枝', tag: '热', tagType: 'hot' },
  { keyword: '杏仁甲', tag: '荐', tagType: 'pick' },
  { keyword: '短方圆', tag: '新', tagType: 'new' },
  { keyword: '苗银穿戴甲', tag: '热', tagType: 'hot' },
  { keyword: '显白穿戴甲', tag: '', tagType: '' },
  { keyword: '玻璃珠猫眼', tag: '荐', tagType: 'pick' },
  { keyword: '拍照机位', tag: '', tagType: '' },
  { keyword: '黄一白显白', tag: '热', tagType: 'hot' },
  { keyword: '非遗穿戴甲', tag: '新', tagType: 'new' },
  { keyword: '通勤短甲', tag: '', tagType: '' },
  { keyword: '甲型选择', tag: '', tagType: '' },
  { keyword: '自然光实拍', tag: '荐', tagType: 'pick' }
]

function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const ICONS = {
  back: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#181818" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <polyline points="15 18 9 12 15 6"/>
  </svg>`),
  search: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#181818" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
    <circle cx="10.8" cy="10.8" r="6.6"/>
    <path d="M16 16l4.2 4.2"/>
  </svg>`),
  searchMuted: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A9893" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <circle cx="10.8" cy="10.8" r="6.5"/>
    <path d="M16 16l4 4"/>
  </svg>`),
  searchAccent: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FF2442" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <circle cx="10.8" cy="10.8" r="6.5"/>
    <path d="M16 16l4 4"/>
  </svg>`),
  close: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#555555" stroke-width="2" stroke-linecap="round">
    <path d="M5.5 5.5l9 9M14.5 5.5l-9 9"/>
  </svg>`),
  clock: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A9893" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <circle cx="12" cy="12" r="8.5"/>
    <polyline points="12 7.5 12 12 15.2 13.8"/>
  </svg>`),
  hash: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FF2442" stroke-width="1.9" stroke-linecap="round">
    <line x1="9" y1="4" x2="7" y2="20"/>
    <line x1="17" y1="4" x2="15" y2="20"/>
    <line x1="4" y1="9.5" x2="20" y2="9.5"/>
    <line x1="3.5" y1="15" x2="19.5" y2="15"/>
  </svg>`),
  arrowFill: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#6E6C67" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <line x1="17" y1="17" x2="7" y2="7"/>
    <polyline points="7 15 7 7 15 7"/>
  </svg>`),
  trash: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8A85" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
    <polyline points="4 7 20 7"/>
    <path d="M9.5 7V4.8c0-.5.4-.8.9-.8h3.2c.5 0 .9.3.9.8V7"/>
    <path d="M6.5 7l1 12.2c.1.7.7 1.3 1.4 1.3h6.2c.7 0 1.3-.6 1.4-1.3L17.5 7"/>
  </svg>`),
  refresh: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#7A7873" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <path d="M20 11a8 8 0 0 0-14.5-4.6L4 8"/>
    <polyline points="4 4 4 8 8 8"/>
    <path d="M4 13a8 8 0 0 0 14.5 4.6L20 16"/>
    <polyline points="20 20 20 16 16 16"/>
  </svg>`),
  eye: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8A85" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
    <path d="M2 12s3.8-6.5 10-6.5S22 12 22 12s-3.8 6.5-10 6.5S2 12 2 12z"/>
    <circle cx="12" cy="12" r="2.8"/>
  </svg>`),
  eyeOff: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8A85" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
    <path d="M3 3l18 18"/>
    <path d="M10.5 5.6A9.8 9.8 0 0 1 12 5.5c6.2 0 10 6.5 10 6.5a17 17 0 0 1-3.2 4.1"/>
    <path d="M6.4 7.4C3.7 9.4 2 12 2 12s3.8 6.5 10 6.5c1.5 0 2.9-.3 4.1-.9"/>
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
  </svg>`)
}

function formatNum(n) {
  const num = Number(n) || 0
  if (num >= 10000) {
    const val = (num / 10000).toFixed(1)
    return `${val.endsWith('.0') ? val.slice(0, -2) : val}万`
  }
  return String(num)
}

function parseTimestamp(str) {
  if (!str) return 0
  const t = Date.parse(String(str).replace('T', ' ').replace(/-/g, '/'))
  return Number.isNaN(t) ? 0 : t
}

function splitHighlight(text, keyword) {
  const raw = String(text || '')
  const kw = String(keyword || '').trim()
  if (!kw) return [{ text: raw, hit: false }]
  const lowerRaw = raw.toLowerCase()
  const lowerKw = kw.toLowerCase()
  const parts = []
  let start = 0
  let pos = lowerRaw.indexOf(lowerKw, start)
  while (pos !== -1) {
    if (pos > start) parts.push({ text: raw.slice(start, pos), hit: false })
    parts.push({ text: raw.slice(pos, pos + kw.length), hit: true })
    start = pos + kw.length
    pos = lowerRaw.indexOf(lowerKw, start)
  }
  if (start < raw.length) parts.push({ text: raw.slice(start), hit: false })
  return parts.length ? parts : [{ text: raw, hit: false }]
}

function readHistory() {
  try {
    const list = wx.getStorageSync(HISTORY_STORAGE_KEY)
    return Array.isArray(list) ? list.filter((s) => typeof s === 'string' && s.trim()) : []
  } catch (e) {
    return []
  }
}

function saveHistory(list) {
  try {
    wx.setStorageSync(HISTORY_STORAGE_KEY, list)
  } catch (e) {}
}

const nav = getNavMetrics()

Page({
  data: {
    navPaddingTop: nav.navPaddingTop,
    navBarHeight: nav.navBarHeight,
    icons: ICONS,
    mode: 'discover', // 'discover' | 'suggest' | 'results'
    query: '',
    inputFocus: true,
    placeholderText: '湘绣缠枝 · 显白穿戴甲',
    historyList: [],
    visibleHistory: [],
    historyExpanded: false,
    editingHistory: false,
    hideGuess: false,
    guessPageIdx: 0,
    guessList: [],
    hotTopics: [],
    hotRankList: [],
    suggestions: [],
    allPosts: [],
    searching: false,
    refreshingResults: false,
    activeSort: 'relevance',
    onlyLinkedProduct: false,
    sortOptions: [
      { key: 'relevance', label: '综合' },
      { key: 'latest', label: '最新' },
      { key: 'hot', label: '最热' }
    ],
    totalMatched: 0,
    leftResults: [],
    rightResults: []
  },

  onLoad(options) {
    const historyList = readHistory()
    this.setData({
      historyList,
      visibleHistory: historyList.slice(0, 8)
    })
    this.buildGuessList(0)

    const initQuery = options && options.q ? decodeURIComponent(options.q) : ''
    this.loadIndexData().then(() => {
      if (initQuery) {
        this.executeSearch(initQuery)
      }
    })
  },

  onUnload() {
    if (this._suggestTimer) {
      clearTimeout(this._suggestTimer)
      this._suggestTimer = null
    }
    if (this._likeAnimTimer) {
      clearTimeout(this._likeAnimTimer)
      this._likeAnimTimer = null
    }
  },

  async loadIndexData() {
    try {
      await ensureLogin().catch(() => {})
      const [posts, topics] = await Promise.all([
        nailApi.listPosts('all', 50),
        nailApi.listHotTopics().catch(() => [])
      ])
      const heights = ['tall', 'medium', 'square', 'tall-sm']
      const mappedPosts = (posts || []).map((p, idx) => {
        const imgs = (p.images || []).map((u) => resolveMediaUrl(u)).filter(Boolean)
        const cover = imgs[0] || resolveMediaUrl(p.linkedProductThumb) || NAIL_FALLBACK_COVERS[idx % NAIL_FALLBACK_COVERS.length]
        const likes = p.likeCount || 0
        return {
          id: String(p.id),
          title: p.title || '',
          content: p.content || '',
          topicTag: p.topicTag || '#穿戴甲日常',
          author: p.authorName || 'LUMI 体验官',
          avatar: resolveMediaUrl(p.authorAvatar) || '/static/images/avatar-1.jpg',
          createTs: parseTimestamp(p.createTime),
          likes,
          likesText: formatNum(likes),
          stars: p.starCount || 0,
          views: p.viewCount || 0,
          commentCount: p.commentCount || 0,
          liked: !!p.liked,
          cover,
          imageCount: imgs.length || 1,
          aspectClass: heights[idx % heights.length],
          linkedProductId: p.linkedProductId || '',
          linkedProductName: p.linkedProductName || ''
        }
      })

      const mappedTopics = (topics || []).map((t) => ({
        rank: t.rank,
        title: t.topicTag,
        views: t.totalViews || 0
      }))

      // 构造融合抖音 + 小红书质感的美甲热搜榜（话题 + 高赞真实笔记）
      const rankItems = []
      const seenKw = new Set()
      mappedTopics.forEach((t, idx) => {
        const cleanKw = String(t.title || '').replace(/^#/, '')
        if (!cleanKw || seenKw.has(cleanKw)) return
        seenKw.add(cleanKw)
        rankItems.push({
          id: `topic-${idx}`,
          rank: rankItems.length + 1,
          title: t.title,
          keyword: cleanKw,
          heat: t.views || 500,
          heatText: formatNum(t.views || 500),
          badge: idx === 0 ? '爆' : (idx === 1 ? '热' : '新'),
          badgeType: idx === 0 ? 'boom' : (idx === 1 ? 'hot' : 'new')
        })
      })

      const byHot = [...mappedPosts].sort((a, b) => (b.likes * 3 + b.views) - (a.likes * 3 + a.views))
      byHot.forEach((p) => {
        if (rankItems.length >= 8) return
        const kw = p.title.slice(0, 14)
        if (!kw || seenKw.has(kw)) return
        seenKw.add(kw)
        const heat = (p.views || 0) + (p.likes || 0) * 6
        rankItems.push({
          id: `post-${p.id}`,
          rank: rankItems.length + 1,
          title: p.title,
          keyword: kw,
          heat,
          heatText: formatNum(heat),
          badge: rankItems.length < 3 ? '热' : '',
          badgeType: 'hot'
        })
      })

      const firstHot = rankItems[0] ? `搜「${rankItems[0].keyword}」或穿戴甲款式` : '搜款式、话题或达人笔记'

      this.setData({
        allPosts: mappedPosts,
        hotTopics: mappedTopics,
        hotRankList: rankItems,
        placeholderText: firstHot
      })
      this.buildGuessList(this.data.guessPageIdx, mappedTopics)
    } catch (e) {
      const cached = nailStore.posts || []
      this.setData({ allPosts: cached })
    }
  },

  buildGuessList(pageIdx = 0, topics = null) {
    const topicList = topics || this.data.hotTopics || []
    const dynamic = topicList
      .map((t, i) => ({
        keyword: String(t.title || '').replace(/^#/, ''),
        tag: i === 0 ? '热' : (i === 1 ? '新' : ''),
        tagType: i === 0 ? 'hot' : (i === 1 ? 'new' : '')
      }))
      .filter((x) => x.keyword)

    const merged = []
    const seen = new Set()
    ;[...dynamic, ...CURATED_GUESS_POOL].forEach((item) => {
      if (!seen.has(item.keyword)) {
        seen.add(item.keyword)
        merged.push(item)
      }
    })

    const pageSize = 6
    const total = merged.length || 1
    const offset = (pageIdx * pageSize) % total
    const picked = []
    for (let i = 0; i < Math.min(pageSize, total); i += 1) {
      picked.push(merged[(offset + i) % total])
    }
    this.setData({ guessList: picked, guessPageIdx: pageIdx })
  },

  goBack() {
    wx.navigateBack({
      fail: () => navigateSmart('/pages/forum/forum')
    })
  },

  onInputFocus() {
    const q = (this.data.query || '').trim()
    this.setData({ inputFocus: true })
    if (q && this.data.mode === 'results') {
      this.updateSuggestions(q)
      this.setData({ mode: 'suggest' })
    }
  },

  onQueryInput(e) {
    const val = e.detail.value || ''
    const trimmed = val.trim()
    this.setData({ query: val })

    if (this._suggestTimer) clearTimeout(this._suggestTimer)
    if (!trimmed) {
      this.setData({ mode: 'discover', suggestions: [] })
      return
    }
    this.setData({ mode: 'suggest' })
    this._suggestTimer = setTimeout(() => {
      this.updateSuggestions(trimmed)
    }, 100)
  },

  updateSuggestions(keyword) {
    const kw = String(keyword || '').trim()
    if (!kw) {
      this.setData({ suggestions: [] })
      return
    }
    const lower = kw.toLowerCase()
    const list = []
    const seen = new Set()

    const pushItem = (candidate, kind, badge = '') => {
      const text = String(candidate || '').trim()
      if (!text) return
      const key = text.toLowerCase()
      if (seen.has(key)) return
      if (!key.includes(lower)) return
      seen.add(key)
      list.push({
        id: `${kind}-${list.length}`,
        keyword: text,
        kind,
        badge,
        parts: splitHighlight(text, kw)
      })
    }

    // 1. 历史记录优先联想
    ;(this.data.historyList || []).forEach((h) => pushItem(h, 'history', '历史'))
    // 2. 话题联想
    ;(this.data.hotTopics || []).forEach((t) => pushItem(t.title, 'topic', '话题'))
    // 3. 帖子标题、话题、关联商品、作者自动匹配
    ;(this.data.allPosts || []).forEach((p) => {
      pushItem(p.topicTag, 'topic', '话题')
      pushItem(p.title, 'post', '')
      if (p.linkedProductName) pushItem(p.linkedProductName, 'product', '同款')
      pushItem(p.author, 'author', '达人')
    })
    // 4. 精选词库补充联想
    CURATED_GUESS_POOL.forEach((g) => pushItem(g.keyword, 'guess', g.tag || ''))

    this.setData({ suggestions: list.slice(0, 10) })
  },

  clearInput() {
    if (this._suggestTimer) clearTimeout(this._suggestTimer)
    this.setData({
      query: '',
      mode: 'discover',
      suggestions: [],
      inputFocus: true
    })
  },

  // 回车搜索 / 点击搜索按钮
  onConfirmSearch() {
    let kw = (this.data.query || '').trim()
    if (!kw) {
      // 未输入时直接搜第一位热搜词，对标抖音/小红书体验
      const topHot = this.data.hotRankList[0]
      kw = topHot ? topHot.keyword : '湘绣缠枝'
    }
    this.executeSearch(kw)
  },

  tapSuggestion(e) {
    const kw = (e.currentTarget.dataset.keyword || '').trim()
    if (kw) this.executeSearch(kw)
  },

  fillSuggestion(e) {
    const kw = (e.currentTarget.dataset.keyword || '').trim()
    if (!kw) return
    this.setData({ query: kw, mode: 'suggest', inputFocus: true })
    this.updateSuggestions(kw)
  },

  tapHistoryChip(e) {
    if (this.data.editingHistory) return
    const kw = (e.currentTarget.dataset.keyword || '').trim()
    if (kw) this.executeSearch(kw)
  },

  tapHotKeyword(e) {
    const kw = (e.currentTarget.dataset.keyword || '').trim()
    if (kw) this.executeSearch(kw)
  },

  recordHistory(keyword) {
    const kw = String(keyword || '').trim()
    if (!kw) return
    const prev = readHistory().filter((item) => item.toLowerCase() !== kw.toLowerCase())
    const next = [kw, ...prev].slice(0, MAX_HISTORY_COUNT)
    saveHistory(next)
    this.setData({
      historyList: next,
      visibleHistory: this.data.historyExpanded ? next : next.slice(0, 8)
    })
  },

  toggleEditHistory() {
    this.setData({ editingHistory: !this.data.editingHistory })
  },

  removeHistoryItem(e) {
    const kw = e.currentTarget.dataset.keyword
    const next = (this.data.historyList || []).filter((item) => item !== kw)
    saveHistory(next)
    this.setData({
      historyList: next,
      visibleHistory: this.data.historyExpanded ? next : next.slice(0, 8),
      editingHistory: next.length > 0 ? this.data.editingHistory : false
    })
  },

  confirmClearHistory() {
    wx.showModal({
      title: '清空搜索历史',
      content: '确定删除全部历史搜索记录吗？',
      confirmColor: '#FF2442',
      success: (res) => {
        if (!res.confirm) return
        saveHistory([])
        this.setData({
          historyList: [],
          visibleHistory: [],
          editingHistory: false,
          historyExpanded: false
        })
      }
    })
  },

  toggleExpandHistory() {
    const expanded = !this.data.historyExpanded
    this.setData({
      historyExpanded: expanded,
      visibleHistory: expanded ? this.data.historyList : this.data.historyList.slice(0, 8)
    })
  },

  refreshGuessList() {
    this.buildGuessList((this.data.guessPageIdx || 0) + 1)
  },

  toggleHideGuess() {
    this.setData({ hideGuess: !this.data.hideGuess })
  },

  async executeSearch(keyword) {
    const kw = String(keyword || '').trim()
    if (!kw) return
    if (this._suggestTimer) clearTimeout(this._suggestTimer)

    this.recordHistory(kw)
    this.setData({
      query: kw,
      mode: 'results',
      inputFocus: false,
      searching: this.data.allPosts.length === 0
    })

    if (this.data.allPosts.length === 0) {
      await this.loadIndexData()
    }
    this.setData({ searching: false })
    this.computeResults()
  },

  computeResults() {
    const kw = (this.data.query || '').trim()
    const cleanKw = kw.replace(/^#/, '').toLowerCase()
    const rawLower = kw.toLowerCase()
    const hidden = Array.isArray(nailStore.hiddenPostIds) ? nailStore.hiddenPostIds : []

    let matched = (this.data.allPosts || []).filter((p) => {
      if (hidden.includes(String(p.id))) return false
      if (this.data.onlyLinkedProduct && !p.linkedProductId) return false
      const fields = [p.title, p.content, p.topicTag, p.author, p.linkedProductName]
        .map((s) => String(s || '').toLowerCase())
      return fields.some((f) => f.includes(rawLower) || (cleanKw && f.includes(cleanKw)))
    })

    // 相关性打分（标题命中 > 话题命中 > 商品/作者命中 > 正文命中）
    const scoreOf = (p) => {
      let s = 0
      const t = String(p.title || '').toLowerCase()
      const tag = String(p.topicTag || '').toLowerCase()
      const prod = String(p.linkedProductName || '').toLowerCase()
      const auth = String(p.author || '').toLowerCase()
      if (t.includes(rawLower) || (cleanKw && t.includes(cleanKw))) s += 100
      if (tag.includes(rawLower) || (cleanKw && tag.includes(cleanKw))) s += 70
      if (prod.includes(rawLower) || (cleanKw && prod.includes(cleanKw))) s += 50
      if (auth.includes(rawLower) || (cleanKw && auth.includes(cleanKw))) s += 40
      return s + (p.likes || 0) * 0.1
    }

    if (this.data.activeSort === 'latest') {
      matched = [...matched].sort((a, b) => (b.createTs || 0) - (a.createTs || 0))
    } else if (this.data.activeSort === 'hot') {
      matched = [...matched].sort((a, b) => ((b.likes || 0) * 3 + (b.views || 0)) - ((a.likes || 0) * 3 + (a.views || 0)))
    } else {
      matched = [...matched].sort((a, b) => scoreOf(b) - scoreOf(a))
    }

    const highlightTarget = kw.replace(/^#/, '') || kw
    const leftResults = []
    const rightResults = []
    matched.forEach((item, idx) => {
      const enriched = {
        ...item,
        enterDelayMs: idx < 6 ? idx * 36 : 0,
        titleParts: splitHighlight(item.title, highlightTarget)
      }
      if (idx % 2 === 0) leftResults.push(enriched)
      else rightResults.push(enriched)
    })

    this.setData({
      totalMatched: matched.length,
      leftResults,
      rightResults
    })
  },

  selectSort(e) {
    const key = e.currentTarget.dataset.key || 'relevance'
    if (key === this.data.activeSort) return
    this.setData({ activeSort: key }, () => this.computeResults())
  },

  toggleLinkedOnly() {
    this.setData({ onlyLinkedProduct: !this.data.onlyLinkedProduct }, () => this.computeResults())
  },

  async onPullDownRefresh() {
    await this.loadIndexData()
    if (this.data.mode === 'results') this.computeResults()
    wx.stopPullDownRefresh()
  },

  async onReachBottom() {
    if (this.data.mode !== 'results' || this.data.refreshingResults) return
    this.setData({ refreshingResults: true })
    await this.loadIndexData()
    this.computeResults()
    this.setData({ refreshingResults: false })
  },

  openPostDetail(e) {
    const id = e.currentTarget.dataset.id
    if (id) wx.navigateTo({ url: `/pages/forum-detail/forum-detail?id=${id}` })
  },

  async toggleLikePost(e) {
    const id = String(e.currentTarget.dataset.id || '')
    if (!id) return
    try {
      const res = await nailApi.reactPost(id, 'LIKE')
      const nowLiked = !!res.active
      const allPosts = (this.data.allPosts || []).map((p) => {
        if (p.id !== id) return p
        const nextLikes = res.likeCount != null ? res.likeCount : p.likes
        return {
          ...p,
          liked: nowLiked,
          justLiked: nowLiked,
          likes: nextLikes,
          likesText: formatNum(nextLikes)
        }
      })
      nailStore.posts = allPosts
      this.setData({ allPosts }, () => this.computeResults())
      if (nowLiked) {
        if (this._likeAnimTimer) clearTimeout(this._likeAnimTimer)
        this._likeAnimTimer = setTimeout(() => {
          const cleared = (this.data.allPosts || []).map((p) => (p.justLiked ? { ...p, justLiked: false } : p))
          this.setData({ allPosts: cleared }, () => this.computeResults())
          this._likeAnimTimer = null
        }, 460)
      }
    } catch (err) {}
  }
})
