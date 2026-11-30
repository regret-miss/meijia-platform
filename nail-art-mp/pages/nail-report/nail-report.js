import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, resolveMediaUrl } from '../../utils/api.js'
import { navigateSmart } from '../../utils/nailHelpers.js'
import { getHeaderTopPx } from '../../utils/layout.js'
import { buildMiniTrendSvg, buildRingGaugeSvg, REPORT_INFO_ICON, REPORT_SHARE_ICON } from '../../utils/reportAssets.js'

const FALLBACK_COVER = '/static/images/nail-1.jpg'
const FALLBACK_STACK_COVERS = [
  '/static/images/nail-2.jpg',
  '/static/images/nail-3.jpg',
  '/static/images/nail-4.jpg'
]

function pickStackBackCovers(primaryCover) {
  const pool = []
  const products = (nailStore && Array.isArray(nailStore.products)) ? nailStore.products : []
  for (let i = 0; i < products.length; i++) {
    const img = resolveMediaUrl(products[i] && products[i].image)
    if (img && img !== primaryCover && pool.indexOf(img) === -1) {
      pool.push(img)
    }
    if (pool.length >= 2) break
  }
  for (let i = 0; i < FALLBACK_STACK_COVERS.length && pool.length < 2; i++) {
    if (FALLBACK_STACK_COVERS[i] !== primaryCover && pool.indexOf(FALLBACK_STACK_COVERS[i]) === -1) {
      pool.push(FALLBACK_STACK_COVERS[i])
    }
  }
  return {
    momentStackBack1: pool[0] || '/static/images/nail-2.jpg',
    momentStackBack2: pool[1] || '/static/images/nail-3.jpg'
  }
}

const PERIOD_LABELS = {
  day: { label: '按日查看', exploreTitle: '今日探索' },
  week: { label: '按周查看', exploreTitle: '本周探索' },
  month: { label: '按月查看', exploreTitle: '本月探索' },
  year: { label: '按年查看', exploreTitle: '今年探索' }
}

function formatToday() {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return { todayMD: `${m}/${d}`, todayYMD: `${y}.${m}.${d}` }
}

function drawRoundedRect(ctx, x, y, w, h, r) {
  const rr = Math.min(r, w / 2, h / 2)
  ctx.beginPath()
  ctx.moveTo(x + rr, y)
  ctx.arcTo(x + w, y, x + w, y + h, rr)
  ctx.arcTo(x + w, y + h, x, y + h, rr)
  ctx.arcTo(x, y + h, x, y, rr)
  ctx.arcTo(x, y, x + w, y, rr)
  ctx.closePath()
}

