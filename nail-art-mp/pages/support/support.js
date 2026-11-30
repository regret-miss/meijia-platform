import { nailApi, getFriendlyErrorMessage, resolveMediaUrl } from '../../utils/api.js'
import { nailStore } from '../../utils/mockData.js'
import { getNavMetrics } from '../../utils/layout.js'
import { navigateSmart } from '../../utils/nailHelpers.js'

const navMetrics = getNavMetrics()

const svgUri = (raw) => `data:image/svg+xml;utf8,${encodeURIComponent(raw)}`

const ICONS = {
  back: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#141210" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M15 18l-6-6 6-6"/></svg>'),
  crestStar: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#E8D1A0" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M12 2.5L14.4 9.6L21.5 12L14.4 14.4L12 21.5L9.6 14.4L2.5 12L9.6 9.6Z"/></svg>'),
  crestDark: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A7843" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M12 2.5L14.4 9.6L21.5 12L14.4 14.4L12 21.5L9.6 14.4L2.5 12L9.6 9.6Z"/></svg>'),
  wechat: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#2B2621" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8v.5z"/></svg>'),
  headsetLight: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#F3E2BE" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M3 18v-6a9 9 0 0 1 18 0v6"/><path d="M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3zM3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z"/></svg>'),
  headsetDark: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#5B421A" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M3 18v-6a9 9 0 0 1 18 0v6"/><path d="M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3zM3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z"/></svg>'),
  sparkGold: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#7D5E2C" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l2.1 6.4L20.5 11.5l-6.4 2.1L12 20l-2.1-6.4L3.5 11.5l6.4-2.1z"/></svg>'),
  boxGold: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9A7843" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z"/><polyline points="3.27 6.96 12 12.01 20.73 6.96"/><line x1="12" y1="22.08" x2="12" y2="12"/></svg>'),
  sendGold: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#F4E3C1" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><line x1="22" y1="2" x2="11" y2="13"/><polygon points="22 2 15 22 11 13 2 9 22 2"/></svg>'),
  sendMuted: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#A69E91" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><line x1="22" y1="2" x2="11" y2="13"/><polygon points="22 2 15 22 11 13 2 9 22 2"/></svg>'),
  close: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#4D473F" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>')
}

const DEFAULT_QUICK_QUESTIONS = [
  '查询我的订单与物流进度',
  '穿戴甲多少钱？有什么优惠？',
  '查看我的手部档案与推荐尺码',
  '定制穿戴甲多久可以发货？',
  '近期有哪些可预约到店档期？',
  '门店地址与营业时间'
]

function parseTimestamp(raw) {
  if (!raw) return 0
  if (typeof raw === 'number') return raw
  const normalized = String(raw).replace(/-/g, '/').replace('T', ' ').split('.')[0]
  const ts = Date.parse(normalized)
  return Number.isNaN(ts) ? 0 : ts
}

function formatClock(raw) {
  const ts = parseTimestamp(raw)
  if (!ts) return ''
  const d = new Date(ts)
  const hh = String(d.getHours()).padStart(2, '0')
  const mm = String(d.getMinutes()).padStart(2, '0')
  return `${hh}:${mm}`
}

function formatDividerTime(raw) {
  const ts = parseTimestamp(raw)
  if (!ts) return ''
  const d = new Date(ts)
  const now = new Date()
  const hh = String(d.getHours()).padStart(2, '0')
  const mm = String(d.getMinutes()).padStart(2, '0')
  const sameDay =
    d.getFullYear() === now.getFullYear() &&
    d.getMonth() === now.getMonth() &&
    d.getDate() === now.getDate()
  if (sameDay) return `今天 ${hh}:${mm}`
  return `${d.getMonth() + 1}月${d.getDate()}日 ${hh}:${mm}`
}

