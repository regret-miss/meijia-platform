import { LumiMascotEngine } from '../../utils/lumiMascotEngine.js'
import { getHeaderTopPx } from '../../utils/layout.js'

Component({
  properties: {
    visible: { type: Boolean, value: false },
    ready: { type: Boolean, value: false },
    minDuration: { type: Number, value: 1750 },
    maxDuration: { type: Number, value: 3500 }
  },

  data: {
    mounted: false,
    docking: false,
    finished: false,
    topSafePx: getHeaderTopPx(),
    progress: 18,
    canvasFailed: false
  },

  observers: {
    visible(val) {
      if (val) this._openSplash()
    },
    ready(isReady) {
      if (isReady && this.data.mounted && !this.data.docking) this._tryFinish()
    }
  },

  lifetimes: {
    attached() {
      if (this.data.visible) this._openSplash()
    },
    detached() {
      this._cleanup()
    }
  },

  methods: {
    _openSplash() {
      if (this._opened) return
      this._opened = true
      this._lastInteractAt = 0
      this._minReached = false
      this.setData({ mounted: true, docking: false, finished: false, progress: 18 }, () => {
        setTimeout(() => this._initCanvas(), 30)
      })
      this._startChoreography()
    },

    _startChoreography() {
      this._clearTimers()
      this._progTimer = setInterval(() => {
        if (this.data.docking) return
        const cur = this.data.progress
        const target = this.data.ready ? 98 : 86
        if (cur < target) {
          const step = this.data.ready ? 12 : Math.max(2, Math.round((target - cur) * 0.22))
          this.setData({ progress: Math.min(target, cur + step) })
        }
      }, 140)

      this._phase1Timer = setTimeout(() => {
        if (!this.data.docking && this._engine) this._engine.setState('curious')
      }, 640)

      this._phase2Timer = setTimeout(() => {
        if (!this.data.docking && this._engine) {
          this._engine.setShape('almond', { trick: true })
          this._engine.setState('happy')
        }
      }, 1220)

      this._minTimer = setTimeout(() => {
        this._minReached = true
        if (this.data.ready) this._tryFinish()
      }, Math.max(900, Number(this.data.minDuration) || 1750))

      this._maxTimer = setTimeout(() => {
        this._beginDockExit()
      }, Math.max(2400, Number(this.data.maxDuration) || 3500))
    },

    _tryFinish() {
      if (!this._minReached || this.data.docking) return
      const sinceTouch = Date.now() - this._lastInteractAt
      if (this._lastInteractAt > 0 && sinceTouch < 750) {
        clearTimeout(this._deferTimer)
        this._deferTimer = setTimeout(() => this._tryFinish(), 750 - sinceTouch)
        return
      }
      this._beginDockExit()
    },

    // 计算底栏「AI定制」圆钮中心与半径（Canvas 本地坐标）
    _resolveDockTarget(rect) {
      let winW = 375
      let winH = 812
      let safeBottom = 0
      try {
        const info = wx.getWindowInfo ? wx.getWindowInfo() : wx.getSystemInfoSync()
        winW = info.windowWidth || 375
        winH = info.windowHeight || 812
        if (info.safeArea && typeof info.safeArea.bottom === 'number') {
          safeBottom = Math.max(0, winH - info.safeArea.bottom)
        }
      } catch (e) {}

      const rpx2px = winW / 750
      const left = (this._rect && this._rect.left) || 0
      const top = (this._rect && this._rect.top) || 0

      // 几何兜底：底栏 padding-bottom 20rpx + 安全区，胶囊高 118rpx，托环上浮 34rpx，灵珠直径 92rpx
      let targetX = winW * 0.5
      let targetY = winH - (112 * rpx2px + safeBottom)
      let targetR = 46 * rpx2px

      // 底栏隐藏时仅 opacity:0（无位移、无缩放），rect 即为最终像素级精确落位坐标
      if (rect && rect.width > 16 && rect.height > 16 && rect.top > winH * 0.55) {
        targetX = rect.left + rect.width * 0.5
        targetY = rect.top + rect.height * 0.5
        targetR = rect.width * 0.5
      }
      return { targetX: targetX - left, targetY: targetY - top, targetR }
    },

    _beginDockExit() {
      if (this.data.docking || !this.data.mounted) return
      this._clearTimers()
      this.setData({ docking: true, progress: 100 })

      if (!this._engine) {
        this.triggerEvent('dockstart')
        this.triggerEvent('dockland')
        this._finish()
        return
      }

      let flightStarted = false
      const startFlight = (target) => {
        if (flightStarted) return
        flightStarted = true
        // 小露米起势后 140ms 再让底栏柔和浮现，避免底栏抢先出现遮挡开屏
        this._dockStartTimer = setTimeout(() => this.triggerEvent('dockstart'), 140)
        // 绝对安全兜底：即使真机后台切屏导致 rAF 暂停，1.4s 后仍保证收尾释放首页
        this._dockGuardTimer = setTimeout(() => {
          this.triggerEvent('dockstart')
          this.triggerEvent('dockland')
          this._finish()
        }, 1400)
        this._engine.startDockFlight({
          targetX: target.targetX,
          targetY: target.targetY,
          targetR: target.targetR,
          duration: 0.74,
          onLand: () => {
            this.triggerEvent('dockland')
          },
          onComplete: () => this._finish()
        })
      }

      // 底栏在开屏期间常驻且无位移/缩放，可直接测量精确像素坐标；120ms 未回调则自动走几何兜底
      try {
        const pages = getCurrentPages()
        const curPage = pages && pages[pages.length - 1]
        const tabBar = curPage && typeof curPage.getTabBar === 'function' ? curPage.getTabBar() : null
        if (tabBar && typeof tabBar.getOrbRect === 'function') {
          this._rectFallbackTimer = setTimeout(() => startFlight(this._resolveDockTarget(null)), 120)
          tabBar.getOrbRect((rect) => {
            if (this._rectFallbackTimer) {
              clearTimeout(this._rectFallbackTimer)
              this._rectFallbackTimer = null
            }
            startFlight(this._resolveDockTarget(rect))
          })
          return
        }
      } catch (e) {}
      startFlight(this._resolveDockTarget(null))
    },

    _finish() {
      if (this._finishing) return
      this._finishing = true
      if (this._dockGuardTimer) {
        clearTimeout(this._dockGuardTimer)
        this._dockGuardTimer = null
      }
      if (this._engine) {
        this._engine.clear()
        this._engine.stop()
      }
      // 先仅隐藏已清空的透明浮层（不立刻销毁同层 Canvas），等待底栏落位完全静止后再单次卸载，彻底杜绝收尾屏幕颤动
      this.setData({ finished: true })
      this._unmountTimer = setTimeout(() => {
        this._cleanup()
        this.triggerEvent('done')
      }, 280)
    },

    onSkipTap() {
      this._hapticLight()
      this._beginDockExit()
    },

    _getDpr() {
      try {
        const raw = wx.getWindowInfo
          ? (wx.getWindowInfo().pixelRatio || 2)
          : (wx.getSystemInfoSync().pixelRatio || 2)
        // 全屏 Canvas 在真机 3x 屏限制为 2x，降低 56% 显存与填充压力，防止安卓低中端机启动卡死
        return Math.min(raw, 2)
      } catch (e) {
        return 2
      }
    },

    _initCanvas() {
      try {
        this.createSelectorQuery()
          .select('#lumiSplashCanvas')
          .fields({ node: true, size: true, rect: true })
          .exec((res) => {
            try {
              const item = res && res[0]
              if (!item || !item.node || !item.width || !item.height) {
                this.setData({ canvasFailed: true })
                return
              }
              const canvas = item.node
              const ctx = canvas.getContext('2d')
              if (!ctx) {
                this.setData({ canvasFailed: true })
                return
              }
              const dpr = this._getDpr()
              canvas.width = Math.round(item.width * dpr)
              canvas.height = Math.round(item.height * dpr)
              this._rect = { left: item.left || 0, top: item.top || 0, width: item.width, height: item.height }

              const rpx2px = item.width / 750
              this._engine = new LumiMascotEngine(canvas, ctx, {
                width: item.width,
                height: item.height,
                dpr,
                mode: 'hold',
                state: 'waking',
                shape: 'orb',
                finish: 'obsidian',
                drawBackdrop: true,
                medallionRadius: 172 * rpx2px,
                showPedestal: true,
                showOrbit: true,
                enableMagneticField: true,
                enableCraftOrbs: true,
                enableSling: true,
                autoMorphShapes: true,
                autoMorphIntervalSec: 2.4,
                onInteract: () => {
                  this._lastInteractAt = Date.now()
                  this._hapticLight()
                }
              })
              this._engine.start()
            } catch (err) {
              console.warn('[LUMI-SPLASH] Canvas init fallback:', err && err.message)
              this.setData({ canvasFailed: true })
            }
          })
      } catch (err) {
        this.setData({ canvasFailed: true })
      }
    },

    _extractStagePoint(e) {
      const touch = (e && e.touches && e.touches[0]) || (e && e.changedTouches && e.changedTouches[0])
      if (!touch || !this._rect) return null
      const cx = typeof touch.clientX === 'number' ? touch.clientX : touch.x
      const cy = typeof touch.clientY === 'number' ? touch.clientY : touch.y
      return { x: cx - this._rect.left, y: cy - this._rect.top }
    },

    onStageTouchStart(e) {
      if (this.data.docking || !this._engine) return
      this._lastInteractAt = Date.now()
      const pt = this._extractStagePoint(e)
      if (pt) this._engine.pointerDown(pt.x, pt.y)
    },

    onStageTouchMove(e) {
      if (this.data.docking || !this._engine) return
      this._lastInteractAt = Date.now()
      const pt = this._extractStagePoint(e)
      if (pt) this._engine.pointerMove(pt.x, pt.y)
    },

    onStageTouchEnd(e) {
      if (this.data.docking || !this._engine) return
      const pt = this._extractStagePoint(e)
      this._engine.pointerUp(pt ? pt.x : null, pt ? pt.y : null)
    },

    onStageTouchCancel() {
      if (this._engine) this._engine.pointerLeave()
    },

    _clearTimers() {
      ['_progTimer'].forEach((k) => { if (this[k]) { clearInterval(this[k]); this[k] = null } })
      ;['_phase1Timer', '_phase2Timer', '_minTimer', '_maxTimer', '_deferTimer', '_dockStartTimer', '_dockGuardTimer', '_rectFallbackTimer', '_unmountTimer'].forEach((k) => {
        if (this[k]) { clearTimeout(this[k]); this[k] = null }
      })
    },

    _cleanup() {
      this._clearTimers()
      this._opened = false
      this._finishing = false
      if (this._engine) {
        this._engine.destroy()
        this._engine = null
      }
    },

    _hapticLight() {
      try {
        if (wx.vibrateShort) wx.vibrateShort({ type: 'light', fail: () => {} })
      } catch (e) {}
    }
  }
})
