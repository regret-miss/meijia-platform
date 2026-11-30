// 统一设备状态栏与微信右上角胶囊安全区测算（兼容灵动岛 / 刘海屏 / Android 全面屏）

let cachedMetrics = null

export function getNavMetrics() {
  if (cachedMetrics) return cachedMetrics
  let statusBarHeight = 44
  let windowWidth = 375
  let capsuleTop = 48
  let capsuleHeight = 32
  let capsuleBottom = 80

  try {
    const winInfo = (typeof wx !== 'undefined' && wx.getWindowInfo)
      ? wx.getWindowInfo()
      : (typeof wx !== 'undefined' && wx.getSystemInfoSync ? wx.getSystemInfoSync() : null)
    if (winInfo) {
      if (Number(winInfo.statusBarHeight) > 0) statusBarHeight = Number(winInfo.statusBarHeight)
      if (Number(winInfo.windowWidth) > 0) windowWidth = Number(winInfo.windowWidth)
    }
  } catch (e) {}

  try {
    const rect = typeof wx !== 'undefined' && wx.getMenuButtonBoundingClientRect
      ? wx.getMenuButtonBoundingClientRect()
      : null
    if (rect && rect.height > 0 && rect.bottom > 0) {
      capsuleTop = rect.top
      capsuleHeight = rect.height
      capsuleBottom = rect.bottom
    } else {
      capsuleTop = statusBarHeight + 4
      capsuleHeight = 32
      capsuleBottom = capsuleTop + capsuleHeight
    }
  } catch (e) {
    capsuleTop = statusBarHeight + 4
    capsuleHeight = 32
    capsuleBottom = capsuleTop + capsuleHeight
  }

  // 顶部内容完整避开微信胶囊的安全高度（px）
  const headerTopPx = Math.max(Math.ceil(capsuleBottom + 8), statusBarHeight + 44)
  cachedMetrics = {
    statusBarHeight,
    windowWidth,
    navPaddingTop: capsuleTop,
    navBarHeight: capsuleHeight,
    capsuleBottom,
    headerTopPx
  }
  return cachedMetrics
}

export function getHeaderTopPx() {
  return getNavMetrics().headerTopPx
}