function parseEvidencePayload(rawSummary) {
  const result = { evidenceTitle: '', richCards: [] }
  if (!rawSummary || typeof rawSummary !== 'string') return result
  try {
    const parsed = JSON.parse(rawSummary)
    if (!Array.isArray(parsed)) return result
    parsed.forEach((item, idx) => {
      if (!item || typeof item !== 'object') return
      const type = String(item.entryType || '')
      const meta = item.meta && typeof item.meta === 'object' ? item.meta : {}
      if (type === 'CARD_PRODUCT') {
        result.richCards.push({
          cardKey: `prod-${item.entryId || idx}`,
          type: 'product',
          targetId: String(meta.productId || item.entryId || ''),
          eyebrow: '高定在售款式',
          title: String(meta.name || item.title || '手工穿戴甲'),
          sub: String(meta.skuName || '手工精绘 · 支持按手寸定制'),
          highlight: String(meta.price || ''),
          actionText: '查看款式'
        })
      } else if (type === 'CARD_ORDER') {
        result.richCards.push({
          cardKey: `ord-${item.entryId || idx}`,
          type: 'order',
          targetId: String(meta.orderId || item.entryId || ''),
          eyebrow: '定制履约订单',
          title: String(meta.orderNo || item.title || '我的订单'),
          sub: String(meta.statusLabel || '查看制作与顺丰轨迹'),
          highlight: String(meta.amount || ''),
          actionText: '查看订单'
        })
      } else if (type === 'CARD_HAND_PROFILE') {
        result.richCards.push({
          cardKey: `hand-${item.entryId || idx}`,
          type: 'hand_profile',
          targetId: '',
          eyebrow: '专属手寸档案',
          title: String(item.title || '专属手部尺码'),
          sub: String(meta.summary || meta.statusLabel || '十指宽度毫米级定制'),
          highlight: String(meta.recommendedSize || ''),
          actionText: String(meta.actionText || '管理手寸')
        })
      } else if (!result.evidenceTitle && item.title) {
        result.evidenceTitle = String(item.title).slice(0, 18)
      }
    })
  } catch (e) {}
  return result
}

const STATUS_LABEL_MAP = {
  PROCESSING: '处理中',
  PENDING: '待处理',
  APPROVED: '已通过',
  COMPLETED: '已完成',
  REJECTED: '已驳回',
  CLOSED: '已关闭',
  CANCELLED: '已取消'
}

function humanizeMessageContent(raw) {
  let text = String(raw || '')
  Object.keys(STATUS_LABEL_MAP).forEach((code) => {
    const reg = new RegExp(`(售后进度[：:]\\s*|当前状态[：:]\\s*)${code}\\b`, 'g')
    text = text.replace(reg, `$1${STATUS_LABEL_MAP[code]}`)
  })
  return text
}

function formatShortTicketId(raw) {
  const s = String(raw || '').trim()
  if (!s) return ''
  return s.length > 6 ? s.slice(-6) : s
}

function decorateMessages(rawList, isManualHandoff, feedbackMap = {}) {
  const list = Array.isArray(rawList) ? rawList : []
  let prevTs = 0
  return list.map((m, idx) => {
    const ts = parseTimestamp(m.createTime || m.sentTime || m.receivedTime)
    const showTime = ts > 0 && (idx === 0 || ts - prevTs >= 5 * 60 * 1000)
    if (ts > 0) prevTs = ts
    const isUser = String(m.direction || '').toUpperCase() === 'INBOUND'
    const rawContent = String(m.content || '')
    const parsedEv = isUser ? { evidenceTitle: '', richCards: [] } : parseEvidencePayload(m.evidenceSummary)
    const hasAiSignal = Boolean(m.evidenceSummary) || Boolean(m.replyToMessageId) || parsedEv.richCards.length > 0
    const isHandoffNotice =
      rawContent.indexOf('工单号') >= 0 ||
      rawContent.indexOf('专属人工店员') >= 0 ||
      rawContent.indexOf('呼叫专属人工') >= 0
    const isStaffNotice = !isUser && (isHandoffNotice || (isManualHandoff && !hasAiSignal && idx > 0))
    const msgId = Number(m.id || 0)
    const canFeedback = !isUser && !isStaffNotice && msgId > 0 && Boolean(m.replyToMessageId)
    return {
      ...m,
      content: isUser ? rawContent : humanizeMessageContent(rawContent),
      localKey: m.localKey || (m.id ? `m-${m.id}` : `tmp-${idx}-${ts}`),
      isUser,
      isStaffNotice,
      senderLabel: isStaffNotice ? '工坊人工礼宾' : 'LUMI 私人顾问',
      showTime,
      timeLabel: showTime ? formatDividerTime(m.createTime || m.sentTime || m.receivedTime) : '',
      timeShort: formatClock(m.createTime || m.sentTime || m.receivedTime),
      evidenceTitle: parsedEv.evidenceTitle,
      richCards: parsedEv.richCards,
      canFeedback,
      feedbackState: feedbackMap[String(msgId)] || ''
    }
  })
}

function safeDecode(val) {
  if (!val) return ''
  try {
    return decodeURIComponent(String(val))
  } catch (e) {
    return String(val)
  }
}

function maxSnowflakeId(a, b) {
  const sa = String(a || '0').trim()
  const sb = String(b || '0').trim()
  if (!/^\d+$/.test(sb)) return /^\d+$/.test(sa) ? sa : '0'
  if (!/^\d+$/.test(sa)) return sb
  if (sb.length !== sa.length) return sb.length > sa.length ? sb : sa
  return sb > sa ? sb : sa
}

