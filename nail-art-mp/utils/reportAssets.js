function svgData(raw) {
  return 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(raw.replace(/\s+/g, ' ').trim())
}

// 将真实后端时序数组转换为平滑 Catmull-Rom 贝塞尔 SVG 路径（零静态写死曲线）
function buildSmoothSplinePath(values, xStart, xEnd, yTop, yBottom) {
  const arr = Array.isArray(values) && values.length >= 2
    ? values.map((v) => Math.max(0, Number(v) || 0))
    : [0, 0, 0, 0]
  const maxVal = Math.max(...arr, 1)
  const allZero = arr.every((v) => v === 0)
  const stepX = (xEnd - xStart) / (arr.length - 1)
  const pts = arr.map((v, i) => {
    const x = xStart + i * stepX
    const ratio = allZero ? 0 : (v / maxVal)
    const y = yBottom - ratio * (yBottom - yTop)
    return { x: Number(x.toFixed(1)), y: Number(y.toFixed(1)) }
  })
  let d = `M ${pts[0].x} ${pts[0].y}`
  for (let i = 0; i < pts.length - 1; i++) {
    const p0 = pts[Math.max(0, i - 1)]
    const p1 = pts[i]
    const p2 = pts[i + 1]
    const p3 = pts[Math.min(pts.length - 1, i + 2)]
    const cp1x = Number((p1.x + (p2.x - p0.x) / 6).toFixed(1))
    const cp1y = Number(Math.max(yTop - 6, Math.min(yBottom + 4, p1.y + (p2.y - p0.y) / 6)).toFixed(1))
    const cp2x = Number((p2.x - (p3.x - p1.x) / 6).toFixed(1))
    const cp2y = Number(Math.max(yTop - 6, Math.min(yBottom + 4, p2.y - (p3.y - p1.y) / 6)).toFixed(1))
    d += ` C ${cp1x} ${cp1y}, ${cp2x} ${cp2y}, ${p2.x} ${p2.y}`
  }
  const last = pts[pts.length - 1]
  return { d, endX: last.x, endY: last.y }
}

// 图一主卡片：数据驱动的天蓝渐变面积曲线 + 末尾发光圆环节点
export function buildMainCurveSvg(seriesOrPeriod) {
  const series = Array.isArray(seriesOrPeriod) ? seriesOrPeriod : [0, 0, 0, 0, 0, 0]
  const { d: linePath, endX, endY } = buildSmoothSplinePath(series, 24, 618, 42, 154)
  const areaPath = `${linePath} L ${endX} 190 L 24 190 Z`

  return svgData(`
    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 650 196">
      <defs>
        <linearGradient id="areaGrad" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stop-color="#60C7FF" stop-opacity="0.28"/>
          <stop offset="72%" stop-color="#8FD8FF" stop-opacity="0.06"/>
          <stop offset="100%" stop-color="#FFFFFF" stop-opacity="0"/>
        </linearGradient>
        <linearGradient id="lineGrad" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0%" stop-color="#48B8FA"/>
          <stop offset="55%" stop-color="#5AC6FF"/>
          <stop offset="100%" stop-color="#6DD0FF"/>
        </linearGradient>
      </defs>
      <path d="${areaPath}" fill="url(#areaGrad)"/>
      <path d="${linePath}" fill="none" stroke="url(#lineGrad)" stroke-width="11" stroke-linecap="round" stroke-linejoin="round"/>
      <circle cx="${endX}" cy="${endY}" r="16" fill="#5AC6FF" fill-opacity="0.22"/>
      <circle cx="${endX}" cy="${endY}" r="10.5" fill="#FFFFFF" stroke="#58C5FF" stroke-width="7"/>
    </svg>
  `)
}

