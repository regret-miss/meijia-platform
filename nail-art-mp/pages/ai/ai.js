import { nailStore } from '../../utils/mockData.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getHeaderTopPx } from '../../utils/layout.js'
import { syncTabBar, setTabBarHidden, NAIL_SIZE_PRESETS, showNailMeasureGuide } from '../../utils/nailHelpers.js'

const DRAFT_KEY = 'lumi_ai_draft_v1'
const POINTS_PER_GEN = 10

function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const AI_ICONS = {
  upload: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#171513" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="17 8 12 3 7 8"/><line x1="12" y1="3" x2="12" y2="15"/></svg>`),
  gallery: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#171513" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="3"/><circle cx="8.5" cy="8.5" r="1.5"/><path d="M21 15l-5-5L5 21"/></svg>`),
  boutique: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#171513" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M6 3h12l4 6-10 12L2 9l4-6z"/><path d="M2 9h20"/><path d="M12 21L8.5 9 12 3l3.5 6L12 21z"/></svg>`),
  close: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#171513" stroke-width="1.6" stroke-linecap="round"><line x1="6" y1="6" x2="18" y2="18"/><line x1="18" y1="6" x2="6" y2="18"/></svg>`),
  zoom: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FFFFFF" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 3 21 3 21 9"/><polyline points="9 21 3 21 3 15"/><line x1="21" y1="3" x2="14" y2="10"/><line x1="3" y1="21" x2="10" y2="14"/></svg>`),
  checkGold: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#F5DFAF" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><polyline points="20 6 9 17 4 12"/></svg>`),
  checkDark: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FFFFFF" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><polyline points="20 6 9 17 4 12"/></svg>`),
  chevron: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8478" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><polyline points="9 18 15 12 9 6"/></svg>`)
}

const CREATIVE_MODES = [
  { key: 'ON_HAND', label: '真人上手' },
  { key: 'DESIGN_BOARD', label: '十指排版' },
  { key: 'SINGLE_NAIL', label: '单枚微距' }
]

const SHAPE_LIST = [
  { value: '短方圆 · 13mm', name: '短方圆', mm: '13mm' },
  { value: '短杏仁 · 14mm', name: '短杏仁', mm: '14mm' },
  { value: '长椭圆 · 15mm', name: '长椭圆', mm: '15mm' },
  { value: '杏仁甲 · 16mm', name: '杏仁甲', mm: '16mm' },
  { value: '芭蕾甲 · 18mm', name: '芭蕾甲', mm: '18mm' }
]
const SHAPE_OPTIONS = SHAPE_LIST.map((s) => s.value)

const FINISH_OPTIONS = ['丝绒猫眼', '非遗湘绣', '果冻透色', '立体雕花', '镜面金属', '光晕渐变']

const REF_STRATEGIES = [
  { key: 'KEEP_PALETTE', label: '保留配色与工艺' },
  { key: 'KEEP_LAYOUT', label: '保留构图与甲型' },
  { key: 'REINTERPRET', label: '参考氛围改款' }
]

const PROMPT_PRESETS = [
  { label: '非遗湘绣缠枝', text: '湖湘非遗湘绣缠枝莲纹样，乳白玉釉底色配细金丝线描，温润清透显白' },
  { label: '青提玻璃珠猫眼', text: '清透青提冰萃绿渐变，高密瓷白玻璃珠猫眼追光，镜面封层显手白' },
  { label: '苗银甜酷星轨', text: '冰透月光底色叠加手工苗银立体浮雕纹样，极细银边勾勒，甜酷高定' },
  { label: '通勤蜜桃腮红', text: '低饱和裸粉果冻腮红晕染，微法式月光极光细闪，温柔高级通勤款' }
]