Page({
  data: {
    navPaddingTop: navMetrics.navPaddingTop,
    navBarHeight: navMetrics.navBarHeight,
    icons: ICONS,
    userAvatar: '/static/images/avatar-1.jpg',
    loading: true,
    loadError: '',
    conversation: null,
    shortTicketId: '',
    isManualHandoff: false,
    messages: [],
    quickQuestions: DEFAULT_QUICK_QUESTIONS,
    externalChannels: {
      wecomEnabled: false,
      wecomCorpId: '',
      wecomKfUrl: '',
      wechatMpEnabled: false,
      wechatMpAccountName: 'LUMI NAIL 湖湘非遗穿戴甲',
      wechatMpFollowUrl: ''
    },
    contextCard: null,
    contextSent: false,
    inputText: '',
    canSend: false,
    thinking: false,
    switchingHandoff: false,
    showChannelSheet: false,
    scrollAnchor: ''
  },

  onLoad(options) {
    this._orderId = (options && options.orderId) ? String(options.orderId) : ''
    this._lastMessageId = 0
    this._rawMessages = []
    this._feedbackMap = {}
    this._pollTimer = null
    this._polling = false

    const contextCard = this.buildContextCard(options || {})
    const avatar =
      (nailStore.userProfile && resolveMediaUrl(nailStore.userProfile.avatar)) ||
      '/static/images/avatar-1.jpg'

    this.setData({
      userAvatar: avatar,
      contextCard
    })

    this.syncUserAvatar()
    this.loadSession()
  },

  onShow() {
    this.startSmartPolling()
  },

  onHide() {
    this.stopSmartPolling()
  },

  onUnload() {
    this.stopSmartPolling()
  },

  buildContextCard(options) {
    const orderId = safeDecode(options.orderId)
    const orderNo = safeDecode(options.orderNo)
    const orderStatus = safeDecode(options.orderStatus)
    const productName = safeDecode(options.productName)
    const productPrice = safeDecode(options.productPrice)
    const productCover = safeDecode(options.productCover)
    const customSpec = safeDecode(options.customSpec)

    if (orderId) {
      const displayNo = orderNo || `NO${orderId}`
      return {
        type: 'order',
        eyebrow: '当前关联订单',
        title: `订单 ${displayNo}`,
        sub: [productName, orderStatus].filter(Boolean).join(' · ') || '查询手工制作轮次与顺丰物流进度',
        cover: productCover ? resolveMediaUrl(productCover) : '',
        ctaText: '查单进度',
        prompt: `请帮我查询订单 ${displayNo} 的最新制作与物流进度`
      }
    }

    if (customSpec) {
      return {
        type: 'custom',
        eyebrow: 'AI 高定定制方案',
        title: productName || '个性化定制穿戴甲',
        sub: customSpec,
        cover: productCover ? resolveMediaUrl(productCover) : '',
        ctaText: '咨询报价',
        prompt: `我想咨询 AI 高定方案报价与制作周期：${customSpec}`
      }
    }

    if (productName) {
      return {
        type: 'product',
        eyebrow: '当前咨询款式',
        title: productName,
        sub: productPrice ? `参考价 ¥${productPrice} · 支持按手寸定制` : '支持按个人十指手寸定制',
        cover: productCover ? resolveMediaUrl(productCover) : '',
        ctaText: '咨询此款',
        prompt: `我想咨询款式「${productName}」的价格、甲型尺寸与定制发货周期`
      }
    }

    return null
  },

  syncUserAvatar() {
    nailApi
      .getProfile()
      .then((profile) => {
        if (profile && profile.avatarUrl) {
          this.setData({ userAvatar: resolveMediaUrl(profile.avatarUrl) })
        }
      })
      .catch(() => {})
  },

  async loadSession() {
    this.setData({ loading: true, loadError: '' })
    try {
      const view = await nailApi.getSupportSession()
      this.applySessionView(view)
      this.setData({ loading: false })
      this.scrollToBottom()
      this.startSmartPolling()
    } catch (err) {
      this.setData({
        loading: false,
        loadError: getFriendlyErrorMessage(err, '暂时无法连接私人礼宾服务，请稍后重试')
      })
    }
  },

  retrySession() {
    this.loadSession()
  },

  applySessionView(view) {
    if (!view) return
    const conv = view.conversation || null
    const status = conv && conv.status ? String(conv.status) : 'AI_ACTIVE'
    const isManualHandoff = status === 'HANDOFF' || status === 'MANUAL_ACTIVE'
    const rawList = Array.isArray(view.messages) ? view.messages : []
    this._rawMessages = rawList
    this._lastMessageId = rawList.reduce((max, m) => maxSnowflakeId(max, m && m.id), '0')

    this.setData({
      conversation: conv,
      shortTicketId: formatShortTicketId(conv && conv.handoffTaskId),
      isManualHandoff,
      messages: decorateMessages(rawList, isManualHandoff, this._feedbackMap),
      quickQuestions:
        Array.isArray(view.quickQuestions) && view.quickQuestions.length > 0
          ? view.quickQuestions
          : DEFAULT_QUICK_QUESTIONS,
      externalChannels: view.externalChannels || this.data.externalChannels
    })
  },

  // 仅在人工接管/待接管态启动增量轮询；AI_ACTIVE 下 POST 已同步返回回复，节省 80% 无效请求
  startSmartPolling() {
    this.stopSmartPolling()
    this._pollTimer = setInterval(() => {
      if (!this.data.isManualHandoff || this.data.thinking || this.data.loading || this._polling) {
        return
      }
      this.pollIncremental()
    }, 4500)
  },

  stopSmartPolling() {
    if (this._pollTimer) {
      clearInterval(this._pollTimer)
      this._pollTimer = null
    }
  },

  async pollIncremental() {
    this._polling = true
    try {
      const list = await nailApi.pollSupportMessages(this._lastMessageId || '0', 50)
      if (Array.isArray(list) && list.length > 0) {
        const existingIds = new Set(this._rawMessages.map((m) => String(m.id)))
        const fresh = list.filter((m) => !existingIds.has(String(m.id)))
        if (fresh.length > 0) {
          this._rawMessages = this._rawMessages.concat(fresh)
          this._lastMessageId = this._rawMessages.reduce(
            (max, m) => maxSnowflakeId(max, m && m.id),
            this._lastMessageId || '0'
          )
          this.setData({
            messages: decorateMessages(this._rawMessages, this.data.isManualHandoff, this._feedbackMap)
          })
          this.scrollToBottom()
        }
      }
    } catch (e) {
      // 静默轮询不打扰用户
    } finally {
      this._polling = false
    }
  },

  onInput(e) {
    const val = (e && e.detail && e.detail.value) || ''
    this.setData({
      inputText: val,
      canSend: val.trim().length > 0 && !this.data.thinking
    })
  },

  tapQuickQuestion(e) {
    const q = e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.q
    if (!q) return
    this.sendQuestion(q)
  },

  sendContextCard() {
    if (this.data.contextSent || !this.data.contextCard) return
    const prompt = this.data.contextCard.prompt
    this.setData({ contextSent: true })
    this.sendQuestion(prompt)
  },

  onSend() {
    if (!this.data.canSend) return
    const text = this.data.inputText.trim()
    if (!text) return
    this.sendQuestion(text)
  },

  async sendQuestion(rawText) {
    const text = String(rawText || '').trim()
    if (!text || this.data.thinking) return

    const optimisticKey = `opt-${Date.now()}`
    const optimisticMsg = {
      localKey: optimisticKey,
      id: 0,
      direction: 'INBOUND',
      content: text,
      createTime: Date.now(),
      pending: true
    }

    const previewList = this._rawMessages.concat([optimisticMsg])
    this.setData({
      inputText: '',
      canSend: false,
      thinking: true,
      messages: decorateMessages(previewList, this.data.isManualHandoff, this._feedbackMap)
    })
    this.scrollToBottom()

    try {
      const res = await nailApi.sendSupportMessage(text, this._orderId || undefined)
      const conv = (res && res.conversation) || this.data.conversation
      const status = conv && conv.status ? String(conv.status) : 'AI_ACTIVE'
      const isManualHandoff = status === 'HANDOFF' || status === 'MANUAL_ACTIVE'

      const existingIds = new Set(this._rawMessages.map((m) => String(m.id)))
      const nextRaw = this._rawMessages.slice()
      if (res && res.inbound && !existingIds.has(String(res.inbound.id))) {
        nextRaw.push(res.inbound)
        existingIds.add(String(res.inbound.id))
      }
      if (res && res.reply && !existingIds.has(String(res.reply.id))) {
        nextRaw.push(res.reply)
      }
      this._rawMessages = nextRaw
      this._lastMessageId = nextRaw.reduce(
        (max, m) => maxSnowflakeId(max, m && m.id),
        this._lastMessageId || '0'
      )

      this.setData({
        conversation: conv,
        shortTicketId: formatShortTicketId(conv && conv.handoffTaskId),
        isManualHandoff,
        thinking: false,
        messages: decorateMessages(nextRaw, isManualHandoff, this._feedbackMap)
      })
      this.scrollToBottom()
    } catch (err) {
      // 发送失败：撤回乐观气泡并恢复输入文本，避免用户输入丢失
      this.setData({
        thinking: false,
        inputText: text,
        canSend: true,
        messages: decorateMessages(this._rawMessages, this.data.isManualHandoff, this._feedbackMap)
      })
      wx.showToast({
        title: getFriendlyErrorMessage(err, '消息发送失败，请稍后重试'),
        icon: 'none',
        duration: 2400
      })
    }
  },

  async onToggleHandoff() {
    if (this.data.switchingHandoff) return
    this.setData({ switchingHandoff: true })
    try {
      if (this.data.isManualHandoff) {
        const view = await nailApi.resumeSupportAi()
        this.applySessionView(view)
        wx.showToast({ title: '已切回 24H AI 顾问', icon: 'none' })
      } else {
        const view = await nailApi.requestSupportHandoff('消费者在小程序礼宾页点击转人工')
        this.applySessionView(view)
        wx.showToast({ title: '已为您呼叫专属人工顾问', icon: 'none' })
      }
      this.scrollToBottom()
    } catch (err) {
      wx.showToast({
        title: getFriendlyErrorMessage(err, '模式切换失败，请重试'),
        icon: 'none'
      })
    } finally {
      this.setData({ switchingHandoff: false })
    }
  },

  openWechatNativeKf() {
    const cfg = this.data.externalChannels || {}
    if (cfg.wecomCorpId && cfg.wecomKfUrl && typeof wx.openCustomerServiceChat === 'function') {
      wx.openCustomerServiceChat({
        extInfo: { url: cfg.wecomKfUrl },
        corpId: cfg.wecomCorpId,
        fail: () => {
          this.setData({ showChannelSheet: true })
        }
      })
      return
    }
    this.setData({ showChannelSheet: true })
  },

  closeChannelSheet() {
    this.setData({ showChannelSheet: false })
  },

  copyMpName() {
    const name =
      (this.data.externalChannels && this.data.externalChannels.wechatMpAccountName) ||
      'LUMI NAIL 湖湘非遗穿戴甲'
    wx.setClipboardData({
      data: name,
      success: () => {
        wx.showToast({ title: '公众号名称已复制，去微信搜一搜关注', icon: 'none' })
        this.setData({ showChannelSheet: false })
      }
    })
  },

  copyTicketId() {
    const id = this.data.conversation && this.data.conversation.handoffTaskId
    if (!id) return
    wx.setClipboardData({
      data: String(id),
      success: () => wx.showToast({ title: '工单号已复制', icon: 'none' })
    })
  },

  copyMessage(e) {
    const text = e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.text
    if (!text) return
    wx.setClipboardData({
      data: String(text),
      success: () => wx.showToast({ title: '已复制消息内容', icon: 'none' })
    })
  },

  tapRichCard(e) {
    const ds = (e && e.currentTarget && e.currentTarget.dataset) || {}
    const type = ds.type
    const targetId = ds.targetId
    if (type === 'product' && targetId) {
      wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${encodeURIComponent(targetId)}` })
    } else if (type === 'order') {
      wx.navigateTo({ url: '/pages/purchased/purchased' })
    } else if (type === 'hand_profile') {
      wx.navigateTo({ url: '/pages/user-edit/user-edit' })
    }
  },

  async tapFeedback(e) {
    const ds = (e && e.currentTarget && e.currentTarget.dataset) || {}
    const messageId = Number(ds.id || 0)
    const helpful = ds.helpful === true || ds.helpful === 'true'
    if (!messageId) return
    const nextState = helpful ? 'up' : 'down'
    if (this._feedbackMap[String(messageId)] === nextState) return
    this._feedbackMap[String(messageId)] = nextState
    this.setData({
      messages: decorateMessages(this._rawMessages, this.data.isManualHandoff, this._feedbackMap)
    })
    try {
      await nailApi.submitSupportFeedback(messageId, helpful)
      wx.showToast({
        title: helpful ? '感谢您的肯定' : '已收到反馈，可点击右上角转人工协助',
        icon: 'none',
        duration: 2200
      })
    } catch (err) {
      wx.showToast({
        title: getFriendlyErrorMessage(err, '反馈提交失败'),
        icon: 'none'
      })
    }
  },

  scrollToBottom() {
    this.setData({ scrollAnchor: '' }, () => {
      setTimeout(() => {
        this.setData({ scrollAnchor: 'chat-bottom-anchor' })
      }, 40)
    })
  },

  goBack() {
    wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
  },

  noop() {}
})