// 图二左下卡片：数据驱动的发光天蓝折线图（完全随真实时序数组变化）
export function buildMiniTrendSvg(seriesOrPeriod) {
  const series = Array.isArray(seriesOrPeriod) ? seriesOrPeriod : [0, 0, 0, 0]
  const { d, endX, endY } = buildSmoothSplinePath(series, 12, 272, 24, 76)
  return svgData(`
    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 104">
      <defs>
        <linearGradient id="miniFill" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stop-color="#5EC8FF" stop-opacity="0.34"/>
          <stop offset="100%" stop-color="#5EC8FF" stop-opacity="0.01"/>
        </linearGradient>
      </defs>
      <path d="${d} L ${endX} 98 L 12 98 Z" fill="url(#miniFill)"/>
      <path d="${d}" fill="none" stroke="#62CAFF" stroke-width="7" stroke-linecap="round" stroke-linejoin="round"/>
      <circle cx="${endX}" cy="${endY}" r="14" fill="#62CAFF" fill-opacity="0.26"/>
      <circle cx="${endX}" cy="${endY}" r="7.5" fill="#46BEFF"/>
    </svg>
  `)
}

// 图一下中卡片：淡蓝圆润方形心情小精灵（1:1 复刻图一圆角蓝块 + 两侧飘浮音符/星光）
export const REPORT_MOOD_MASCOT = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 180 140">
    <rect x="38" y="24" width="104" height="96" rx="34" fill="#CBE1FA"/>
    <circle cx="72" cy="64" r="4.5" fill="#2A5EA8"/>
    <circle cx="108" cy="64" r="4.5" fill="#2A5EA8"/>
    <path d="M 76 80 Q 90 92 104 80" fill="none" stroke="#2A5EA8" stroke-width="5" stroke-linecap="round"/>
    <circle cx="58" cy="76" r="5" fill="#A5CAFA" opacity="0.7"/>
    <circle cx="122" cy="76" r="5" fill="#A5CAFA" opacity="0.7"/>
    <path d="M 22 92 L 22 72 L 34 68 L 34 86" fill="none" stroke="#4F96F7" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>
    <circle cx="18" cy="92" r="5.5" fill="#4F96F7"/>
    <circle cx="30" cy="86" r="5.5" fill="#4F96F7"/>
    <path d="M 154 46 L 154 28 L 166 24" fill="none" stroke="#4F96F7" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>
    <circle cx="150" cy="46" r="5.5" fill="#4F96F7"/>
  </svg>
`)

// 我的页面：1:1 数学切线连续（G1）左上圆形内凹切口 + 左右票券半圆凹槽 + 撕裂虚线纯白卡片背景
// viewBox 694x360 对应卡片实际 694rpx × 360rpx；头像位于 (0,0) 142×142，间距 12rpx（内凹圆 R=83，圆心 71,71，过渡圆角 f=18）
export const PROFILE_TICKET_CARD_SVG = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 694 360" preserveAspectRatio="none">
    <path d="M 168.32 26 L 660 26 A 34 34 0 0 1 694 60 L 694 184 A 12 12 0 0 0 694 208 L 694 326 A 34 34 0 0 1 660 360 L 34 360 A 34 34 0 0 1 0 326 L 0 208 A 12 12 0 0 0 0 184 L 0 156.98 A 18 18 0 0 1 27.45 141.66 A 83 83 0 0 0 150.98 48.81 A 18 18 0 0 1 168.32 26 Z" fill="#FFFFFF"/>
    <line x1="28" y1="196" x2="666" y2="196" stroke="#EAEDEE" stroke-width="2" stroke-dasharray="10 8" stroke-linecap="round"/>
  </svg>
`)

// 风格多样性：圆润圆头端点的 SVG 环形进度仪表（取代生硬直角 CSS border）
export function buildRingGaugeSvg(percent = 65, color = '#58C4FF') {
  const pct = Math.max(0, Math.min(100, Number(percent) || 0))
  const r = 42
  const circ = 2 * Math.PI * r
  const dash = ((pct / 100) * circ).toFixed(1)
  const gap = circ.toFixed(1)
  return svgData(`
    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
      <circle cx="54" cy="54" r="${r}" fill="none" stroke="#EFF2F5" stroke-width="11"/>
      ${pct > 0 ? `<circle cx="54" cy="54" r="${r}" fill="none" stroke="${color}" stroke-width="11" stroke-linecap="round" stroke-dasharray="${dash} ${gap}" transform="rotate(-90 54 54)"/>` : ''}
    </svg>
  `)
}

// 图二顶栏极简线框 (i) 与 分享图标
export const REPORT_INFO_ICON = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48">
    <circle cx="24" cy="24" r="19" fill="none" stroke="#181C19" stroke-width="3"/>
    <circle cx="24" cy="15.5" r="2.2" fill="#181C19"/>
    <line x1="24" y1="22" x2="24" y2="34" stroke="#181C19" stroke-width="3.2" stroke-linecap="round"/>
  </svg>
