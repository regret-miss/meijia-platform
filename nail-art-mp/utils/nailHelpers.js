// 统一导航与手寸测量共享助手

const TAB_ROUTE_TO_KEY = {
  '/pages/index/index': 'home',
  '/pages/products/products': 'products',
  '/pages/ai/ai': 'ai',
  '/pages/forum/forum': 'forum',
  '/pages/profile/profile': 'profile'
}

const TAB_ROUTES = new Set(Object.keys(TAB_ROUTE_TO_KEY))

export function isTabRoute(url = '') {
  const clean = String(url).split('?')[0]
  return TAB_ROUTES.has(clean)
}

export function navigateSmart(url) {
  if (!url) return
  if (isTabRoute(url)) {
    const clean = String(url).split('?')[0]
    try {
      const app = getApp()
      if (app && app.globalData && TAB_ROUTE_TO_KEY[clean]) {
        app.globalData.activeTab = TAB_ROUTE_TO_KEY[clean]
      }
    } catch (e) {}
    wx.switchTab({
      url: clean,
      fail: () => wx.reLaunch({ url: clean })
    })
  } else {
    wx.navigateTo({
      url,
      fail: () => wx.redirectTo({ url })
    })
  }
}

export function syncTabBar(pageInstance, currentKey) {
  try {
    const app = getApp()
    if (app && app.globalData) app.globalData.activeTab = currentKey
  } catch (e) {}
  if (!pageInstance || typeof pageInstance.getTabBar !== 'function') return
  try {
    const bar = pageInstance.getTabBar()
    if (!bar) return
    if (typeof bar.syncActive === 'function') {
      bar.syncActive(currentKey, false)
      return
    }
    if (typeof bar.setData === 'function') {
      const patch = {}
      if (bar.data.current !== currentKey) patch.current = currentKey
      if (bar.data.hidden !== false) patch.hidden = false
      if (Object.keys(patch).length) bar.setData(patch)
    }
  } catch (e) {}
}

export function setTabBarHidden(pageInstance, hidden) {
  const shouldHide = !!hidden
  if (!pageInstance || typeof pageInstance.getTabBar !== 'function') return
  try {
    const bar = pageInstance.getTabBar()
    if (bar && typeof bar.setData === 'function' && bar.data.hidden !== shouldHide) {
      bar.setData({ hidden: shouldHide })
    }
  } catch (e) {}
}

export const NAIL_SIZE_PRESETS = [
  { key: 'XS', value: 'XS码 (14/10/11/10/8mm)', code: 'XS 码', mm: '14 / 10 / 11 / 10 / 8 mm', desc: '纤细小甲床' },
  { key: 'S', value: 'S码 (15/11/12/11/8.5mm)', code: 'S 码', mm: '15 / 11 / 12 / 11 / 8.5 mm', desc: '偏窄优雅甲床' },
  { key: 'M', value: 'M码 (16/12/13/12/9mm)', code: 'M 码', mm: '16 / 12 / 13 / 12 / 9 mm', desc: '标准通用甲床（多数人适用）' },
  { key: 'L', value: 'L码 (17/13/14/13/10mm)', code: 'L 码', mm: '17 / 13 / 14 / 13 / 10 mm', desc: '偏宽扁平甲床' }
]

export const NAIL_MEASURE_STEPS = [
  '1. 取一段透明胶带横贴在指甲最宽处，用细笔在左右两侧边缘做标记；',
  '2. 撕下胶带平贴在直尺上，读取五指宽度（单位 mm，顺序：大拇指 / 食指 / 中指 / 无名指 / 小指）；',
  '3. 若某指数据介于两个尺码之间，建议按「宁大勿小」原则选大一码（可用搓条微调边缘）；',
  '4. 长度参考：短款 13mm（敲键盘零负担）· 中长款 16mm（最显手细长）· 修长款 18mm（拍照出片）。'
]

export function showNailMeasureGuide() {
  wx.showModal({
    title: '1 分钟手寸测量指南',
    content: NAIL_MEASURE_STEPS.join('\n'),
    showCancel: false,
    confirmText: '我学会了'
  })
}

export function formatDateTime(raw, mode = 'full') {
  if (raw == null || raw === '') return ''
  const pad = (n) => String(n).padStart(2, '0')
  let year = ''
  let month = ''
  let day = ''
  let hour = '00'
  let min = '00'

  if (Array.isArray(raw) && raw.length >= 3) {
    year = String(raw[0])
    month = pad(raw[1])
    day = pad(raw[2])
    if (raw.length >= 5) {
      hour = pad(raw[3])
      min = pad(raw[4])
    }
  } else if (typeof raw === 'number' || (typeof raw === 'string' && /^\d{10,13}$/.test(raw.trim()))) {
    const num = Number(raw)
    const ms = num < 1e12 ? num * 1000 : num
    const d = new Date(ms)
    if (Number.isNaN(d.getTime())) return ''
    year = String(d.getFullYear())
    month = pad(d.getMonth() + 1)
    day = pad(d.getDate())
    hour = pad(d.getHours())
    min = pad(d.getMinutes())
  } else {
    const s = String(raw).trim().replace('T', ' ')
    const m = s.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})(?:\s+(\d{1,2}):(\d{1,2}))?/)
    if (m) {
      year = m[1]
      month = pad(m[2])
      day = pad(m[3])
      hour = m[4] ? pad(m[4]) : '00'
      min = m[5] ? pad(m[5]) : '00'
    } else {
      return mode === 'date' ? s.slice(0, 10) : s.slice(0, 16)
    }
  }

  if (mode === 'date') return `${year}-${month}-${day}`
  if (mode === 'short') return `${month}-${day} ${hour}:${min}`
  return `${year}-${month}-${day} ${hour}:${min}`
}

export function isValidCnPhone(phone) {
  return /^1[3-9]\d{9}$/.test(String(phone || '').trim())
}

export function pickWeChatAddress() {
  return new Promise((resolve, reject) => {
    if (!wx.chooseAddress) {
      reject(new Error('当前微信版本不支持一键导入地址，请手动填写'))
      return
    }
    wx.chooseAddress({
      success: (res) => {
        const fullAddress = [
          res.provinceName,
          res.cityName,
          res.countyName,
          res.detailInfo
        ].filter(Boolean).join(' ')
        resolve({
          recipient: res.userName || '',
          phone: res.telNumber || '',
          address: fullAddress
        })
      },
      fail: (err) => {
        if (err && err.errMsg && /cancel/i.test(err.errMsg)) {
          reject(new Error('CANCELLED'))
          return
        }
        reject(new Error('无法获取微信地址，请手动编辑或检查授权'))
      }
    })
  })
}