const ATELIER_ARCHIVE_REFS = [
  {
    id: 'atelier-1',
    title: '湘绣缠枝玉釉',
    subtitle: '非遗高定 · 杏仁甲',
    tag: '非遗湘绣',
    image: '/static/images/nail-1.jpg',
    rawUrl: '/static/images/nail-1.jpg',
    promptHint: '湖湘非遗湘绣缠枝莲纹样，乳白玉釉底色配细金丝线描，清透显白高定'
  },
  {
    id: 'atelier-2',
    title: '青提玻璃珠猫眼',
    subtitle: '追光玻璃珠 · 短杏仁',
    tag: '猫眼极光',
    image: '/static/images/nail-2.jpg',
    rawUrl: '/static/images/nail-2.jpg',
    promptHint: '清透青提冰萃绿玻璃珠猫眼，瓷白追光高密细闪，镜面封层显手白'
  },
  {
    id: 'atelier-3',
    title: '月光海盐冰透极光',
    subtitle: '果冻冰透 · 杏仁甲',
    tag: '猫眼极光',
    image: '/static/images/nail-3.jpg',
    rawUrl: '/static/images/nail-3.jpg',
    promptHint: '月光海盐冰透极光果冻甲，清透水光折射柔雾珠光，纯欲显白高级感'
  },
  {
    id: 'atelier-4',
    title: '苗银星轨立体浮雕',
    subtitle: '千禧甜酷 · 芭蕾甲',
    tag: '甜酷辣妹',
    image: '/static/images/nail-4.jpg',
    rawUrl: '/static/images/nail-4.jpg',
    promptHint: '冰透底色叠加手工苗银立体浮雕星轨，极细液态银边勾勒，甜酷高定'
  },
  {
    id: 'atelier-5',
    title: '法式蜜桃柔雾腮红',
    subtitle: '温柔气血感 · 短方圆',
    tag: '法式温柔',
    image: '/static/images/nail-5.jpg',
    rawUrl: '/static/images/nail-5.jpg',
    promptHint: '低饱和裸粉蜜桃腮红渐变，微法式极光细闪边，职场通勤温柔显白'
  },
  {
    id: 'atelier-6',
    title: '鎏金琥珀玳瑁晕染',
    subtitle: '复古轻奢 · 长椭圆',
    tag: '法式温柔',
    image: '/static/images/nail-6.jpg',
    rawUrl: '/static/images/nail-6.jpg',
    promptHint: '焦糖琥珀玳瑁晕染叠加细碎金箔，光疗厚封层琉璃质感，复古轻奢显白'
  }
]

const REF_FILTER_TAGS = ['全部', '非遗湘绣', '猫眼极光', '法式温柔', '甜酷辣妹']

const STAGE_LABELS = [
  '1/3 正在解析肤色与工艺偏好...',
  '2/3 正在对齐甲型比例与参考构图...',
  '3/3 Seedream 2K 高清穿戴甲精绘渲染中...'
]

function rankSimilarProducts(products, promptText, finish, shape) {
  const list = Array.isArray(products) ? products : []
  if (!list.length) return []
  const hay = `${promptText || ''} ${finish || ''} ${shape || ''}`.toLowerCase()
  const keywords = [
    { re: /湘绣|非遗|缠枝|刺绣|婚甲|山茶/, cat: 'wedding', kw: '湘绣' },
    { re: /苗银|银|金属|辣妹|星轨|y2k/, cat: 'y2k', kw: '苗银' },
    { re: /猫眼|青提|抹茶|玻璃珠|绿/, cat: 'cat-eye', kw: '猫眼' },
    { re: /极光|冰透|海盐|月光|果冻/, cat: 'aurora', kw: '极光' },
    { re: /法式|腮红|琥珀|裸粉|复古/, cat: 'french', kw: '法式' }
  ]
  const scored = list.map((p, idx) => {
    let score = 10 - idx * 0.2
    const pText = `${p.name || ''} ${p.subtitle || ''} ${p.categoryLabel || ''}`.toLowerCase()
    for (const rule of keywords) {
      if (rule.re.test(hay)) {
        if (p.category === rule.cat) score += 25
        if (pText.includes(rule.kw)) score += 20
      }
    }
    if (shape && p.shape && shape.includes(p.shape.slice(0, 2))) score += 10
    return { ...p, _score: score, priceStr: Number(p.price || 0).toFixed(0) }
  })
  scored.sort((a, b) => b._score - a._score)
  return scored.slice(0, 3)
}