`)

export const REPORT_SHARE_ICON = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48">
    <path d="M 26 9 H 13 C 9.7 9 7 11.7 7 15 V 35 C 7 38.3 9.7 41 13 41 H 33 C 36.3 41 39 38.3 39 35 V 22" fill="none" stroke="#181C19" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>
    <path d="M 24 24 L 40 8" fill="none" stroke="#181C19" stroke-width="3" stroke-linecap="round"/>
    <path d="M 31 8 H 40 V 17" fill="none" stroke="#181C19" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>
  </svg>
`)

// ===== 我的页面四宫格高定双色微件图标（取代原音乐下载箭头与K歌麦克风） =====
export const DOCK_FAV_ICON = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48">
    <path d="M24 39.5 C24 39.5 8 29.8 8 18.2 C8 12.6 12.3 8.5 17.4 8.5 C20.6 8.5 22.8 10.2 24 12.2 C25.2 10.2 27.4 8.5 30.6 8.5 C35.7 8.5 40 12.6 40 18.2 C40 29.8 24 39.5 24 39.5 Z" fill="#FCE7EA" stroke="#181C19" stroke-width="3" stroke-linejoin="round"/>
    <path d="M15 16.5 C15.8 14.5 17.5 13.5 19.2 13.5" fill="none" stroke="#E25A6D" stroke-width="2.6" stroke-linecap="round"/>
  </svg>
`)

export const DOCK_HISTORY_ICON = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48">
    <circle cx="24" cy="24" r="15.5" fill="#EAF3EC" stroke="#181C19" stroke-width="3"/>
    <path d="M24 15.5 V24.5 L30.5 28" fill="none" stroke="#2E6F40" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>
    <circle cx="24" cy="24.5" r="2.2" fill="#181C19"/>
  </svg>
`)

export const DOCK_AI_ICON = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48">
    <path d="M22 8 L25.4 18.6 L36 22 L25.4 25.4 L22 36 L18.6 25.4 L8 22 L18.6 18.6 Z" fill="#EAF3EC" stroke="#181C19" stroke-width="2.8" stroke-linejoin="round"/>
    <path d="M36 9 L37.4 13.2 L41.5 14.5 L37.4 15.8 L36 20 L34.6 15.8 L30.5 14.5 L34.6 13.2 Z" fill="#2E6F40"/>
    <circle cx="37" cy="34" r="2.6" fill="#E6A23C"/>
  </svg>
`)

export const DOCK_ORDER_ICON = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48">
    <path d="M12 17 H36 L38.5 37.5 C38.7 39.2 37.4 40.5 35.7 40.5 H12.3 C10.6 40.5 9.3 39.2 9.5 37.5 Z" fill="#F4EFE5" stroke="#181C19" stroke-width="3" stroke-linejoin="round"/>
    <path d="M18 17 V13.5 C18 10.2 20.7 7.5 24 7.5 C27.3 7.5 30 10.2 30 13.5 V17" fill="none" stroke="#181C19" stroke-width="3" stroke-linecap="round"/>
    <path d="M19.5 25 C20.8 27.5 27.2 27.5 28.5 25" fill="none" stroke="#2E6F40" stroke-width="2.8" stroke-linecap="round"/>
  </svg>
`)

// 票券卡微徽章精致矢量标
export const BADGE_SHAPE_GEM = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28">
    <polygon points="14,3 24,11 14,25 4,11" fill="#239B56"/>
    <polygon points="14,3 24,11 14,12" fill="#52C984"/>
    <polygon points="14,3 4,11 14,12" fill="#32B26B"/>
  </svg>
`)

export const BADGE_WORK_STAR = svgData(`
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32">
    <rect x="2" y="2" width="28" height="28" rx="9" fill="#FCE7EE"/>
    <path d="M16 7.5 L18.4 12.6 L24 13.3 L19.9 17.2 L20.9 22.8 L16 20 L11.1 22.8 L12.1 17.2 L8 13.3 L13.6 12.6 Z" fill="#E3547D"/>
  </svg>
`)
