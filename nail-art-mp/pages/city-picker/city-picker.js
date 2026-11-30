import { nailStore } from '../../utils/mockData.js'
import { getNavMetrics } from '../../utils/layout.js'
import { navigateSmart } from '../../utils/nailHelpers.js'
import {
  CHINA_CITIES,
  HOT_CITIES,
  getGroupedCities,
  getRecentCities,
  getCachedLocation,
  saveCachedLocation,
  findCityInfo,
  requestWechatLocation,
  getLocationErrorMessage
} from '../../utils/location.js'

function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const ICONS = {
  back: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#181818" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <polyline points="15 18 9 12 15 6"/>
  </svg>`),
  search: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8A85" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
    <circle cx="10.8" cy="10.8" r="6.5"/>
    <path d="M16 16l4 4"/>
  </svg>`),
  close: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#555555" stroke-width="2" stroke-linecap="round">
    <path d="M5.5 5.5l9 9M14.5 5.5l-9 9"/>
  </svg>`),
  pin: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FF2442">
    <path d="M12 2.5C7.9 2.5 4.5 5.8 4.5 9.9c0 5.4 7.5 11.6 7.5 11.6s7.5-6.2 7.5-11.6c0-4.1-3.4-7.4-7.5-7.4zm0 10.1a2.7 2.7 0 1 1 0-5.4 2.7 2.7 0 0 1 0 5.4z"/>
  </svg>`),
  locate: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <circle cx="12" cy="12" r="4.8"/>
    <path d="M12 2.5v3M12 18.5v3M2.5 12h3M18.5 12h3"/>
  </svg>`)
}

const nav = getNavMetrics()
const grouped = getGroupedCities()

Page({
  data: {
    navPaddingTop: nav.navPaddingTop,
    navBarHeight: nav.navBarHeight,
    icons: ICONS,
    keyword: '',
    currentCity: '',
    currentProvince: '',
    gpsStatusText: '点击右侧使用微信实时定位',
    locating: false,
    recentCities: [],
    hotCities: HOT_CITIES,
    groupedCities: grouped,
    letters: grouped.map((g) => g.letter),
    activeLetter: '',
    scrollTarget: '',
    filteredCities: []
  },

  onLoad() {
    this.syncCurrentLocation()
  },

  onUnload() {
    if (this._backTimer) {
      clearTimeout(this._backTimer)
      this._backTimer = null
    }
  },

  syncCurrentLocation() {
    const cached = getCachedLocation()
    const recentCities = getRecentCities()
    if (cached && cached.city) {
      this.setData({
        currentCity: cached.city,
        currentProvince: cached.province || '',
        gpsStatusText: cached.source === 'wechat' ? '微信地理位置实时定位 · 点击选用' : '当前已选城市 · 可随时重新定位',
        recentCities
      })
    } else {
      this.setData({
        currentCity: '',
        currentProvince: '',
        gpsStatusText: '授权微信地理位置，精准发现同城美甲',
        recentCities
      })
    }
  },

  goBack() {
    wx.navigateBack({
      fail: () => navigateSmart('/pages/forum/forum')
    })
  },

  onKeywordInput(e) {
    const kw = (e.detail.value || '').trim()
    if (!kw) {
      this.setData({ keyword: '', filteredCities: [] })
      return
    }
    const lower = kw.toLowerCase()
    const filtered = CHINA_CITIES.filter((c) =>
      c.city.toLowerCase().includes(lower) ||
      c.province.toLowerCase().includes(lower) ||
      (c.initial && c.initial.toLowerCase() === lower)
    )
    this.setData({ keyword: kw, filteredCities: filtered })
  },

  clearKeyword() {
    this.setData({ keyword: '', filteredCities: [] })
  },

  async relocateNow() {
    if (this.data.locating) return
    this.setData({ locating: true, gpsStatusText: '正在通过微信获取你的所在城市...' })
    try {
      const loc = await requestWechatLocation({ allowOpenSetting: true })
      nailStore.forumLocationChanged = true
      this.setData({
        locating: false,
        currentCity: loc.city,
        currentProvince: loc.province || '',
        gpsStatusText: loc.reusedRecent ? '已复用近期微信定位 · 点击选用' : '微信地理位置实时定位成功',
        recentCities: getRecentCities()
      })
      wx.showToast({ title: `已定位至 ${loc.city}`, icon: 'none' })
      if (this._backTimer) clearTimeout(this._backTimer)
      this._backTimer = setTimeout(() => {
        this._backTimer = null
        this.goBack()
      }, 450)
    } catch (err) {
      const msg = getLocationErrorMessage(err)
      this.setData({
        locating: false,
        gpsStatusText: msg
      })
      wx.showToast({ title: msg.slice(0, 26), icon: 'none' })
    }
  },

  useCurrentCity() {
    if (!this.data.currentCity) {
      this.relocateNow()
      return
    }
    nailStore.forumLocationChanged = true
    this.goBack()
  },

  pickCity(e) {
    const cityName = e.currentTarget.dataset.city
    if (!cityName) return
    const info = findCityInfo(cityName)
    saveCachedLocation({
      city: info.city,
      province: info.province,
      latitude: info.lat,
      longitude: info.lng,
      source: 'manual',
      authorized: true,
      updatedAt: Date.now()
    })
    nailStore.forumLocationChanged = true
    this.setData({
      currentCity: info.city,
      currentProvince: info.province || '',
      recentCities: getRecentCities()
    })
    this.goBack()
  },

  jumpToLetter(e) {
    const letter = e.currentTarget.dataset.letter
    if (!letter) return
    this.setData({
      activeLetter: letter,
      scrollTarget: `sec-${letter}`
    })
  }
})