Page({
  data: {
    headerTopPx: getHeaderTopPx(),
    icons: AI_ICONS,
    prompt: '',
    creativeModes: CREATIVE_MODES,
    selectedMode: 'ON_HAND',
    shapeList: SHAPE_LIST,
    shapeOptions: SHAPE_OPTIONS,
    selectedShape: '杏仁甲 · 16mm',
    finishOptions: FINISH_OPTIONS,
    selectedFinish: '丝绒猫眼',
    refStrategies: REF_STRATEGIES,
    selectedRefStrategy: 'KEEP_PALETTE',
    promptPresets: PROMPT_PRESETS,
    usePersonalTone: true,
    userSkinTone: '黄一白',
    userNailSize: 'M码 (16/12/13/12/9mm)',
    sizePresets: NAIL_SIZE_PRESETS,
    // 积分体系（与真实后端 dailyLimit / remaining 联动，1 次 = 10 积分）
    pointsPerGen: POINTS_PER_GEN,
    quotaLimit: 10,
    quotaRemaining: 10,
    pointsRemaining: 100,
    pointsLimit: 100,
    historyWorkCount: 0,
    // 参考图
    refImage: '',
    refSourceLabel: '',
    uploadingRef: false,
    // 站内选参考图抽屉（美甲墙帖子图 / 商城款式图 / 工坊典藏库）
    refPickerOpen: false,
    refPickerLoading: false,
    refPickerTab: 'posts',
    refFilterTags: REF_FILTER_TAGS,
    refActiveFilter: '全部',
    refShowFilter: false,
    refPostItems: [],
    refProductItems: [],
    refAtelierItems: ATELIER_ARCHIVE_REFS,
    refDisplayItems: [],
    refDraftSelected: null,
    // 生成状态（分阶段非阻塞进度）
    loading: false,
    stageIdx: 0,
    stageText: STAGE_LABELS[0],
    resultImg: '',
    resultArtworkId: '',
    similarProducts: [],
    // 来图定制穿戴甲抽屉
    customModalOpen: false,
    customNailSize: 'M码 (16/12/13/12/9mm)',
    customNote: '',
    submittingCustom: false
  },

  onLoad() {
    this.restoreDraft()
  },

  onShow() {
    syncTabBar(this, 'ai')
    this.refreshQuotaAndWorks()
    this.loadCatalogAndProfile()

    const draft = nailStore.pendingAiDraft
    if (draft) {
      nailStore.pendingAiDraft = null
      const updates = {}
      if (draft.prompt) updates.prompt = draft.prompt
      if (draft.refImage) {
        updates.refImage = resolveMediaUrl(draft.refImage)
        updates.refSourceLabel = draft.refSourceLabel || '已导入参考图'
      }
      if (draft.shape) {
        const matched = SHAPE_OPTIONS.find((s) => s.includes(draft.shape.split(' ')[0]))
        if (matched) updates.selectedShape = matched
      }
      if (Object.keys(updates).length) {
        this.setData(updates, () => this.persistDraft())
      }
    }
  },

  onHide() {
    if (this.data.refPickerOpen || this.data.customModalOpen) {
      this.setData({ refPickerOpen: false, customModalOpen: false })
    }
    setTabBarHidden(this, false)
  },

  onUnload() {
    this.stopStageTimer()
    setTabBarHidden(this, false)
  },

  restoreDraft() {
    try {
      const saved = wx.getStorageSync(DRAFT_KEY)
      if (saved && typeof saved === 'object') {
        const updates = {}
        if (typeof saved.prompt === 'string') updates.prompt = saved.prompt
        if (saved.selectedShape && SHAPE_OPTIONS.includes(saved.selectedShape)) updates.selectedShape = saved.selectedShape
        if (saved.selectedFinish && FINISH_OPTIONS.includes(saved.selectedFinish)) updates.selectedFinish = saved.selectedFinish
        if (saved.selectedMode) updates.selectedMode = saved.selectedMode
        if (Object.keys(updates).length) this.setData(updates)
      }
    } catch (e) {}
  },

  persistDraft() {
    try {
      wx.setStorageSync(DRAFT_KEY, {
        prompt: this.data.prompt,
        selectedShape: this.data.selectedShape,
        selectedFinish: this.data.selectedFinish,
        selectedMode: this.data.selectedMode
      })
    } catch (e) {}
  },

  async loadCatalogAndProfile() {
    const [profile, products] = await Promise.all([
      nailApi.getProfile().catch(() => null),
      nailStore.products && nailStore.products.length
        ? Promise.resolve(nailStore.products)
        : nailApi.listProducts().catch(() => [])
    ])
    if (products && products.length) nailStore.products = products
    const updates = {}
    if (profile) {
      if (profile.skinTone) updates.userSkinTone = profile.skinTone
      if (profile.nailSize) {
        updates.userNailSize = profile.nailSize
        updates.customNailSize = profile.nailSize
      }
      if (profile.preferredShape && !this.data.prompt) {
        const matched = SHAPE_OPTIONS.find((s) => s.includes(profile.preferredShape))
        if (matched) updates.selectedShape = matched
      }
    }
    if (this.data.resultImg) {
      updates.similarProducts = rankSimilarProducts(
        nailStore.products,
        this.data.prompt,
        this.data.selectedFinish,
        this.data.selectedShape
      )
    }
    if (Object.keys(updates).length) this.setData(updates)
  },

  refreshQuotaAndWorks() {
    nailApi.getAiQuota()
      .then((q) => {
        if (q) {
          const limit = Number(q.dailyLimit || 10)
          const remaining = Number(q.remaining != null ? q.remaining : 10)
          this.setData({
            quotaLimit: limit,
            quotaRemaining: remaining,
            pointsLimit: limit * POINTS_PER_GEN,
            pointsRemaining: remaining * POINTS_PER_GEN
          })
        }
      })
      .catch(() => {})
    nailApi.listAiArtworks()
      .then((list) => {
        this.setData({ historyWorkCount: (list || []).length })
      })
      .catch(() => {})
  },

  onPromptInput(e) {
    this.setData({ prompt: e.detail.value }, () => this.persistDraft())
  },

  applyPreset(e) {
    const text = e.currentTarget.dataset.text || ''
    if (!text) return
    this.setData({ prompt: text }, () => this.persistDraft())
  },

  selectMode(e) {
    const mode = e.currentTarget.dataset.mode
    if (mode) this.setData({ selectedMode: mode }, () => this.persistDraft())
  },

  selectShape(e) {
    const shape = e.currentTarget.dataset.shape
    if (shape) this.setData({ selectedShape: shape }, () => this.persistDraft())
  },

  selectFinish(e) {
    const finish = e.currentTarget.dataset.finish
    if (finish) this.setData({ selectedFinish: finish }, () => this.persistDraft())
  },

  selectRefStrategy(e) {
    const key = e.currentTarget.dataset.key
    if (key) this.setData({ selectedRefStrategy: key })
  },

  togglePersonalTone() {
    this.setData({ usePersonalTone: !this.data.usePersonalTone })
  },

  goAiWorks() {
    wx.navigateTo({ url: '/pages/ai-works/ai-works' })
  },

  goEditProfile() {
    wx.navigateTo({ url: '/pages/user-edit/user-edit' })
  },

  // ===== 三渠道参考图：本地相册 / 美甲墙帖子图 / 商城款式图 =====
  chooseRef() {
    if (this.data.uploadingRef) return
    wx.chooseImage({
      count: 1,
      sizeType: ['original', 'compressed'],
      success: async (res) => {
        const localPath = res && res.tempFilePaths && res.tempFilePaths[0]
        if (!localPath) return
        this.setData({ uploadingRef: true })
        wx.showLoading({ title: '上传参考图...' })
        try {
          const url = await nailApi.uploadImage(localPath)
          this.setData({ refImage: url, refSourceLabel: '本地上传参考图' })
          wx.showToast({ title: '参考图已载入', icon: 'success' })
        } catch (e) {
          wx.showToast({ title: getFriendlyErrorMessage(e, '参考图上传失败'), icon: 'none' })
        } finally {
          wx.hideLoading()
          this.setData({ uploadingRef: false })
        }
      }
    })
  },

  inferRefTag(text = '') {
    const s = String(text || '').toLowerCase()
    if (/湘绣|非遗|缠枝|婚甲|刺绣|山茶/.test(s)) return '非遗湘绣'
    if (/猫眼|极光|冰透|青提|玻璃珠|月光|海盐/.test(s)) return '猫眼极光'
    if (/苗银|辣妹|星轨|金属|y2k|银/.test(s)) return '甜酷辣妹'
    return '法式温柔'
  },

  computeRefDisplayItems(tab, filterTag, postItems, prodItems) {
    const curTab = tab || this.data.refPickerTab
    const curFilter = filterTag || this.data.refActiveFilter || '全部'
    const posts = postItems || this.data.refPostItems || []
    const prods = prodItems || this.data.refProductItems || []
    const sourceList = curTab === 'posts'
      ? posts
      : curTab === 'products'
        ? prods
        : (this.data.refAtelierItems || ATELIER_ARCHIVE_REFS)
    if (curFilter === '全部') return sourceList
    return sourceList.filter((it) => it.tag === curFilter)
  },

  async openRefPicker(e) {
    const tab = (e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.tab) || 'posts'
    setTabBarHidden(this, true)
    this.setData({
      refPickerOpen: true,
      refPickerLoading: true,
      refPickerTab: tab,
      refActiveFilter: '全部',
      refDraftSelected: null
    })
    const [posts, products] = await Promise.all([
      nailApi.listPosts('all', 24).catch(() => []),
      nailStore.products && nailStore.products.length
        ? Promise.resolve(nailStore.products)
        : nailApi.listProducts().catch(() => [])
    ])
    const postItems = (posts || []).map((p) => {
      const img = resolveMediaUrl((p.images && p.images[0]) || p.linkedProductThumb)
      const hint = `${p.topicTag || ''} ${p.title || ''}`.trim()
      return {
        id: `post-${p.id}`,
        source: 'post',
        title: (p.title || '美甲墙实拍').trim(),
        subtitle: p.topicTag || '达人实拍灵感',
        tag: this.inferRefTag(hint),
        image: img || '/static/images/nail-1.jpg',
        rawUrl: (p.images && p.images[0]) || p.linkedProductThumb || img || '',
        promptHint: hint
      }
    }).filter((it) => it.image)

    const prodItems = (products || []).map((p) => {
      const hint = `${p.name || ''}，${p.subtitle || ''}`.trim()
      return {
        id: `prod-${p.id}`,
        source: 'product',
        title: (p.name || '高定穿戴甲').split(' · ')[0],
        subtitle: `${p.shape || '杏仁甲'} · ${p.categoryLabel || '高定穿戴甲'}`,
        tag: this.inferRefTag(hint),
        image: p.image || '/static/images/nail-1.jpg',
        rawUrl: p.image || '',
        promptHint: hint
      }
    })

    const display = this.computeRefDisplayItems(tab, '全部', postItems, prodItems)
    const showFilter = (tab === 'posts' ? postItems.length : tab === 'products' ? prodItems.length : ATELIER_ARCHIVE_REFS.length) >= 4
    this.setData({
      refPickerLoading: false,
      refPostItems: postItems,
      refProductItems: prodItems,
      refDisplayItems: display,
      refShowFilter: showFilter
    })
  },

  switchRefPickerTab(e) {
    const tab = e.currentTarget.dataset.tab || 'posts'
    const display = this.computeRefDisplayItems(tab, '全部')
    const totalInTab = tab === 'posts'
      ? (this.data.refPostItems || []).length
      : tab === 'products'
        ? (this.data.refProductItems || []).length
        : (this.data.refAtelierItems || []).length
    this.setData({
      refPickerTab: tab,
      refActiveFilter: '全部',
      refDisplayItems: display,
      refShowFilter: totalInTab >= 4
    })
  },

  selectRefFilter(e) {
    const tag = e.currentTarget.dataset.tag || '全部'
    const display = this.computeRefDisplayItems(this.data.refPickerTab, tag)
    this.setData({
      refActiveFilter: tag,
      refDisplayItems: display
    })
  },

  selectRefCandidate(e) {
    const id = String(e.currentTarget.dataset.id || '')
    if (!id) return
    const item = (this.data.refDisplayItems || []).find((it) => it.id === id)
    if (!item) return
    this.setData({ refDraftSelected: item })
  },

  previewPickerImage(e) {
    const url = e.currentTarget.dataset.url || ''
    if (!url) return
    const urls = (this.data.refDisplayItems || []).map((it) => it.image).filter(Boolean)
    wx.previewImage({
      current: url,
      urls: urls.length ? urls : [url]
    })
  },

  confirmPickSiteRef() {
    const item = this.data.refDraftSelected
    if (!item) {
      wx.showToast({ title: '请先轻点选择一张灵感图', icon: 'none' })
      return
    }
    const sourcePrefix = item.source === 'product'
      ? '商城高定'
      : item.source === 'post'
        ? '美甲墙'
        : '工坊典藏'
    const updates = {
      refImage: item.image || item.rawUrl,
      refSourceLabel: `${sourcePrefix} · ${item.title}`,
      refPickerOpen: false,
      refDraftSelected: null
    }
    if (!this.data.prompt.trim() && item.promptHint) {
      updates.prompt = `参考「${item.title}」改款，${item.promptHint}，光疗级镜面封层更显手白`
    }
    this.setData(updates, () => this.persistDraft())
    setTabBarHidden(this, false)
    wx.showToast({ title: '已载入参考图', icon: 'success' })
  },

  switchToAlbumFromPicker() {
    this.closeRefPicker()
    this.chooseRef()
  },

  closeRefPicker() {
    this.setData({ refPickerOpen: false, refDraftSelected: null })
    setTabBarHidden(this, false)
  },

  pickSiteRefImage(e) {
    this.selectRefCandidate(e)
  },

  clearRef() {
    this.setData({ refImage: '', refSourceLabel: '' })
  },

  // ===== 分阶段进度生图（消耗积分） =====
  startStageTimer() {
    this.stopStageTimer()
    this.setData({ stageIdx: 0, stageText: STAGE_LABELS[0] })
    let step = 0
    this._stageTimer = setInterval(() => {
      if (step < STAGE_LABELS.length - 1) {
        step += 1
        this.setData({ stageIdx: step, stageText: STAGE_LABELS[step] })
      }
    }, 3500)
  },

  stopStageTimer() {
    if (this._stageTimer) {
      clearInterval(this._stageTimer)
      this._stageTimer = null
    }
  },

  buildEnrichedPrompt() {
    const base = (this.data.prompt || '').trim()
    const modeObj = CREATIVE_MODES.find((m) => m.key === this.data.selectedMode)
    const parts = [base]
    if (this.data.selectedFinish && !base.includes(this.data.selectedFinish)) {
      parts.push(`工艺：${this.data.selectedFinish}`)
    }
    if (modeObj) {
      parts.push(`呈现：${modeObj.label}`)
    }
    if (this.data.usePersonalTone && this.data.userSkinTone) {
      parts.push(`适配${this.data.userSkinTone}肤色显白`)
    }
    if (this.data.refImage) {
      const strat = REF_STRATEGIES.find((s) => s.key === this.data.selectedRefStrategy)
      if (strat) parts.push(`参考策略：${strat.label}`)
    }
    return parts.join('，')
  },

  async generateImage() {
    const p = (this.data.prompt || '').trim()
    if (!p) {
      wx.showToast({ title: '请先输入美甲风格描述或点击灵感词', icon: 'none' })
      return
    }
    if (this.data.quotaRemaining <= 0) {
      wx.showToast({ title: '今日灵感积分已用完，明日自动重置', icon: 'none' })
      return
    }
    if (this.data.loading) return

    this.setData({ loading: true })
    this.startStageTimer()
    try {
      const enriched = this.buildEnrichedPrompt()
      const artwork = await nailApi.generateAiNail({
        prompt: p,
        refImageUrl: this.data.refImage || '',
        shape: this.data.selectedShape || SHAPE_OPTIONS[2],
        creativeMode: this.data.selectedMode || 'ON_HAND',
        aspectRatio: this.data.selectedMode === 'ON_HAND' ? '3:4' : '1:1',
        finish: this.data.selectedFinish || '',
        skinTone: this.data.usePersonalTone ? this.data.userSkinTone : '',
        refStrategy: this.data.selectedRefStrategy || 'KEEP_PALETTE'
      })
      const imgUrl = resolveMediaUrl(artwork.resultImageUrl)
      const similar = rankSimilarProducts(
        nailStore.products,
        enriched,
        this.data.selectedFinish,
        this.data.selectedShape
      )
      this.stopStageTimer()
      this.setData({
        loading: false,
        resultImg: imgUrl,
        resultArtworkId: String(artwork.id || ''),
        similarProducts: similar
      })
      wx.showToast({ title: `已消耗 ${POINTS_PER_GEN} 积分，2K 方案完成`, icon: 'success' })
      this.refreshQuotaAndWorks()
    } catch (e) {
      this.stopStageTimer()
      this.setData({ loading: false })
      wx.showToast({ title: getFriendlyErrorMessage(e, 'AI 生图失败，积分未扣除'), icon: 'none', duration: 2600 })
    }
  },

  previewResult() {
    if (!this.data.resultImg) return
    wx.previewImage({ urls: [this.data.resultImg], current: this.data.resultImg })
  },

  saveResultImage() {
    const img = this.data.resultImg
    if (!img) return
    wx.showLoading({ title: '保存原图中...' })
    wx.downloadFile({
      url: img,
      success: (res) => {
        wx.hideLoading()
        if (res.statusCode === 200 && res.tempFilePath) {
          wx.saveImageToPhotosAlbum({
            filePath: res.tempFilePath,
            success: () => wx.showToast({ title: '已保存到相册', icon: 'success' }),
            fail: (err) => {
              if (err && err.errMsg && /auth deny|authorize/i.test(err.errMsg)) {
                wx.showModal({
                  title: '需要相册权限',
                  content: '请开启「保存到相册」权限以保存 AI 美甲图。',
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

  shareResultToForum() {
    if (!this.data.resultImg) return
    nailStore.pendingPublishDraft = {
      title: `AI 灵感定制 · ${(this.data.prompt || '').slice(0, 16)}`,
      content: `刚用 LUMI AI 生成的专属穿戴甲方案（${this.data.selectedShape} · ${this.data.selectedFinish}）：${this.data.prompt}，姐妹们觉得怎么样？`,
      images: [this.data.resultImg]
    }
    wx.navigateTo({ url: '/pages/publish/publish' })
  },

  openSimilarProduct(e) {
    const id = e.currentTarget.dataset.id
    if (!id) return
    nailStore.currentDetailProductId = id
    wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
  },

  // ===== 来图高定 · 穿戴甲定制下单闭环 =====
  openCustomOrderModal() {
    if (!this.data.resultImg) return
    setTabBarHidden(this, true)
    this.setData({
      customModalOpen: true,
      customNailSize: this.data.userNailSize || 'M码 (16/12/13/12/9mm)'
    })
  },

  closeCustomOrderModal() {
    this.setData({ customModalOpen: false })
    setTabBarHidden(this, false)
  },

  noop() {},

  selectCustomSize(e) {
    const val = e.currentTarget.dataset.val
    if (val) this.setData({ customNailSize: val })
  },

  onCustomNoteInput(e) {
    this.setData({ customNote: e.detail.value })
  },

  openMeasureGuide() {
    showNailMeasureGuide()
  },

  copyCustomSpecForService() {
    const specParts = [
      `${this.data.selectedShape || '杏仁甲'} · ${this.data.selectedFinish || '手工精绘'}`,
      `手寸 ${this.data.customNailSize || 'M码'}`,
      this.data.prompt ? `灵感：${String(this.data.prompt).slice(0, 48)}` : '',
      this.data.customNote ? `备注：${this.data.customNote}` : ''
    ].filter(Boolean)
    const spec = specParts.join('，')
    const params = [
      `productName=${encodeURIComponent(`AI高定方案 · ${this.data.selectedShape || '杏仁甲'}`)}`,
      `customSpec=${encodeURIComponent(spec)}`
    ]
    if (this.data.resultUrl) {
      params.push(`productCover=${encodeURIComponent(this.data.resultUrl)}`)
    }
    this.setData({ showCustomModal: false })
    wx.navigateTo({ url: `/pages/support/support?${params.join('&')}` })
  },

  async addCustomToCart() {
    if (this.data.submittingCustom) return
    const targetProd = (this.data.similarProducts && this.data.similarProducts[0])
      || (nailStore.products && nailStore.products[0])
    if (!targetProd || !targetProd.id) {
      wx.showToast({ title: '请先联系工坊客服登记定制需求', icon: 'none' })
      return
    }
    this.setData({ submittingCustom: true })
    try {
      // 同步更新用户手寸偏好，确保下单快照匹配本次确认手寸
      if (this.data.customNailSize && this.data.customNailSize !== this.data.userNailSize) {
        const p = await nailApi.getProfile().catch(() => null)
        if (p) {
          await nailApi.updateProfile({
            nickname: p.nickname,
            avatarUrl: p.avatarUrl,
            gender: p.gender,
            phone: p.phone,
            address: p.address,
            bio: p.bio,
            nailSize: this.data.customNailSize,
            preferredShape: this.data.selectedShape.split(' · ')[0] || p.preferredShape,
            skinTone: p.skinTone
          }).catch(() => {})
        }
      }
      await nailApi.addCartItem(targetProd.id, undefined, 1, this.data.resultImg)
      this.setData({ customModalOpen: false })
      setTabBarHidden(this, false)
      wx.showToast({ title: '已加入来图定制车', icon: 'success' })
      wx.navigateTo({ url: '/pages/cart/cart' })
    } catch (e) {
      wx.showToast({ title: getFriendlyErrorMessage(e, '加入定制车失败'), icon: 'none' })
    } finally {
      this.setData({ submittingCustom: false })
    }
  },

  onShareAppMessage() {
    return {
      title: `LUMI AI 美甲工坊 · ${(this.data.prompt || '2K 专属穿戴甲定制').slice(0, 20)}`,
      path: '/pages/ai/ai',
      imageUrl: this.data.resultImg || undefined
    }
  },
  onShareTimeline() {
    return {
      title: 'LUMI NAIL · AI 2K 个性化穿戴甲定制工坊',
      imageUrl: this.data.resultImg || undefined
    }
  }
})