Page({
  data: {
    headerTopPx: getHeaderTopPx(),
    svg: UI_SVGS,
    infoIcon: REPORT_INFO_ICON,
    shareIcon: REPORT_SHARE_ICON,
    miniTrendSvg: buildMiniTrendSvg([0, 0, 0, 0]),
    favRingSvg: buildRingGaugeSvg(0, '#35C996'),
    styleRingSvg: buildRingGaugeSvg(0, '#58C4FF'),
    period: 'month',
    periodLabel: '按月查看',
    exploreCardTitle: '本月探索',
    todayMD: '',
    todayYMD: '',
    series: [0, 0, 0, 0],
    dateTicks: [],
    userProfile: nailStore.userProfile,
    streakDays: 0,
    memoryDays: 1,
    moodPercent: 0,
    moodDesc: '灵感初启',
    aestheticAge: 22,
    ageDelta: '0.0',
    exploreCount: 0,
    aiCount: 0,
    exploreDelta: '+0',
    diversityScore: 0,
    favCount: 0,
    styleTypeCount: 0,
    momentEyebrow: '美学时刻 · 红心收藏',
    momentHeadline: '暂未点亮红心',
    momentProductId: '',
    momentTitle: '去商城发现你的心动款式',
    momentDesc: '收藏或浏览任意高定穿戴甲，这里将自动记录你的专属时刻',
    momentCover: FALLBACK_COVER,
    momentStackBack1: '/static/images/nail-2.jpg',
    momentStackBack2: '/static/images/nail-3.jpg',
    momentDate: '',
    // 真实分享状态
    isSharedView: false,
    sharedByName: '',
    sharedViewCount: 0,
    shareCode: '',
    showShareSheet: false,
    posterLoading: false,
    posterPath: ''
  },

  onLoad(options) {
    try {
      wx.showShareMenu({
        withShareTicket: true,
        menus: ['shareAppMessage', 'shareTimeline']
      })
    } catch (e) {}

    const rawP = (options && options.period) || 'month'
    const p = PERIOD_LABELS[rawP] ? rawP : 'month'
    const { todayMD, todayYMD } = formatToday()
    this.setData({
      period: p,
      periodLabel: PERIOD_LABELS[p].label,
      exploreCardTitle: PERIOD_LABELS[p].exploreTitle,
      todayMD,
      todayYMD,
      momentDate: todayYMD
    })

    if (options && options.shareCode) {
      this._incomingShareCode = String(options.shareCode)
      this.loadSharedSnapshot(this._incomingShareCode)
    }
  },

  onShow() {
    if (!this._incomingShareCode) {
      this.loadReportData(this.data.period)
    }
  },

  async loadSharedSnapshot(shareCode) {
    wx.showLoading({ title: '加载好友报告...' })
    try {
      const res = await nailApi.getReportShare(shareCode)
      const snap = (res && res.snapshot) || {}
      const p = PERIOD_LABELS[res && res.period] ? res.period : 'month'
      const favCount = Number(snap.favCount || 0)
      const styleTypeCount = Number(snap.styleTypeCount || 0)
      const series = Array.isArray(snap.series) && snap.series.length >= 2 ? snap.series : [0, 0, 0, 0]
      this.setData({
        isSharedView: true,
        shareCode,
        sharedByName: snap.nickname || 'LUMI 好友',
        sharedViewCount: Number((res && res.viewCount) || 1),
        period: p,
        periodLabel: PERIOD_LABELS[p].label,
        exploreCardTitle: snap.exploreCardTitle || PERIOD_LABELS[p].exploreTitle,
        series,
        miniTrendSvg: buildMiniTrendSvg(series),
        dateTicks: Array.isArray(snap.dateTicks) ? snap.dateTicks : [],
        todayMD: snap.todayMD || this.data.todayMD,
        userProfile: {
          ...nailStore.userProfile,
          nickname: snap.nickname || 'LUMI 体验官',
          avatar: resolveMediaUrl(snap.avatar) || nailStore.userProfile.avatar,
          preferredShape: snap.preferredShape || '杏仁甲'
        },
        streakDays: Number(snap.streakDays || 0),
        memoryDays: Number(snap.memoryDays || 1),
        moodPercent: Number(snap.moodPercent || 0),
        moodDesc: snap.moodDesc || '灵感初启',
        aestheticAge: Number(snap.aestheticAge || 22),
        ageDelta: snap.ageDelta || '0.0',
        exploreCount: Number(snap.exploreCount || 0),
        aiCount: Number(snap.aiCount || 0),
        exploreDelta: snap.exploreDelta || '+0',
        diversityScore: Number(snap.diversityScore || 0),
        favCount,
        styleTypeCount,
        favRingSvg: buildRingGaugeSvg(Math.min(100, favCount * 25), '#38C99A'),
        styleRingSvg: buildRingGaugeSvg(Math.min(100, styleTypeCount * 20), '#58C4FF'),
        momentEyebrow: snap.momentEyebrow || '美学时刻 · 红心收藏',
        momentHeadline: snap.momentHeadline || `${favCount}款心动`,
        momentProductId: snap.momentProductId ? String(snap.momentProductId) : '',
        momentTitle: snap.momentTitle || '暂未收藏款式',
        momentDesc: snap.momentDesc || '',
        momentCover: resolveMediaUrl(snap.momentCover) || FALLBACK_COVER,
        ...pickStackBackCovers(resolveMediaUrl(snap.momentCover) || FALLBACK_COVER),
        momentDate: snap.momentDate || this.data.todayYMD
      })
    } catch (e) {
      wx.showToast({ title: '分享链接已失效，已为你展示个人报告', icon: 'none' })
      this._incomingShareCode = ''
      this.setData({ isSharedView: false })
      this.loadReportData(this.data.period)
    } finally {
      wx.hideLoading()
    }
  },

  viewMyOwnReport() {
    this._incomingShareCode = ''
    this.setData({ isSharedView: false, shareCode: '', posterPath: '' })
    this.loadReportData(this.data.period)
  },

  async loadReportData(period = 'month') {
    try {
      const s = await nailApi.getReportSummary(period)
      if (!s) return
      const p = PERIOD_LABELS[s.period] ? s.period : period
      const series = Array.isArray(s.series) && s.series.length >= 2 ? s.series : [0, 0, 0, 0]
      const favCount = Number(s.favCount || 0)
      const styleTypeCount = Number(s.styleTypeCount || 0)
      const moment = s.moment || null

      this.setData({
        period: p,
        periodLabel: PERIOD_LABELS[p].label,
        exploreCardTitle: s.periodExploreLabel || PERIOD_LABELS[p].exploreTitle,
        todayMD: s.todayMD || this.data.todayMD,
        todayYMD: s.todayYMD || this.data.todayYMD,
        series,
        miniTrendSvg: buildMiniTrendSvg(series),
        dateTicks: Array.isArray(s.dateTicks) ? s.dateTicks : [],
        userProfile: {
          ...nailStore.userProfile,
          nickname: s.nickname || nailStore.userProfile.nickname,
          avatar: resolveMediaUrl(s.avatarUrl) || nailStore.userProfile.avatar,
          preferredShape: s.preferredShape || nailStore.userProfile.preferredShape
        },
        streakDays: Number(s.streakDays || 0),
        memoryDays: Number(s.memoryDays || 1),
        moodPercent: Number(s.moodPercent || 0),
        moodDesc: s.moodDesc || '灵感初启',
        aestheticAge: Number(s.aestheticAge || 22),
        ageDelta: s.ageDelta || '0.0',
        exploreCount: Number(s.triedCount || 0),
        aiCount: Number(s.periodAiCount || 0),
        exploreDelta: s.exploreDelta || '+0',
        diversityScore: Number(s.diversityScore || 0),
        favCount,
        styleTypeCount,
        favRingSvg: buildRingGaugeSvg(Math.min(100, favCount * 25), '#38C99A'),
        styleRingSvg: buildRingGaugeSvg(Math.min(100, styleTypeCount * 20), '#58C4FF'),
        momentEyebrow: moment ? moment.eyebrow : '美学时刻 · 红心收藏',
        momentHeadline: moment ? moment.headline : '0款心动',
        momentProductId: moment ? String(moment.productId || '') : '',
        momentTitle: moment ? moment.title : '去商城发现你的心动款式',
        momentDesc: moment ? moment.desc : '收藏或浏览任意高定穿戴甲，这里将实时记录你的专属时刻',
        momentCover: (moment && resolveMediaUrl(moment.cover)) || FALLBACK_COVER,
        ...pickStackBackCovers((moment && resolveMediaUrl(moment.cover)) || FALLBACK_COVER),
        momentDate: (moment && moment.date) || s.todayYMD || this.data.todayYMD,
        shareCode: '',
        posterPath: ''
      })
    } catch (e) {}
  },

  buildSnapshotPayload() {
    const d = this.data
    return {
      nickname: (d.userProfile && d.userProfile.nickname) || 'LUMI 体验官',
      avatar: (d.userProfile && d.userProfile.avatar) || '',
      preferredShape: (d.userProfile && d.userProfile.preferredShape) || '杏仁甲',
      todayMD: d.todayMD,
      exploreCardTitle: d.exploreCardTitle,
      series: d.series,
      dateTicks: d.dateTicks,
      streakDays: d.streakDays,
      memoryDays: d.memoryDays,
      moodPercent: d.moodPercent,
      moodDesc: d.moodDesc,
      aestheticAge: d.aestheticAge,
      ageDelta: d.ageDelta,
      exploreCount: d.exploreCount,
      aiCount: d.aiCount,
      exploreDelta: d.exploreDelta,
      diversityScore: d.diversityScore,
      favCount: d.favCount,
      styleTypeCount: d.styleTypeCount,
      momentEyebrow: d.momentEyebrow,
      momentHeadline: d.momentHeadline,
      momentProductId: d.momentProductId,
      momentTitle: d.momentTitle,
      momentDesc: d.momentDesc,
      momentCover: d.momentCover,
      momentDate: d.momentDate
    }
  },

  async ensureShareCode() {
    if (this.data.shareCode) return this.data.shareCode
    try {
      const res = await nailApi.createReportShare(this.data.period, this.buildSnapshotPayload())
      if (res && res.shareCode) {
        this.setData({ shareCode: res.shareCode })
        return res.shareCode
      }
    } catch (e) {}
    return ''
  },

  goBack() {
    wx.navigateBack({ fail: () => navigateSmart('/pages/profile/profile') })
  },

  cyclePeriod() {
    if (this.data.isSharedView) {
      wx.showToast({ title: '正在查看好友分享快照', icon: 'none' })
      return
    }
    wx.showActionSheet({
      itemList: ['按日查看', '按周查看', '按月查看', '按年查看'],
      success: (res) => {
        const keys = ['day', 'week', 'month', 'year']
        const next = keys[res.tapIndex] || 'month'
        this.loadReportData(next)
      }
    })
  },

  showReportInfo() {
    wx.showModal({
      title: '关于美甲报告',
      content: '美甲报告 100% 基于你的真实浏览次数、收藏款式、AI 灵感作品与订单数据实时计算生成，支持按日 / 周 / 月 / 年切换并一键生成海报分享给好友。',
      showCancel: false,
      confirmText: '知道了'
    })
  },

  async shareReport() {
    this.setData({ showShareSheet: true })
    this.ensureShareCode()
    if (!this.data.posterPath) {
      this.generatePosterImage()
    }
  },

  closeShareSheet() {
    this.setData({ showShareSheet: false })
  },

  noop() {},

  generatePosterImage() {
    if (this.data.posterLoading) return
    this.setData({ posterLoading: true })
    const query = wx.createSelectorQuery()
    query.select('#reportPosterCanvas')
      .fields({ node: true, size: true })
      .exec(async (res) => {
        if (!res || !res[0] || !res[0].node) {
          this.setData({ posterLoading: false })
          return
        }
        try {
          const canvas = res[0].node
          const ctx = canvas.getContext('2d')
          const W = 750
          const H = 1160
          canvas.width = W
          canvas.height = H

          const d = this.data

          const bgGrad = ctx.createLinearGradient(0, 0, W, H)
          bgGrad.addColorStop(0, '#DCF6FC')
          bgGrad.addColorStop(0.45, '#E9F2FD')
          bgGrad.addColorStop(1, '#F5F6FA')
          ctx.fillStyle = bgGrad
          ctx.fillRect(0, 0, W, H)

          const glow1 = ctx.createRadialGradient(140, 110, 10, 140, 110, 320)
          glow1.addColorStop(0, 'rgba(155, 240, 250, 0.72)')
          glow1.addColorStop(1, 'rgba(155, 240, 250, 0)')
          ctx.fillStyle = glow1
          ctx.fillRect(0, 0, W, 500)

          const glow2 = ctx.createRadialGradient(640, 140, 10, 640, 140, 320)
          glow2.addColorStop(0, 'rgba(198, 210, 255, 0.72)')
          glow2.addColorStop(1, 'rgba(198, 210, 255, 0)')
          ctx.fillStyle = glow2
          ctx.fillRect(0, 0, W, 500)

          ctx.fillStyle = '#5D6C78'
          ctx.font = '600 22px sans-serif'
          ctx.fillText('LUMI NAIL · 指尖美学档案', 48, 76)

          ctx.fillStyle = '#0E1318'
          ctx.font = 'bold 62px sans-serif'
          ctx.fillText('Nail Report', 48, 154)

          ctx.font = 'bold 38px sans-serif'
          ctx.fillText(`美甲报告 ${d.todayMD}`, 48, 208)

          drawRoundedRect(ctx, 560, 174, 142, 46, 23)
          ctx.fillStyle = 'rgba(255,255,255,0.82)'
          ctx.fill()
          ctx.fillStyle = '#2B343D'
          ctx.font = '600 22px sans-serif'
          ctx.textAlign = 'center'
          ctx.fillText(d.periodLabel, 631, 205)
          ctx.textAlign = 'left'

          ctx.save()
          ctx.beginPath()
          ctx.arc(84, 286, 36, 0, Math.PI * 2)
          ctx.fillStyle = '#1C1A18'
          ctx.fill()
          ctx.fillStyle = '#FFFFFF'
          ctx.font = 'bold 28px sans-serif'
          ctx.textAlign = 'center'
          const initial = ((d.userProfile && d.userProfile.nickname) || 'L').slice(0, 1).toUpperCase()
          ctx.fillText(initial, 84, 296)
          ctx.textAlign = 'left'
          ctx.restore()

          ctx.fillStyle = '#11161A'
          ctx.font = 'bold 30px sans-serif'
          ctx.fillText((d.userProfile && d.userProfile.nickname) || 'LUMI 体验官', 138, 280)
          ctx.fillStyle = '#7D8994'
          ctx.font = '22px sans-serif'
          ctx.fillText(`#${(d.userProfile && d.userProfile.preferredShape) || '杏仁甲'}`, 138, 314)

          ctx.textAlign = 'center'
          ctx.fillStyle = '#11161A'
          ctx.font = 'bold 30px sans-serif'
          ctx.fillText(`${d.streakDays}天`, 530, 282)
          ctx.fillStyle = '#6B7782'
          ctx.font = '20px sans-serif'
          ctx.fillText('连续探索', 530, 312)

          ctx.fillStyle = 'rgba(17,22,26,0.14)'
          ctx.fillRect(592, 260, 2, 46)

          ctx.fillStyle = '#11161A'
          ctx.font = 'bold 30px sans-serif'
          ctx.fillText(`${d.memoryDays}天`, 656, 282)
          ctx.fillStyle = '#6B7782'
          ctx.font = '20px sans-serif'
          ctx.fillText('美甲记忆', 656, 312)
          ctx.textAlign = 'left'

          const drawCard = (x, y, w, h) => {
            ctx.save()
            ctx.shadowColor = 'rgba(28, 60, 96, 0.06)'
            ctx.shadowBlur = 22
            ctx.shadowOffsetY = 8
            drawRoundedRect(ctx, x, y, w, h, 30)
            ctx.fillStyle = '#FFFFFF'
            ctx.fill()
            ctx.restore()
          }

          drawCard(48, 356, 316, 154)
          ctx.fillStyle = '#88939E'
          ctx.font = '500 23px sans-serif'
          ctx.fillText('美学心情', 76, 404)
          ctx.fillStyle = '#11161A'
          ctx.font = 'bold 40px sans-serif'
          ctx.fillText(`${d.moodPercent}%`, 76, 466)
          ctx.font = 'bold 30px sans-serif'
          ctx.fillText(d.moodDesc, 178, 464)

          drawCard(386, 356, 316, 154)
          ctx.fillStyle = '#88939E'
          ctx.font = '500 23px sans-serif'
          ctx.fillText('美学审美龄', 414, 404)
          ctx.fillStyle = '#36C69C'
          ctx.font = 'bold 23px sans-serif'
          ctx.textAlign = 'right'
          ctx.fillText(`${d.ageDelta} ↗`, 674, 404)
          ctx.textAlign = 'left'
          ctx.fillStyle = '#11161A'
          ctx.font = 'bold 42px sans-serif'
          ctx.fillText(`${d.aestheticAge}`, 414, 466)
          ctx.font = 'bold 24px sans-serif'
          ctx.fillText('岁', 468, 464)

          drawCard(48, 532, 316, 308)
          ctx.fillStyle = '#88939E'
          ctx.font = '500 23px sans-serif'
          ctx.fillText(d.exploreCardTitle, 76, 580)
          ctx.fillStyle = '#4BB5FA'
          ctx.font = 'bold 22px sans-serif'
          ctx.textAlign = 'right'
          ctx.fillText(`${d.exploreDelta}款 ↗`, 338, 580)
          ctx.textAlign = 'left'
          ctx.fillStyle = '#11161A'
          ctx.font = 'bold 40px sans-serif'
          ctx.fillText(`${d.exploreCount}款 ${d.aiCount}图`, 76, 638)

          // 根据真实 series 绘制动态趋势曲线
          const arr = Array.isArray(d.series) && d.series.length >= 2 ? d.series.map((v) => Math.max(0, Number(v) || 0)) : [0, 0, 0, 0]
          const maxV = Math.max(...arr, 1)
          const allZero = arr.every((v) => v === 0)
          const pts = arr.map((v, idx) => ({
            x: 78 + (idx * (326 - 78)) / (arr.length - 1),
            y: 766 - (allZero ? 0 : (v / maxV) * (766 - 686))
          }))
          ctx.save()
          ctx.beginPath()
          ctx.moveTo(pts[0].x, pts[0].y)
          for (let i = 0; i < pts.length - 1; i++) {
            const p0 = pts[Math.max(0, i - 1)]
            const p1 = pts[i]
            const p2 = pts[i + 1]
            const p3 = pts[Math.min(pts.length - 1, i + 2)]
            ctx.bezierCurveTo(
              p1.x + (p2.x - p0.x) / 6,
              Math.max(680, Math.min(770, p1.y + (p2.y - p0.y) / 6)),
              p2.x - (p3.x - p1.x) / 6,
              Math.max(680, Math.min(770, p2.y - (p3.y - p1.y) / 6)),
              p2.x,
              p2.y
            )
          }
          ctx.strokeStyle = '#52C2FF'
          ctx.lineWidth = 7
          ctx.lineCap = 'round'
          ctx.stroke()

          const lastPt = pts[pts.length - 1]
          ctx.beginPath()
          ctx.arc(lastPt.x, lastPt.y, 9, 0, Math.PI * 2)
          ctx.fillStyle = '#52C2FF'
          ctx.fill()
          ctx.lineWidth = 4
          ctx.strokeStyle = '#FFFFFF'
          ctx.stroke()
          ctx.restore()

          ctx.fillStyle = '#8E99A4'
          ctx.font = '19px sans-serif'
          const ticks = d.dateTicks && d.dateTicks.length ? d.dateTicks : ['01', '08', '15', '27']
          ticks.slice(0, 4).forEach((t, i) => {
            ctx.fillText(String(t), 74 + i * 68, 812)
          })

          drawCard(386, 532, 316, 308)
          ctx.fillStyle = '#88939E'
          ctx.font = '500 23px sans-serif'
          ctx.fillText('风格多样性', 414, 580)
          ctx.fillStyle = '#11161A'
          ctx.font = 'bold 42px sans-serif'
          ctx.fillText(`${d.diversityScore}`, 414, 638)
          ctx.font = 'bold 24px sans-serif'
          ctx.fillText('分', 470, 636)

          const drawRing = (cx, cy, pct, color, val, label) => {
            ctx.beginPath()
            ctx.arc(cx, cy, 44, 0, Math.PI * 2)
            ctx.strokeStyle = '#EFF2F6'
            ctx.lineWidth = 10
            ctx.stroke()

            if (pct > 0) {
              const start = -Math.PI / 2
              const end = start + Math.PI * 2 * Math.min(1, pct / 100)
              ctx.beginPath()
              ctx.arc(cx, cy, 44, start, end)
              ctx.strokeStyle = color
              ctx.lineWidth = 10
              ctx.lineCap = 'round'
              ctx.stroke()
            }

            ctx.textAlign = 'center'
            ctx.fillStyle = '#11161A'
            ctx.font = 'bold 30px sans-serif'
            ctx.fillText(String(val), cx, cy + 10)
            ctx.fillStyle = '#8E99A4'
            ctx.font = '20px sans-serif'
            ctx.fillText(label, cx, cy + 78)
            ctx.textAlign = 'left'
          }
          drawRing(472, 732, Math.min(100, d.favCount * 25), '#38C99A', d.favCount, '红心收藏')
          drawRing(614, 732, Math.min(100, d.styleTypeCount * 20), '#58C4FF', d.styleTypeCount, '探索色系')

          drawCard(48, 862, 654, 194)
          ctx.fillStyle = '#8A95A0'
          ctx.font = '500 22px sans-serif'
          ctx.fillText(d.momentEyebrow, 76, 908)
          ctx.fillStyle = '#11161A'
          ctx.font = 'bold 36px sans-serif'
          ctx.fillText(d.momentHeadline, 76, 956)
          ctx.fillStyle = '#20272E'
          ctx.font = 'bold 24px sans-serif'
          ctx.fillText((d.momentTitle || '').slice(0, 14), 76, 998)
          ctx.fillStyle = '#9AA5B0'
          ctx.font = '20px sans-serif'
          ctx.fillText(d.momentDate || d.todayYMD, 76, 1032)

          // 同步页面右侧三层错落堆叠卡片（替代原蓝色圆盘）
          const drawStackedPosterCard = (cx, cy, w, h, deg, fill, stroke, shadowAlpha) => {
            ctx.save()
            ctx.translate(cx, cy)
            ctx.rotate((deg * Math.PI) / 180)
            ctx.shadowColor = `rgba(20, 32, 48, ${shadowAlpha})`
            ctx.shadowBlur = 16
            ctx.shadowOffsetY = 6
            drawRoundedRect(ctx, -w / 2, -h / 2, w, h, 18)
            ctx.fillStyle = fill
            ctx.fill()
            ctx.shadowColor = 'transparent'
            ctx.lineWidth = 4
            ctx.strokeStyle = stroke
            ctx.stroke()
            ctx.restore()
          }
          drawStackedPosterCard(558, 956, 114, 122, -12, '#E9E2D4', '#FFFFFF', 0.10)
          drawStackedPosterCard(584, 958, 118, 126, -5, '#F3EDE1', '#FFFFFF', 0.13)
          drawStackedPosterCard(610, 962, 124, 132, 4.5, '#FAF7F0', '#FFFFFF', 0.18)

          // 尝试将主封面绘制进最前层倾斜卡片中（加载失败自动保留暖瓷质感卡片）
          if (d.momentCover && typeof canvas.createImage === 'function') {
            await new Promise((resolve) => {
              const img = canvas.createImage()
              const timer = setTimeout(resolve, 1200)
              img.onload = () => {
                clearTimeout(timer)
                ctx.save()
                ctx.translate(610, 962)
                ctx.rotate((4.5 * Math.PI) / 180)
                drawRoundedRect(ctx, -58, -62, 116, 124, 14)
                ctx.clip()
                ctx.drawImage(img, -58, -62, 116, 124)
                ctx.restore()
                resolve()
              }
              img.onerror = () => { clearTimeout(timer); resolve() }
              img.src = d.momentCover
            })
          }

          ctx.fillStyle = '#6D7A85'
          ctx.font = '500 21px sans-serif'
          ctx.textAlign = 'center'
          ctx.fillText('LUMI NAIL · 微信搜索小程序解锁你的专属穿戴甲美学报告', W / 2, 1114)
          ctx.textAlign = 'left'

          wx.canvasToTempFilePath({
            canvas,
            fileType: 'png',
            quality: 1,
            success: (out) => {
              this.setData({ posterPath: out.tempFilePath, posterLoading: false })
            },
            fail: () => {
              this.setData({ posterLoading: false })
            }
          })
        } catch (err) {
          this.setData({ posterLoading: false })
        }
      })
  },

  openWeChatShareImageMenu() {
    const path = this.data.posterPath
    if (!path) {
      wx.showToast({ title: '海报正在生成中，请稍候', icon: 'none' })
      this.generatePosterImage()
      return
    }
    if (wx.showShareImageMenu) {
      wx.showShareImageMenu({
        path,
        success: () => this.setData({ showShareSheet: false }),
        fail: (err) => {
          if (err && err.errMsg && err.errMsg.includes('cancel')) return
          this.savePosterToAlbum()
        }
      })
    } else {
      this.savePosterToAlbum()
    }
  },

  savePosterToAlbum() {
    const path = this.data.posterPath
    if (!path) {
      wx.showToast({ title: '海报正在生成中，请稍候', icon: 'none' })
      this.generatePosterImage()
      return
    }
    wx.saveImageToPhotosAlbum({
      filePath: path,
      success: () => {
        wx.showToast({ title: '高清报告海报已存相册', icon: 'success' })
        this.setData({ showShareSheet: false })
      },
      fail: (err) => {
        if (err && err.errMsg && /auth deny|authorize/i.test(err.errMsg)) {
          wx.showModal({
            title: '需要相册写入权限',
            content: '请在设置中开启「保存到相册」权限，以便保存你的专属美甲报告海报。',
            confirmText: '去开启',
            success: (m) => { if (m.confirm) wx.openSetting() }
          })
        } else {
          wx.previewImage({ urls: [path], current: path })
        }
      }
    })
  },

  copyReportText() {
    const text = `【LUMI 美甲报告 ${this.data.todayMD}】美学心情 ${this.data.moodPercent}%${this.data.moodDesc} · 美学审美龄 ${this.data.aestheticAge}岁 · ${this.data.exploreCardTitle} ${this.data.exploreCount}款穿戴甲 · 风格多样性 ${this.data.diversityScore}分`
    wx.setClipboardData({
      data: text,
      success: () => {
        wx.showToast({ title: '报告摘要已复制', icon: 'success' })
        this.setData({ showShareSheet: false })
      }
    })
  },

  onShareAppMessage() {
    const code = this.data.shareCode
    const path = code
      ? `/pages/nail-report/nail-report?shareCode=${code}`
      : `/pages/nail-report/nail-report?period=${this.data.period}`
    return {
      title: `${(this.data.userProfile && this.data.userProfile.nickname) || '我'}的 LUMI 美甲报告：${this.data.moodPercent}%${this.data.moodDesc} · 多样性 ${this.data.diversityScore} 分`,
      path,
      imageUrl: this.data.posterPath || this.data.momentCover
    }
  },

  onShareTimeline() {
    const code = this.data.shareCode
    return {
      title: `LUMI 美甲报告 ${this.data.todayMD} · ${this.data.moodPercent}%${this.data.moodDesc} · 风格多样性 ${this.data.diversityScore} 分`,
      query: code ? `shareCode=${code}` : `period=${this.data.period}`,
      imageUrl: this.data.posterPath || this.data.momentCover
    }
  },

  goNavPage(e) {
    const url = e.currentTarget.dataset.url
    if (url) navigateSmart(url)
  },

  openMomentProduct() {
    const id = this.data.momentProductId
    if (id) {
      wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${id}` })
    } else {
      wx.navigateTo({ url: '/pages/favorites/favorites' })
    }
  },

  goAllMoments() {
    wx.navigateTo({ url: '/pages/favorites/favorites' })
  }
})
