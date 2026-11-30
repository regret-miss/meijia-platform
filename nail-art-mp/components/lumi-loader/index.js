import {
  LumiMascotEngine,
  LUMI_SHAPES,
  LUMI_FINISHES,
  finishFromCraftLabel,
  shapeFromNailLabel
} from '../../utils/lumiMascotEngine.js'

const STAGE_TO_STATE = ['curious', 'thinking', 'crafting']
const STAGE_PILLS = [
  { idx: 0, label: '解析肤色工艺' },
  { idx: 1, label: '构图甲型对齐' },
  { idx: 2, label: '2K 釉面精绘' }
]
const POKE_WHISPERS = [
  '小露米正在调配猫眼磁粉...',
  '轻滑屏幕，看猫眼追光随指尖流转',
  '再戳一下，试试切换不同高定甲型',
  '工坊级光疗封层渲染中...'
]

function resolveShapeKey(val) {
  if (!val) return 'orb'
  if (LUMI_SHAPES[val]) return val
  return shapeFromNailLabel(val)
}

function resolveFinishKey(val) {
  if (!val) return 'obsidian'
  if (LUMI_FINISHES[val]) return val
  return finishFromCraftLabel(val)
}

Component({
  properties: {
    variant: {
      type: String,
      value: 'stage' // 'stage' | 'inline' | 'modal'
    },
    state: {
      type: String,
      value: ''
    },
    mode: {
      type: String,
      value: 'hold' // 'hold' | 'onboarding'
    },
    shape: {
      type: String,
      value: 'orb'
    },
    finish: {
      type: String,
      value: 'obsidian'
    },
    stageIdx: {
      type: Number,
      value: 0
    },
    title: {
      type: String,
      value: '小露米正在精绘方案...'
    },
    subtitle: {
      type: String,
      value: '轻触或拖动小露米可互动追光'
    },
    interactive: {
      type: Boolean,
      value: true
    },
    showControls: {
      type: Boolean,
      value: true
    }
  },

  data: {
    stagePills: STAGE_PILLS,
    activeShapeLabel: '暖玉灵珠',
    activeFinishLabel: '曜石丝绒',
    whisperText: '',
    elapsedSec: 0,
    canvasFailed: false
  },

  observers: {
    stageIdx(idx) {
      if (this._engine && !this.data.state) {
        const mapped = STAGE_TO_STATE[Math.max(0, Math.min(2, Number(idx) || 0))] || 'crafting'
        this._engine.setState(mapped)
      }
    },
    state(val) {
      if (this._engine && val) {
        this._engine.setState(val)
      }
    },
    shape(val) {
      const key = resolveShapeKey(val)
      if (this._engine) {
        this._engine.setShape(key, { trick: true })
      }
      this.setData({ activeShapeLabel: (LUMI_SHAPES[key] && LUMI_SHAPES[key].label) || '暖玉灵珠' })
    },
    finish(val) {
      const key = resolveFinishKey(val)
      if (this._engine) {
        this._engine.setFinish(key)
      }
      this.setData({ activeFinishLabel: (LUMI_FINISHES[key] && LUMI_FINISHES[key].label) || '曜石丝绒' })
    }
  },

  lifetimes: {
    attached() {
      const sKey = resolveShapeKey(this.data.shape)
      const fKey = resolveFinishKey(this.data.finish)
      this.setData({
        activeShapeLabel: LUMI_SHAPES[sKey].label,
        activeFinishLabel: LUMI_FINISHES[fKey].label
      })
      if (this.data.variant === 'stage') {
        this._startElapsedTimer()
      }
    },
    ready() {
      this._initCanvas()
    },
    detached() {
      this._stopElapsedTimer()
      if (this._engine) {
        this._engine.destroy()
        this._engine = null
      }
    }
  },

  pageLifetimes: {
    show() {
      if (this._engine) this._engine.start()
    },
    hide() {
      if (this._engine) this._engine.stop()
    }
  },

  methods: {
    _startElapsedTimer() {
      this._stopElapsedTimer()
      this._elapsedStart = Date.now()
      this.setData({ elapsedSec: 0 })
      this._elapsedTimer = setInterval(() => {
        const sec = Math.floor((Date.now() - this._elapsedStart) / 1000)
        this.setData({ elapsedSec: sec })
      }, 1000)
    },

    _stopElapsedTimer() {
      if (this._elapsedTimer) {
        clearInterval(this._elapsedTimer)
        this._elapsedTimer = null
      }
    },

    _getDpr() {
      try {
        const raw = wx.getWindowInfo
          ? (wx.getWindowInfo().pixelRatio || 2)
          : (wx.getSystemInfoSync().pixelRatio || 2)
        // 真机 Android 3x 屏高密画布易掉帧，封顶 2x 兼顾清晰度与流畅度
        return Math.min(raw, 2)
      } catch (e) {
        return 2
      }
    },

    _initCanvas() {
      try {
        const query = this.createSelectorQuery()
        query
          .select('#lumiLoaderCanvas')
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
              this._rect = { left: item.left, top: item.top, width: item.width, height: item.height }

              const initState = this.data.state || STAGE_TO_STATE[this.data.stageIdx] || 'loading'
              const shapeKey = resolveShapeKey(this.data.shape)
              const finishKey = resolveFinishKey(this.data.finish)

              const isStage = this.data.variant === 'stage'
              this._engine = new LumiMascotEngine(canvas, ctx, {
                width: item.width,
                height: item.height,
                dpr,
                mode: this.data.mode || 'hold',
                state: initState,
                shape: shapeKey,
                finish: finishKey,
                bodyScale: isStage ? 0.24 : 0.28,
                showPedestal: true,
                showOrbit: true,
                enableMagneticField: isStage,
                enableCraftOrbs: isStage,
                enableSling: isStage,
                autoMorphShapes: true,
                autoMorphIntervalSec: 2.6,
                onInteract: (info) => {
                  this._hapticLight()
                  const msg = info.message || POKE_WHISPERS[(info.count - 1) % POKE_WHISPERS.length]
                  this.setData({
                    activeShapeLabel: info.shapeLabel,
                    activeFinishLabel: info.finishLabel,
                    whisperText: msg
                  })
                  this.triggerEvent('interact', info)
                }
              })
              this._engine.start()
            } catch (err) {
              console.warn('[LUMI-LOADER] canvas init fallback:', err)
              this.setData({ canvasFailed: true })
            }
          })
      } catch (err) {
        console.warn('[LUMI-LOADER] query fallback:', err)
        this.setData({ canvasFailed: true })
      }
    },

    _refreshRect(cb) {
      const query = this.createSelectorQuery()
      query.select('#lumiLoaderCanvas').boundingClientRect((rect) => {
        if (rect && rect.width > 0) {
          this._rect = rect
        }
        if (cb) cb(this._rect)
      }).exec()
    },

    _extractLocalPoint(e) {
      const touch = (e && e.touches && e.touches[0]) || (e && e.changedTouches && e.changedTouches[0])
      if (!touch || !this._rect) return null
      const cx = typeof touch.clientX === 'number' ? touch.clientX : touch.x
      const cy = typeof touch.clientY === 'number' ? touch.clientY : touch.y
      if (typeof touch.x === 'number' && typeof touch.clientX !== 'number') {
        return { x: touch.x, y: touch.y }
      }
      return {
        x: cx - this._rect.left,
        y: cy - this._rect.top
      }
    },

    onCanvasTouchStart(e) {
      if (!this.data.interactive || !this._engine) return
      const pt = this._extractLocalPoint(e)
      if (pt) {
        this._engine.pointerDown(pt.x, pt.y)
      } else {
        this._refreshRect(() => {
          const retryPt = this._extractLocalPoint(e)
          if (retryPt && this._engine) this._engine.pointerDown(retryPt.x, retryPt.y)
        })
      }
    },

    onCanvasTouchMove(e) {
      if (!this.data.interactive || !this._engine) return
      const pt = this._extractLocalPoint(e)
      if (pt) this._engine.pointerMove(pt.x, pt.y)
    },

    onCanvasTouchEnd(e) {
      if (!this.data.interactive || !this._engine) return
      const pt = this._extractLocalPoint(e)
      this._engine.pointerUp(pt ? pt.x : null, pt ? pt.y : null)
    },

    onCanvasTouchCancel() {
      if (!this._engine) return
      this._engine.pointerLeave()
    },

    onCycleShape() {
      if (!this._engine) return
      const next = this._engine.cycleShape()
      this._hapticLight()
      this.setData({
        activeShapeLabel: LUMI_SHAPES[next].label,
        whisperText: `已切换「${LUMI_SHAPES[next].label}」轮廓预览`
      })
    },

    onCycleFinish() {
      if (!this._engine) return
      const next = this._engine.cycleFinish()
      this._hapticLight()
      this.setData({
        activeFinishLabel: LUMI_FINISHES[next].label,
        whisperText: `已切换「${LUMI_FINISHES[next].label}」猫眼光感`
      })
    },

    onPokeBtn() {
      if (!this._engine) return
      this._engine.poke()
    },

    _hapticLight() {
      try {
        if (wx.vibrateShort) {
          wx.vibrateShort({ type: 'light', fail: () => {} })
        }
      } catch (e) {}
    }
  }
})
