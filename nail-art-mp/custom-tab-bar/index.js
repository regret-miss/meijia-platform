function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

const ROUTE_TO_KEY = {
  'pages/index/index': 'home',
  'pages/products/products': 'products',
  'pages/ai/ai': 'ai',
  'pages/forum/forum': 'forum',
  'pages/profile/profile': 'profile'
}

const KEY_TO_INDEX = {
  home: 0,
  products: 1,
  ai: 2,
  forum: 3,
  profile: 4
}

const TAB_ICONS = {
  home: {
    off: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8377" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M3.5 10.5L12 3.5l8.5 7"/><path d="M5.5 9.2V19a1.5 1.5 0 0 0 1.5 1.5h10A1.5 1.5 0 0 0 18.5 19V9.2"/><path d="M9.8 20.5v-5.2a1.2 1.2 0 0 1 1.2-1.2h2a1.2 1.2 0 0 1 1.2 1.2v5.2"/></svg>'),
    on: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none"><path d="M12 3.2L3.6 10.1a1 1 0 0 0-.35.76V19a2 2 0 0 0 2 2h4.25v-5.3c0-.66.54-1.2 1.2-1.2h2.6c.66 0 1.2.54 1.2 1.2V21h4.25a2 2 0 0 0 2-2v-8.14a1 1 0 0 0-.35-.76L12 3.2z" fill="#171513"/><circle cx="12" cy="9.4" r="1.45" fill="#D5B274"/></svg>')
  },
  products: {
    off: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8377" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M6.2 8.2h11.6l1.1 10.4a1.8 1.8 0 0 1-1.79 2H6.89a1.8 1.8 0 0 1-1.79-2L6.2 8.2z"/><path d="M9 8.2V6.6a3 3 0 0 1 6 0v1.6"/></svg>'),
    on: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none"><path d="M9 8.2V6.6a3 3 0 0 1 6 0v1.6" stroke="#171513" stroke-width="1.9" stroke-linecap="round"/><path d="M5.8 8.2h12.4l1.15 10.4a2 2 0 0 1-1.99 2.2H6.64a2 2 0 0 1-1.99-2.2L5.8 8.2z" fill="#171513"/><path d="M9.6 12.6h4.8" stroke="#D5B274" stroke-width="1.8" stroke-linecap="round"/></svg>')
  },
  forum: {
    off: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8377" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><rect x="3.8" y="4.2" width="16.4" height="14.2" rx="4.2"/><path d="M8.4 18.4l-2.6 2.3v-2.8"/><path d="M12 8.2l.85 2.15 2.15.85-2.15.85L12 14.2l-.85-2.15-2.15-.85 2.15-.85L12 8.2z"/></svg>'),
    on: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none"><path d="M8 4h8a4.2 4.2 0 0 1 4.2 4.2v6a4.2 4.2 0 0 1-4.2 4.2H9.6l-3.6 2.8v-3.1A4.2 4.2 0 0 1 3.8 14.2v-6A4.2 4.2 0 0 1 8 4z" fill="#171513"/><path d="M12 7.6l.95 2.45 2.45.95-2.45.95L12 14.4l-.95-2.45-2.45-.95 2.45-.95L12 7.6z" fill="#D5B274"/></svg>')
  },
  profile: {
    off: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C8377" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="8.2" r="3.6"/><path d="M4.8 19.6c1.2-3.4 3.8-5.1 7.2-5.1s6 1.7 7.2 5.1"/></svg>'),
    on: svgUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none"><circle cx="12" cy="8.1" r="3.9" fill="#171513"/><path d="M4.6 19.8c1.15-3.65 3.9-5.4 7.4-5.4s6.25 1.75 7.4 5.4a1 1 0 0 1-.96 1.3H5.56a1 1 0 0 1-.96-1.3z" fill="#171513"/><circle cx="12" cy="17.8" r="1.15" fill="#D5B274"/></svg>')
  }
}

function resolveInitialKey() {
  try {
    const pages = getCurrentPages()
    const top = pages && pages[pages.length - 1]
    if (top && top.route && ROUTE_TO_KEY[top.route]) {
      return ROUTE_TO_KEY[top.route]
    }
  } catch (e) {}
  try {
    const app = getApp()
    if (app && app.globalData && app.globalData.activeTab && KEY_TO_INDEX[app.globalData.activeTab] != null) {
      return app.globalData.activeTab
    }
  } catch (e) {}
  return 'home'
}

Component({
  data: {
    current: 'home',
    activeIdx: 0,
    hidden: false,
    orbHidden: false,
    orbLanded: false,
    orbTapped: false,
    icons: TAB_ICONS
  },

  lifetimes: {
    attached() {
      const key = resolveInitialKey()
      this.syncActive(key, null)
    },
    detached() {
      if (this._orbTapTimer) {
        clearTimeout(this._orbTapTimer)
        this._orbTapTimer = null
      }
    }
  },

  pageLifetimes: {
    show() {
      const key = resolveInitialKey()
      this.syncActive(key, null)
    }
  },

  methods: {
    // 差量同步，仅在状态真正变化时触发一次 setData，消除切页闪烁与卡顿
    syncActive(key, hiddenFlag) {
      const idx = KEY_TO_INDEX[key]
      if (idx == null) return
      const patch = {}
      if (this.data.current !== key) patch.current = key
      if (this.data.activeIdx !== idx) patch.activeIdx = idx
      if (typeof hiddenFlag === 'boolean' && this.data.hidden !== hiddenFlag) {
        patch.hidden = hiddenFlag
      }
      if (Object.keys(patch).length) {
        this.setData(patch)
      }
    },

    getOrbRect(cb) {
      try {
        this.createSelectorQuery()
          .select('.center-green-orb')
          .boundingClientRect((rect) => {
            if (typeof cb === 'function') cb(rect || null)
          })
          .exec()
      } catch (e) {
        if (typeof cb === 'function') cb(null)
      }
    },

    _triggerOrbPop() {
      try {
        if (wx.vibrateShort) wx.vibrateShort({ type: 'light' })
      } catch (e) {}
      if (this._orbTapTimer) {
        clearTimeout(this._orbTapTimer)
        this._orbTapTimer = null
      }
      this.setData({ orbTapped: true })
      this._orbTapTimer = setTimeout(() => {
        this._orbTapTimer = null
        this.setData({ orbTapped: false })
      }, 380)
    },

    goTab(e) {
      const { key, url } = e.currentTarget.dataset
      if (!url || !key) return
      if (key === 'ai') {
        this._triggerOrbPop()
      }
      if (this.data.current === key) return
      const idx = KEY_TO_INDEX[key]
      // 0ms 乐观高亮：点击瞬间同步全局状态并启动滑块与图标过渡，不等待 onShow 回跳
      try {
        const app = getApp()
        if (app && app.globalData) app.globalData.activeTab = key
      } catch (err) {}
      if (idx != null) {
        this.setData({ current: key, activeIdx: idx })
      }
      wx.switchTab({
        url,
        fail: () => {
          wx.reLaunch({ url })
        }
      })
    }
  }
})
