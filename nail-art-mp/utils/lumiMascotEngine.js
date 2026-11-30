/**
 * LUMI NAIL Interactive Mascot & Magnetic Cat-Eye Engine (Canvas 2D / Zero-Dependency)
 *
 * Upgraded with Concept A + Concept C signature effects on the Warm Porcelain Atelier system:
 * - 120Hz sub-stepped damped harmonic spring physics (Apple Fluid Interfaces / Grok study)
 * - 5 original procedural nail & atelier silhouettes (96-pt polar ring + Catmull-Rom closed spline)
 * - 3D sculptural Fresnel rim, specular dome & sweeping diagonal cat-eye magnetic light beam
 * - Interactive 240+ Magnetic Cat-Eye Shimmer Dust Field (finger/pointer acts as a real magnet!)
 * - Real Grab, Drag & Sling momentum physics with elastic spring-back & shockwave ripples
 * - 3 hit-testable 2.5D orbiting 3D jewel craft spheres (emerald cat-eye / pearl gold / blush aurora)
 * - Hold-to-ignite magnetic vortex charge (setCharge 0..1) for splash curtain reveal
 * - Runs identically on WeChat Mini Program `<canvas type="2d">` and Web HTML5 `<canvas>`
 */

const TAU = Math.PI * 2
const RING_N = 96
const EYE_N = 32
const SUB_DT = 1 / 120

// ---------- Math & Spring Solver ----------

function clamp(v, min, max) {
  return v < min ? min : v > max ? max : v
}

function lerp(a, b, t) {
  return a + (b - a) * t
}

function rand(min, max) {
  return min + Math.random() * (max - min)
}

function randSign() {
  return Math.random() < 0.5 ? -1 : 1
}

function easeInOutCubic(t) {
  return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2
}

function frameLerp(rate, dt) {
  return 1 - Math.exp(Math.log(1 - rate) * 60 * dt)
}

function createSpring(initial) {
  return { x: initial, v: 0, t: initial }
}

function stepSpring(s, freq, damp, dt) {
  s.v += (-2 * damp * freq * s.v - freq * freq * (s.x - s.t)) * dt
  s.x += s.v * dt
  if (!Number.isFinite(s.x) || !Number.isFinite(s.v)) {
    s.x = s.t
    s.v = 0
  }
}

// ---------- LUMI NAIL Material & Finish Palettes (Warm Porcelain Atelier) ----------

export const LUMI_FINISHES = {
  obsidian: {
    id: 'obsidian',
    label: '曜石丝绒',
    bodyTop: '#45403A',
    bodyMid: '#1E1B18',
    bodyBot: '#0F0D0B',
    rimLight: 'rgba(248, 232, 198, 0.58)',
    catEyeCore: 'rgba(246, 224, 174, 0.62)',
    catEyeGlow: 'rgba(196, 158, 92, 0.30)',
    eyeFill: '#FAF6EE',
    eyeGlow: 'rgba(245, 223, 175, 0.45)',
    orbitPrimary: '#C59E59',
    orbitSecondary: 'rgba(23, 21, 19, 0.16)',
    dustColors: ['#C8A15A', '#DFC084', '#8E7344', '#FFFFFF', '#B38E52'],
    particles: ['#D8B46C', '#F2DEC0', '#B38E52', '#FFFFFF', '#E6C280'],
    shadow: 'rgba(23, 21, 19, 0.22)'
  },
  jade: {
    id: 'jade',
    label: '青提猫眼',
    bodyTop: '#3C9B62',
    bodyMid: '#1F633B',
    bodyBot: '#0F331D',
    rimLight: 'rgba(218, 252, 228, 0.66)',
    catEyeCore: 'rgba(220, 255, 232, 0.72)',
    catEyeGlow: 'rgba(116, 222, 158, 0.36)',
    eyeFill: '#F6FCF8',
    eyeGlow: 'rgba(190, 245, 206, 0.50)',
    orbitPrimary: '#2D8A50',
    orbitSecondary: 'rgba(35, 122, 62, 0.18)',
    dustColors: ['#2D8A50', '#6EC98E', '#C8A15A', '#E6F9EC', '#1E6238'],
    particles: ['#9EE5B7', '#E6F9EC', '#D8B46C', '#FFFFFF', '#59B87A'],
    shadow: 'rgba(20, 62, 36, 0.22)'
  },
  porcelain: {
    id: 'porcelain',
    label: '湘绣玉釉',
    bodyTop: '#524436',
    bodyMid: '#2B231C',
    bodyBot: '#15100C',
    rimLight: 'rgba(252, 232, 192, 0.62)',
    catEyeCore: 'rgba(250, 221, 162, 0.66)',
    catEyeGlow: 'rgba(208, 162, 88, 0.32)',
    eyeFill: '#FCF7EC',
    eyeGlow: 'rgba(244, 209, 142, 0.48)',
    orbitPrimary: '#CFA254',
    orbitSecondary: 'rgba(179, 142, 82, 0.20)',
    dustColors: ['#CFA254', '#E8C988', '#A37B39', '#FFF8EA', '#D49A6A'],
    particles: ['#E8C27A', '#F7E7C6', '#D48A5E', '#FFFFFF', '#C49A52'],
    shadow: 'rgba(42, 31, 18, 0.22)'
  },
  chrome: {
    id: 'chrome',
    label: '液态钛银',
    bodyTop: '#58606C',
    bodyMid: '#242830',
    bodyBot: '#111318',
    rimLight: 'rgba(240, 245, 252, 0.72)',
    catEyeCore: 'rgba(246, 250, 255, 0.72)',
    catEyeGlow: 'rgba(166, 182, 204, 0.34)',
    eyeFill: '#FFFFFF',
    eyeGlow: 'rgba(226, 236, 250, 0.55)',
    orbitPrimary: '#8E99A8',
    orbitSecondary: 'rgba(36, 40, 48, 0.18)',
    dustColors: ['#9AA5B4', '#D6DEE8', '#6B7482', '#FFFFFF', '#C59E59'],
    particles: ['#FFFFFF', '#DCE3EC', '#9BA6B6', '#C8A15A', '#E8EDF5'],
    shadow: 'rgba(18, 22, 28, 0.24)'
  },
  peach: {
    id: 'peach',
    label: '蜜桃腮红',
    bodyTop: '#6B484D',
    bodyMid: '#41282C',
    bodyBot: '#241417',
    rimLight: 'rgba(255, 224, 220, 0.62)',
    catEyeCore: 'rgba(255, 212, 206, 0.64)',
    catEyeGlow: 'rgba(232, 146, 136, 0.32)',
    eyeFill: '#FEF5F4',
    eyeGlow: 'rgba(252, 205, 199, 0.48)',
    orbitPrimary: '#D98E84',
    orbitSecondary: 'rgba(86, 57, 61, 0.18)',
    dustColors: ['#D98E84', '#F2B8B0', '#C8A15A', '#FFF2F0', '#A86259'],
    particles: ['#F4B9B0', '#FDE7E3', '#D8B46C', '#FFFFFF', '#E08C82'],
    shadow: 'rgba(56, 30, 34, 0.22)'
  }
}

export function finishFromCraftLabel(craftLabel = '') {
  const s = String(craftLabel || '')
  if (/猫眼|青提|绿/.test(s)) return 'jade'
  if (/湘绣|非遗|雕花|金|琥珀/.test(s)) return 'porcelain'
  if (/极光|冰透|海盐|镜面|金属|苗银|银/.test(s)) return 'chrome'
  if (/腮红|果冻|法式|蜜桃|光晕/.test(s)) return 'peach'
  return 'obsidian'
}

export function shapeFromNailLabel(shapeLabel = '') {
  const s = String(shapeLabel || '')
  if (/杏仁/.test(s)) return 'almond'
  if (/芭蕾|梯/.test(s)) return 'ballet'
  if (/短方|方圆/.test(s)) return 'squircle'
  if (/椭圆/.test(s)) return 'droplet'
  return 'orb'
}

// 3 Interactive 3D Orbiting Haute Nail-Art Craft Charms (Press-On Nail Tip / Nail Polish Bottle / 3D Pearl Bow Gem)
const CRAFT_ORBS = [
  {
    id: 'orb-jade',
    charm: 'nail_tip',
    finish: 'jade',
    shape: 'almond',
    label: '法式杏仁甲片',
    phaseOffset: 0,
    tilt: -0.34,
    radiusMul: 1.48,
    ryRatio: 0.42,
    size: 0.205,
    top: '#60CC88',
    mid: '#206E3E',
    bot: '#0D2F1B',
    streak: 'rgba(225, 255, 236, 0.88)'
  },
  {
    id: 'orb-pearl',
    charm: 'pearl_bow',
    finish: 'porcelain',
    shape: 'orb',
    label: '珍珠蝴蝶结甲饰',
    phaseOffset: TAU / 3,
    tilt: 0.28,
    radiusMul: 1.56,
    ryRatio: 0.36,
    size: 0.205,
    top: '#FFFDF8',
    mid: '#E8DEC9',
    bot: '#A89472',
    streak: 'rgba(255, 255, 255, 0.94)'
  },
  {
    id: 'orb-rose',
    charm: 'polish_bottle',
    finish: 'peach',
    shape: 'droplet',
    label: '高定猫眼甲油瓶',
    phaseOffset: (TAU * 2) / 3,
    tilt: -0.14,
    radiusMul: 1.52,
    ryRatio: 0.46,
    size: 0.21,
    top: '#F5C4BC',
    mid: '#B57068',
    bot: '#5E3330',
    streak: 'rgba(255, 232, 228, 0.86)'
  }
]

// ---------- 5 Original Nail & Atelier Silhouettes ----------

function superellipseRadius(cosA, sinA, rx, ry, n) {
  const a = Math.pow(Math.abs(cosA) / rx, n)
  const b = Math.pow(Math.abs(sinA) / ry, n)
  return Math.pow(a + b, -1 / n)
}

function buildRing(radiusFn, n = RING_N) {
  const pts = []
  for (let i = 0; i < n; i++) {
    const theta = (i / n) * TAU
    const c = Math.cos(theta)
    const s = Math.sin(theta)
    const r = radiusFn(theta, c, s)
    pts.push([c * r, s * r])
  }
  return pts
}

export const LUMI_SHAPES = {
  orb: {
    id: 'orb',
    label: '暖玉灵珠',
    eyeY: -0.02,
    eyeGap: 0.26,
    eyeScale: 1.0,
    ring: buildRing((t) => 1.0 + 0.028 * Math.cos(2 * t - 0.5) + 0.016 * Math.sin(3 * t + 0.4))
  },
  almond: {
    id: 'almond',
    label: '杏仁甲',
    eyeY: 0.08,
    eyeGap: 0.23,
    eyeScale: 0.94,
    ring: buildRing((t, c, s) => {
      const topTaper = s < 0 ? 1 - 0.24 * Math.pow(-s, 1.35) : 1 + 0.04 * Math.pow(s, 1.2)
      const rx = 0.84 * topTaper
      const ry = s < 0 ? 1.15 : 0.96
      return superellipseRadius(c, s, rx, ry, 2.25)
    })
  },
  ballet: {
    id: 'ballet',
    label: '芭蕾甲',
    eyeY: 0.06,
    eyeGap: 0.23,
    eyeScale: 0.94,
    ring: buildRing((t, c, s) => {
      const taper = s < 0 ? 1 - 0.16 * (-s) : 1 + 0.03 * s
      const rx = 0.85 * taper
      const ry = 1.08
      return superellipseRadius(c, s, rx, ry, 3.3)
    })
  },
  droplet: {
    id: 'droplet',
    label: '玉露珠',
    eyeY: 0.10,
    eyeGap: 0.24,
    eyeScale: 0.96,
    ring: buildRing((t, c, s) => {
      const topPinch = s < 0 ? 1 - 0.18 * Math.pow(-s, 1.8) : 1 + 0.06 * s
      const rx = 0.90 * topPinch
      const ry = s < 0 ? 1.12 : 0.98
      return superellipseRadius(c, s, rx, ry, 2.08)
    })
  },
  squircle: {
    id: 'squircle',
    label: '短方圆',
    eyeY: 0.0,
    eyeGap: 0.26,
    eyeScale: 1.0,
    ring: buildRing((t, c, s) => superellipseRadius(c, s, 0.95, 0.98, 3.6))
  }
}

export const LUMI_SHAPE_ORDER = ['orb', 'almond', 'ballet', 'droplet', 'squircle']
export const LUMI_FINISH_ORDER = ['obsidian', 'jade', 'porcelain', 'chrome', 'peach']

// ---------- Parametric 32-pt Eye Polygons ----------

function makeCapsuleEye(rx, ry, tilt = 0, topCut = 0, botCut = 0, arch = 0) {
  const pts = []
  const ct = Math.cos(tilt)
  const st = Math.sin(tilt)
  for (let i = 0; i < EYE_N; i++) {
    const a = (i / EYE_N) * TAU
    let x = Math.cos(a) * rx
    let y = Math.sin(a) * ry
    if (topCut > 0 && y < -ry * (1 - topCut)) y = -ry * (1 - topCut)
    if (botCut > 0 && y > ry * (1 - botCut)) y = ry * (1 - botCut)
    if (arch !== 0) {
      const nx = x / Math.max(rx, 0.001)
      y += arch * (nx * nx - 0.55)
    }
    pts.push([x * ct - y * st, x * st + y * ct])
  }
  return pts
}

function makeStarEye(rOuter, rInner) {
  const pts = []
  for (let i = 0; i < EYE_N; i++) {
    const a = (i / EYE_N) * TAU
    const k = Math.pow(Math.abs(Math.cos(2 * a)), 0.75)
    const r = lerp(rInner, rOuter, k)
    pts.push([Math.cos(a) * r, Math.sin(a) * r])
  }
  return pts
}

const EYE_BANK = {
  idle: [makeCapsuleEye(0.112, 0.215, 0), makeCapsuleEye(0.112, 0.215, 0)],
  curious: [makeCapsuleEye(0.142, 0.225, -0.06), makeCapsuleEye(0.122, 0.195, 0.08)],
  happy: [makeCapsuleEye(0.165, 0.068, -0.05, 0, 0, 0.125), makeCapsuleEye(0.165, 0.068, 0.05, 0, 0, 0.125)],
  playful: [makeCapsuleEye(0.132, 0.215, -0.04), makeCapsuleEye(0.160, 0.065, 0.06, 0, 0, 0.12)],
  thinking: [makeCapsuleEye(0.128, 0.155, 0.12, 0.18, 0), makeCapsuleEye(0.128, 0.195, -0.08, 0, 0)],
  crafting: [makeCapsuleEye(0.132, 0.175, 0.08, 0.12, 0.06), makeCapsuleEye(0.132, 0.175, -0.08, 0.12, 0.06)],
  wide: [makeCapsuleEye(0.155, 0.235, 0), makeCapsuleEye(0.155, 0.235, 0)],
  sleepy: [makeCapsuleEye(0.150, 0.036, 0.04, 0, 0, -0.03), makeCapsuleEye(0.150, 0.036, -0.04, 0, 0, -0.03)],
  sparkle: [makeStarEye(0.195, 0.072), makeStarEye(0.195, 0.072)],
  confused: [makeCapsuleEye(0.125, 0.165, -0.22, 0.18, 0), makeCapsuleEye(0.125, 0.135, 0.22, 0.18, 0)]
}

const STATE_EYE_LIST = {
  waking: ['sleepy', 'wide', 'idle'],
  idle: ['idle', 'idle', 'curious'],
  curious: ['curious', 'wide', 'idle'],
  happy: ['happy', 'playful', 'idle'],
  playful: ['playful', 'happy', 'curious'],
  thinking: ['thinking', 'curious', 'crafting'],
  crafting: ['crafting', 'thinking', 'sparkle'],
  loading: ['curious', 'idle', 'crafting'],
  excited: ['sparkle', 'happy', 'wide'],
  celebrate: ['sparkle', 'happy'],
  error: ['confused', 'sleepy']
}

const ONBOARD_CYCLE = ['curious', 'happy', 'playful', 'excited', 'curious', 'happy']
const ONBOARD_STEP_MS = 1350

const SPRINGS = {
  spin: [5.5, 0.85],
  tx: [4.2, 0.90],
  ty: [4.8, 0.88],
  slingX: [8.5, 0.62],
  slingY: [8.5, 0.62],
  squash: [11.0, 0.72],
  blink: [26.0, 1.0],
  eyeScale: [9.5, 0.82],
  gazeX: [13.0, 0.95],
  gazeY: [13.0, 0.95],
  eyeMorph: [8.5, 0.96],
  shapeMorph: [9.5, 0.90],
  orbitBlend: [6.5, 0.95],
  press: [18.0, 0.72],
  spinTurn: [6.0, 0.94]
}

const HOP_SEGS = [
  { h: 0.24, d: 0.42 },
  { h: 0.12, d: 0.30 },
  { h: 0.05, d: 0.20 }
]
const HOP_TOTAL = HOP_SEGS.reduce((a, s) => a + s.d, 0)

function evalHop(hopAt, nowSec) {
  if (hopAt < 0) return { y: 0, done: true, squashKick: 0 }
  const t = nowSec - hopAt
  if (t >= HOP_TOTAL) return { y: 0, done: true, squashKick: 0 }
  let acc = 0
  for (let i = 0; i < HOP_SEGS.length; i++) {
    const seg = HOP_SEGS[i]
    if (t < acc + seg.d) {
      const u = (t - acc) / seg.d
      const y = -4 * seg.h * u * (1 - u)
      const squashKick = u < 0.14 ? -0.07 * (1 - u / 0.14) : u > 0.86 ? -0.06 * ((u - 0.86) / 0.14) : 0.04 * Math.sin(u * Math.PI)
      return { y, done: false, squashKick }
    }
    acc += seg.d
  }
  return { y: 0, done: true, squashKick: 0 }
}

function traceClosedSpline(ctx, pts, cx, cy, scaleX, scaleY) {
  const n = pts.length
  if (n < 3) return
  ctx.beginPath()
  ctx.moveTo(cx + pts[0][0] * scaleX, cy + pts[0][1] * scaleY)
  for (let i = 0; i < n; i++) {
    const p0 = pts[(i - 1 + n) % n]
    const p1 = pts[i]
    const p2 = pts[(i + 1) % n]
    const p3 = pts[(i + 2) % n]
    ctx.bezierCurveTo(
      cx + (p1[0] + (p2[0] - p0[0]) / 6) * scaleX,
      cy + (p1[1] + (p2[1] - p0[1]) / 6) * scaleY,
      cx + (p2[0] - (p3[0] - p1[0]) / 6) * scaleX,
      cy + (p2[1] - (p3[1] - p1[1]) / 6) * scaleY,
      cx + p2[0] * scaleX,
      cy + p2[1] * scaleY
    )
  }
  ctx.closePath()
}

function drawFourPointStar(ctx, x, y, r, rot, color, alpha) {
  if (alpha <= 0.01 || r <= 0.4) return
  ctx.save()
  ctx.globalAlpha = clamp(alpha, 0, 1)
  ctx.translate(x, y)
  ctx.rotate(rot)
  ctx.fillStyle = color
  ctx.beginPath()
  const inner = r * 0.28
  for (let i = 0; i < 8; i++) {
    const a = (i * Math.PI) / 4
    const rad = i % 2 === 0 ? r : inner
    if (i === 0) ctx.moveTo(Math.cos(a) * rad, Math.sin(a) * rad)
    else ctx.lineTo(Math.cos(a) * rad, Math.sin(a) * rad)
  }
  ctx.closePath()
  ctx.fill()
  ctx.restore()
}

// ---------- Core Engine Class ----------

export class LumiMascotEngine {
  constructor(canvas, ctx, opts = {}) {
    this.canvas = canvas
    this.ctx = ctx
    this.width = opts.width || 220
    this.height = opts.height || 220
    this.dpr = opts.dpr || 2
    this.mode = opts.mode || 'hold'
    this.state = opts.state || 'curious'
    this.shapeId = LUMI_SHAPES[opts.shape] ? opts.shape : 'orb'
    this.finishId = LUMI_FINISHES[opts.finish] ? opts.finish : 'obsidian'
    this.reduceMotion = !!opts.reduceMotion
    this.showPedestal = opts.showPedestal !== false
    this.showOrbit = opts.showOrbit !== false
    this.enableMagneticField = opts.enableMagneticField !== false
    this.enableCraftOrbs = opts.enableCraftOrbs !== false
    this.enableSling = opts.enableSling !== false
    this.autoMorphShapes = opts.autoMorphShapes === true
    this.autoMorphIntervalSec = opts.autoMorphIntervalSec || 2.8
    this.drawBackdrop = !!opts.drawBackdrop
    this.medallionRadius = opts.medallionRadius || 0
    this.bodyScale = opts.bodyScale || 0.255
    this.onInteract = typeof opts.onInteract === 'function' ? opts.onInteract : null
    this.onStateChange = typeof opts.onStateChange === 'function' ? opts.onStateChange : null

    // Springs
    this.spin = createSpring(0)
    this.tx = createSpring(0)
    this.ty = createSpring(0)
    this.slingX = createSpring(0)
    this.slingY = createSpring(0)
    this.squash = createSpring(1)
    this.blink = createSpring(1)
    this.eyeScale = createSpring(1)
    this.gazeX = createSpring(0)
    this.gazeY = createSpring(0)
    this.eyeMorph = createSpring(1)
    this.shapeMorph = createSpring(1)
    this.orbitBlend = createSpring(1)
    this.fxOpacity = createSpring(1)
    this.press = createSpring(1)
    this.spinTurn = null

    // Morph states
    this.prevRing = LUMI_SHAPES[this.shapeId].ring
    this.prevEyeY = LUMI_SHAPES[this.shapeId].eyeY
    this.prevEyeGap = LUMI_SHAPES[this.shapeId].eyeGap
    this.prevEyeScale = LUMI_SHAPES[this.shapeId].eyeScale
    this.eyeFromKey = 'idle'
    this.eyeToKey = 'idle'
    this.eyeFromPolys = EYE_BANK.idle
    this.eyeIdx = 0

    // Timers
    const now = this._nowSec()
    this.t0 = now
    this.lastSec = now
    this.stateAt = now
    this.moodN = 0
    this.nextAutoMorphAt = now + this.autoMorphIntervalSec
    this.eyeUntil = now + rand(1.8, 3.2)
    this.blinkUntil = now + rand(1.6, 4.8)
    this.gazeUntil = now + rand(0.8, 1.8)
    this.winkUntil = now + rand(4.0, 8.5)
    this.winkAt = -99
    this.winkEye = 0
    this.blinkQueue = []
    this.hopAt = -1
    this.orbitPhase = 0.4
    this.catEyePhase = 0
    this.wakingBursted = false
    this.interactCount = 0
    this.chargeLevel = 0 // 0..1 hold-to-ignite magnetic vortex

    // Full-canvas 60fps Dock Flight state (zero CSS transform on <canvas> for buttery WeChat MP smoothness!)
    this.dockFlight = null

    // Pointer / Grab-Sling tracking
    this.pointerActive = false
    this.pointerDownFlag = false
    this.grabbingMascot = false
    this.pointerLocal = { x: this.width * 0.5, y: this.height * 0.5 }
    this.pointerPrevLocal = { x: this.width * 0.5, y: this.height * 0.5 }
    this.pointerVel = { x: 0, y: 0 }
    this.pointerTarget = { x: 0, y: 0 }
    this.pointerSmooth = { x: 0, y: 0 }
    this.touchDownPos = null
    this.touchDownAt = 0

    // Cached 2D screen positions of the 3 orbiting craft spheres for hit-testing
    this._orbPositions = []

    // Particles, Magnetic Shimmer Dust Field & Shockwave Ripples
    this.particles = []
    this.ripples = []
    this.magneticDust = []
    this._initMagneticDust()

    this._rafId = null
    this._running = false
    this._destroyed = false

    this.setState(this.state, { resetEyes: true, silent: true })
  }

  _initMagneticDust() {
    this.magneticDust = []
    if (!this.enableMagneticField) return
    const count = Math.min(220, Math.max(90, Math.round(Math.min(this.width, this.height) * 0.72)))
    for (let i = 0; i < count; i++) {
      const band = (i % 5) / 5
      const angle = rand(0, TAU)
      const rNorm = 1.15 + band * 0.52 + rand(-0.08, 0.08)
      this.magneticDust.push({
        angle,
        rNorm,
        x: Math.cos(angle) * rNorm,
        y: Math.sin(angle) * rNorm * 0.56,
        vx: 0,
        vy: 0,
        speed: (0.28 + (1 - band) * 0.32) * (i % 7 === 0 ? -0.6 : 1),
        tilt: -0.44 + (band - 0.5) * 0.24,
        size: rand(0.9, 2.3),
        colorIdx: i % 5,
        twinklePhase: rand(0, TAU)
      })
    }
  }

  _nowSec() {
    if (typeof performance !== 'undefined' && typeof performance.now === 'function') {
      return performance.now() / 1000
    }
    return Date.now() / 1000
  }

  resize(width, height, dpr) {
    if (width > 0) this.width = width
    if (height > 0) this.height = height
    if (dpr > 0) this.dpr = dpr
  }

  start() {
    if (this._running || this._destroyed) return
    this._running = true
    this.lastSec = this._nowSec()
    const loop = () => {
      if (!this._running || this._destroyed) return
      const now = this._nowSec()
      const dt = Math.min(Math.max(now - this.lastSec, 0.001), 0.08)
      this.lastSec = now
      try {
        this._step(now, dt)
        if (!this._running || this._destroyed) return
        this._render(now)
      } catch (e) {
        this.stop()
        return
      }
      this._rafId = this._scheduleFrame(loop)
    }
    try {
      this._render(this.lastSec)
    } catch (e) {
      this.stop()
      return
    }
    this._rafId = this._scheduleFrame(loop)
  }

  clear() {
    if (!this.ctx) return
    this.ctx.save()
    this.ctx.setTransform(this.dpr, 0, 0, this.dpr, 0, 0)
    this.ctx.clearRect(0, 0, this.width, this.height)
    this.ctx.restore()
  }

  stop() {
    this._running = false
    if (this._rafId != null) {
      this._cancelFrame(this._rafId)
      this._rafId = null
    }
  }

  destroy() {
    this.stop()
    this._destroyed = true
    this.particles = []
    this.ripples = []
    this.magneticDust = []
  }

  _scheduleFrame(fn) {
    if (this.canvas && typeof this.canvas.requestAnimationFrame === 'function') {
      return this.canvas.requestAnimationFrame(fn)
    }
    if (typeof requestAnimationFrame === 'function') return requestAnimationFrame(fn)
    return setTimeout(fn, 16)
  }

  _cancelFrame(id) {
    if (this.canvas && typeof this.canvas.cancelAnimationFrame === 'function') {
      this.canvas.cancelAnimationFrame(id)
      return
    }
    if (typeof cancelAnimationFrame === 'function') {
      cancelAnimationFrame(id)
      return
    }
    clearTimeout(id)
  }

  // ---------- Public Controls ----------

  setCharge(level) {
    this.chargeLevel = clamp(Number(level) || 0, 0, 1)
    if (this.chargeLevel > 0.05) {
      this.eyeScale.t = 1 + this.chargeLevel * 0.16
    }
  }

  prepareDock() {
    // Smoothly melt away ambient FX (dust, craft orbs, shadow) & align orb + twin pill eyes for Tabbar handoff
    this.fxOpacity.t = 0
    this.orbitBlend.t = 0
    this.pointerActive = false
    this.pointerTarget = { x: 0, y: 0 }
    this.slingX.t = 0
    this.slingY.t = 0
    this.spinTurn = null
    this.hopAt = -1
    this.setShape('orb', { trick: false })
    this.setState('idle', { resetEyes: false, silent: true })
    this._morphEyes('idle')
    this.gazeX.t = 0
    this.gazeY.t = 0
  }

  startDockFlight(opts = {}) {
    if (this.dockFlight) return
    const now = this._nowSec()
    const baseR = this._baseRadius()
    this.prepareDock()
    this.dockFlight = {
      t0: now,
      duration: opts.duration || 0.74,
      handoffDur: 0.09,
      startX: this.width * 0.5,
      startY: this.height * 0.5,
      startR: baseR,
      targetX: opts.targetX != null ? opts.targetX : this.width * 0.5,
      targetY: opts.targetY != null ? opts.targetY : this.height - 56,
      targetR: opts.targetR != null ? opts.targetR : 24,
      landed: false,
      completed: false,
      curX: this.width * 0.5,
      curY: this.height * 0.5,
      curR: baseR,
      stretchY: 1,
      bgAlpha: 1,
      orbAlpha: 1,
      lastTrailAt: now,
      onLand: typeof opts.onLand === 'function' ? opts.onLand : null,
      onComplete: typeof opts.onComplete === 'function' ? opts.onComplete : null
    }
  }

  resetDock() {
    this.dockFlight = null
    this.fxOpacity.x = 1
    this.fxOpacity.t = 1
    this.fxOpacity.v = 0
    this.orbitBlend.x = 1
    this.orbitBlend.t = 1
    this.orbitBlend.v = 0
  }

  _baseRadius() {
    if (this.medallionRadius > 0) {
      return this.medallionRadius * 0.78
    }
    return Math.min(this.width, this.height) * this.bodyScale
  }

  setMode(mode) {
    this.mode = mode
    if (mode === 'onboarding') {
      this.moodN = 0
      this.setState('curious', { resetEyes: false })
    }
  }

  setState(name, opts = {}) {
    if (!STATE_EYE_LIST[name]) return
    const now = this._nowSec()
    this.state = name
    this.stateAt = now
    this.wakingBursted = false
    this.eyeIdx = 0
    const list = STATE_EYE_LIST[name]
    if (opts.resetEyes) {
      this.eyeFromKey = list[0]
      this.eyeToKey = list[0]
      this.eyeFromPolys = EYE_BANK[list[0]]
      this.eyeMorph.x = 1
      this.eyeMorph.t = 1
      this.eyeMorph.v = 0
    } else {
      this._morphEyes(list[0])
    }
    this.eyeUntil = now + rand(1.8, 3.2)
    this.orbitBlend.t = 1
    if (name === 'celebrate' && !this.reduceMotion) {
      this.hop()
      this.spinOnce(1)
      this.burst(22, 1.2)
      this.spawnRipple(this.width * 0.5, this.height * 0.5)
    } else if (name === 'excited' && !this.reduceMotion) {
      this.burst(12, 0.9)
    }
    if (!opts.silent && this.onStateChange) {
      this.onStateChange(this.snapshot())
    }
  }

  setAutoMorph(enabled, intervalSec) {
    this.autoMorphShapes = !!enabled
    if (intervalSec > 0.6) this.autoMorphIntervalSec = intervalSec
    this.nextAutoMorphAt = this._nowSec() + this.autoMorphIntervalSec
  }

  setShape(shapeId, opts = {}) {
    if (!LUMI_SHAPES[shapeId] || shapeId === this.shapeId) return
    const k = easeInOutCubic(clamp(this.shapeMorph.x, 0, 1))
    const cur = LUMI_SHAPES[this.shapeId]
    this.prevRing = this._lerpRing(this.prevRing, cur.ring, k)
    this.prevEyeY = lerp(this.prevEyeY, cur.eyeY, k)
    this.prevEyeGap = lerp(this.prevEyeGap, cur.eyeGap, k)
    this.prevEyeScale = lerp(this.prevEyeScale, cur.eyeScale, k)
    this.shapeId = shapeId
    this.shapeMorph.x = 0
    this.shapeMorph.v = 0
    this.shapeMorph.t = 1
    if (opts.manual !== false && !opts.auto) {
      // 手动选定甲型后短暂停留再恢复自动流变，避免打断欣赏
      this.nextAutoMorphAt = this._nowSec() + Math.max(this.autoMorphIntervalSec * 1.6, 4.2)
    }
    if (!this.reduceMotion && opts.trick !== false) {
      this.squash.v -= 1.6
      this.spinOnce(1)
      this.burst(14, 1.0)
      this.spawnRipple(this.width * 0.5, this.height * 0.5)
    } else if (!this.reduceMotion && opts.auto) {
      this.squash.v -= 0.55
      this.spawnRipple(this.width * 0.5, this.height * 0.5)
    }
    if (this.onStateChange) this.onStateChange(this.snapshot())
  }

  cycleShape() {
    const idx = LUMI_SHAPE_ORDER.indexOf(this.shapeId)
    const next = LUMI_SHAPE_ORDER[(idx + 1) % LUMI_SHAPE_ORDER.length]
    this.setShape(next)
    return next
  }

  setFinish(finishId) {
    if (!LUMI_FINISHES[finishId]) return
    this.finishId = finishId
    if (!this.reduceMotion) {
      this.squash.v += 1.3
      this.burst(12, 0.95)
      this.spawnRipple(this.width * 0.5, this.height * 0.5)
    }
    if (this.onStateChange) this.onStateChange(this.snapshot())
  }

  cycleFinish() {
    const idx = LUMI_FINISH_ORDER.indexOf(this.finishId)
    const next = LUMI_FINISH_ORDER[(idx + 1) % LUMI_FINISH_ORDER.length]
    this.setFinish(next)
    return next
  }

  hop() {
    if (this.reduceMotion) return
    this.hopAt = this._nowSec()
    this.squash.v -= 2.2
  }

  spinOnce(turns = 1, dir = randSign()) {
    if (this.reduceMotion) return
    const s = createSpring(0)
    s.t = turns * TAU * dir
    this.spinTurn = s
  }

  wink() {
    this.winkAt = this._nowSec()
    this.winkEye = Math.random() < 0.5 ? 0 : 1
  }

  spawnRipple(x, y, color = null) {
    if (this.reduceMotion || this.ripples.length > 8) return
    const pal = LUMI_FINISHES[this.finishId] || LUMI_FINISHES.obsidian
    this.ripples.push({
      x,
      y,
      r: 10,
      maxR: Math.min(this.width, this.height) * 0.52,
      life: 0,
      maxLife: 0.65,
      color: color || pal.orbitPrimary
    })
  }

  burst(count = 16, power = 1.0, originX = 0, originY = 0) {
    if (this.reduceMotion || this.particles.length > 96) return
    const pal = LUMI_FINISHES[this.finishId] || LUMI_FINISHES.obsidian
    const baseR = this._baseRadius()
    for (let i = 0; i < count; i++) {
      const angle = (i / count) * TAU + rand(-0.28, 0.28)
      const dist = baseR * rand(0.65, 1.08)
      const speed = baseR * rand(1.7, 3.4) * power
      const isStar = Math.random() < 0.62
      this.particles.push({
        x: originX + Math.cos(angle) * dist,
        y: originY + Math.sin(angle) * dist,
        vx: Math.cos(angle) * speed,
        vy: Math.sin(angle) * speed - baseR * rand(0.25, 0.7),
        r: isStar ? rand(4.2, 8.2) : rand(2.0, 4.4),
        rot: rand(0, TAU),
        vr: rand(-3.5, 3.5),
        life: 0,
        maxLife: rand(0.55, 1.05),
        star: isStar,
        color: pal.particles[(Math.random() * pal.particles.length) | 0]
      })
    }
  }

  // ---------- Deep Interactive Touch & Sling Physics ----------

  pointerDown(localX, localY) {
    const cx = this.width * 0.5
    const cy = this.height * 0.5
    const baseR = this._baseRadius()
    const nx = clamp((localX - cx) / (this.width * 0.5), -1, 1)
    const ny = clamp((localY - cy) / (this.height * 0.5), -1, 1)

    this.pointerActive = true
    this.pointerDownFlag = true
    this.pointerLocal = { x: localX, y: localY }
    this.pointerPrevLocal = { x: localX, y: localY }
    this.pointerVel = { x: 0, y: 0 }
    this.pointerTarget = { x: nx, y: ny }
    this.touchDownPos = { x: localX, y: localY }
    this.touchDownAt = this._nowSec()

    // 1. Check hit on any of the 3 orbiting 3D jewel craft spheres!
    if (this.enableCraftOrbs && this._orbPositions.length) {
      for (let i = 0; i < this._orbPositions.length; i++) {
        const hit = this._orbPositions[i]
        if (Math.hypot(localX - hit.x, localY - hit.y) <= hit.r + 16) {
          this._triggerCraftOrb(hit)
          return
        }
      }
    }

    // 2. Check if grabbing central LUMI mascot for sling/drag
    const mascotX = cx + (this.tx.x + this.slingX.x) * baseR
    const mascotY = cy + (this.ty.x + this.slingY.x) * baseR
    const distToMascot = Math.hypot(localX - mascotX, localY - mascotY)
    this.grabbingMascot = this.enableSling && distToMascot <= baseR * 1.35

    this.press.t = this.grabbingMascot ? 0.89 : 0.96
    this.squash.t = this.grabbingMascot ? 0.90 : 0.96
    this.eyeScale.t = 1.12
    this.spawnRipple(localX, localY)
  }

  pointerMove(localX, localY) {
    const cx = this.width * 0.5
    const cy = this.height * 0.5
    const baseR = this._baseRadius()
    const nx = clamp((localX - cx) / (this.width * 0.5), -1, 1)
    const ny = clamp((localY - cy) / (this.height * 0.5), -1, 1)

    this.pointerVel.x = clamp((localX - this.pointerLocal.x) * 0.45, -24, 24)
    this.pointerVel.y = clamp((localY - this.pointerLocal.y) * 0.45, -24, 24)
    this.pointerPrevLocal = { ...this.pointerLocal }
    this.pointerLocal = { x: localX, y: localY }
    this.pointerActive = true
    this.pointerTarget = { x: nx, y: ny }

    // Elastic rubberband grab when dragging the mascot!
    if (this.grabbingMascot && this.pointerDownFlag) {
      const pullX = clamp((localX - cx) / baseR, -1.15, 1.15) * 0.72
      const pullY = clamp((localY - cy) / baseR, -1.15, 1.15) * 0.72
      this.slingX.t = pullX
      this.slingY.t = pullY
      this.spin.t = clamp(pullX * 18, -22, 22)
    }
  }

  pointerUp(localX, localY) {
    const now = this._nowSec()
    const elapsed = now - this.touchDownAt
    const wasGrabbing = this.grabbingMascot
    this.pointerDownFlag = false
    this.grabbingMascot = false
    this.press.t = 1.0
    this.squash.t = 1.0

    let dist = 0
    if (this.touchDownPos && localX != null && localY != null) {
      dist = Math.hypot(localX - this.touchDownPos.x, localY - this.touchDownPos.y)
    }
    const isTap = dist < 20 && elapsed < 0.42

    if (wasGrabbing && !isTap) {
      // Sling release! Launch with residual velocity & bounce back elastically!
      const speed = Math.hypot(this.pointerVel.x, this.pointerVel.y)
      this.slingX.v += clamp(this.pointerVel.x * 0.38, -8, 8)
      this.slingY.v += clamp(this.pointerVel.y * 0.38, -8, 8)
      this.slingX.t = 0
      this.slingY.t = 0
      if (speed > 4) {
        this.spinOnce(1, this.pointerVel.x >= 0 ? 1 : -1)
        this._morphEyes('excited')
        this.burst(18, 1.15)
        this.spawnRipple(this.width * 0.5, this.height * 0.5)
        this._emitInteract('sling', '弹性抛掷回弹 ✦')
      }
    } else {
      this.slingX.t = 0
      this.slingY.t = 0
    }

    this.pointerActive = false
    this.pointerTarget = { x: 0, y: 0 }
    this.touchDownPos = null

    if (isTap) {
      this.poke()
    }
  }

  pointerLeave() {
    this.pointerActive = false
    this.pointerDownFlag = false
    this.grabbingMascot = false
    this.pointerTarget = { x: 0, y: 0 }
    this.slingX.t = 0
    this.slingY.t = 0
    this.press.t = 1.0
  }

  _triggerCraftOrb(hit) {
    this.spawnRipple(hit.x, hit.y, hit.orb.top)
    this.setFinish(hit.orb.finish)
    if (hit.orb.shape && hit.orb.shape !== this.shapeId) {
      this.setShape(hit.orb.shape, { trick: true })
    } else {
      this.spinOnce(1)
      this.hop()
    }
    this._morphEyes('sparkle')
    this.burst(20, 1.15, hit.x - this.width * 0.5, hit.y - this.height * 0.5)
    this._emitInteract('orb', `已切换「${hit.orb.label}」工艺晶球`)
  }

  _emitInteract(kind, message) {
    this.interactCount += 1
    if (this.onInteract) {
      this.onInteract({
        kind,
        message,
        count: this.interactCount,
        shape: this.shapeId,
        shapeLabel: LUMI_SHAPES[this.shapeId].label,
        finish: this.finishId,
        finishLabel: LUMI_FINISHES[this.finishId].label
      })
    }
  }

  poke() {
    const trick = (this.interactCount + 1) % 4
    let msg = '猫眼磁粉流沙已唤醒 ✦'
    if (trick === 1) {
      this.hop()
      this._morphEyes('happy')
      this.burst(16, 1.0)
      msg = '小露米弹跳响应 · 拖拽可抛掷把玩'
    } else if (trick === 2) {
      this.spinOnce(1)
      this._morphEyes('playful')
      this.wink()
      this.burst(18, 1.05)
      msg = '戳一下周围工艺晶球，瞬切猫眼釉色'
    } else if (trick === 3) {
      this.hop()
      this.spinOnce(1)
      this._morphEyes('sparkle')
      this.burst(22, 1.18)
      msg = '滑动屏幕，指尖即猫眼磁铁 ✦'
    } else {
      const next = this.cycleShape()
      this._morphEyes('happy')
      msg = `已切换「${LUMI_SHAPES[next].label}」高定轮廓`
    }
    this.spawnRipple(this.width * 0.5, this.height * 0.5)
    this._emitInteract('poke', msg)
  }

  snapshot() {
    return {
      state: this.state,
      mode: this.mode,
      shape: this.shapeId,
      shapeLabel: LUMI_SHAPES[this.shapeId].label,
      finish: this.finishId,
      finishLabel: LUMI_FINISHES[this.finishId].label,
      spin: this.spin.x,
      squash: this.squash.x,
      pointerX: this.pointerSmooth.x,
      pointerY: this.pointerSmooth.y
    }
  }

  // ---------- Internal Simulation ----------

  _morphEyes(key) {
    if (!EYE_BANK[key]) return
    if (key === this.eyeToKey && this.eyeMorph.t === 1) return
    const t = clamp(this.eyeMorph.x, 0, 1)
    this.eyeFromPolys = this._currentEyePolys(t)
    this.eyeFromKey = this.eyeToKey
    this.eyeToKey = key
    this.eyeMorph.x = 0
    this.eyeMorph.v = 0
    this.eyeMorph.t = 1
  }

  _currentEyePolys(t) {
    const from = this.eyeFromPolys || EYE_BANK.idle
    const to = EYE_BANK[this.eyeToKey] || EYE_BANK.idle
    const out = [[], []]
    for (let e = 0; e < 2; e++) {
      for (let i = 0; i < EYE_N; i++) {
        out[e].push([lerp(from[e][i][0], to[e][i][0], t), lerp(from[e][i][1], to[e][i][1], t)])
      }
    }
    return out
  }

  _lerpRing(a, b, t) {
    const out = new Array(a.length)
    for (let i = 0; i < a.length; i++) {
      out[i] = [lerp(a[i][0], b[i][0], t), lerp(a[i][1], b[i][1], t)]
    }
    return out
  }

  _queueBlink(now) {
    this.blinkQueue.push(
      { at: now, v: 0.06 },
      { at: now + 0.065, v: 0.06 },
      { at: now + 0.145, v: 1.08 },
      { at: now + 0.27, v: 1.0 }
    )
    if (Math.random() < 0.16) {
      this.blinkQueue.push({ at: now + 0.34, v: 0.06 }, { at: now + 0.45, v: 1.0 })
    }
  }

  _computePose(mt, dtState) {
    let spin = 0, tx = 0, ty = 0, squash = 1, lid = 1, eyeBoost = 1
    switch (this.state) {
      case 'waking': {
        if (dtState < 0.36) { lid = 0.08; ty = 0.06; squash = 0.96 }
        else if (dtState < 0.92) {
          lid = 1.04; eyeBoost = 1.14; ty = -0.06; squash = 1.05
          if (this.eyeToKey !== 'wide') this._morphEyes('wide')
          if (!this.wakingBursted) {
            this.wakingBursted = true
            this.burst(18, 1.05)
            this.spawnRipple(this.width * 0.5, this.height * 0.5)
          }
        } else {
          const et = clamp((dtState - 0.92) / 0.65, 0, 1)
          if (this.eyeToKey !== 'happy') this._morphEyes('happy')
          spin = Math.sin(et * Math.PI * 2) * 7 * (1 - et)
          ty = Math.sin(mt * 1.8) * 0.025
          squash = 1 + Math.sin(mt * 1.8) * 0.015
        }
        break
      }
      case 'curious':
        spin = 8 + Math.sin(mt * 1.1) * 5; tx = Math.sin(mt * 0.8) * 0.05; ty = -0.02 + Math.sin(mt * 1.5) * 0.022; squash = 1.01; eyeBoost = 1.07; break
      case 'happy':
        spin = Math.sin(mt * 1.4) * 4.5; tx = Math.sin(mt * 1.3) * 0.03; ty = -Math.abs(Math.sin(mt * 2.8)) * 0.055; squash = 1 + Math.sin(mt * 2.8) * 0.028; eyeBoost = 1.06; break
      case 'playful':
        spin = Math.sin(mt * 1.8) * 9; tx = Math.sin(mt * 1.4) * 0.045; ty = -Math.abs(Math.sin(mt * 2.4)) * 0.04; squash = 1 + Math.sin(mt * 2.4) * 0.022; eyeBoost = 1.06; break
      case 'thinking':
        spin = -7 + Math.sin(mt * 0.7) * 4; tx = Math.sin(mt * 0.5) * 0.045; ty = Math.sin(mt * 1.1) * 0.028; squash = 1 + Math.sin(mt * 1.1) * 0.012; break
      case 'crafting':
        spin = 4 + Math.sin(mt * 3.4) * 3.5; tx = Math.sin(mt * 1.2) * 0.03; ty = -0.015 + Math.sin(mt * 2.2) * 0.03; squash = 1 + Math.sin(mt * 3.4) * 0.02; eyeBoost = 1.04; break
      case 'loading':
        spin = Math.sin(mt * 1.2) * 5; tx = Math.sin(mt * 0.9) * 0.03; ty = Math.sin(mt * 1.9) * 0.035; squash = 1 + Math.sin(mt * 1.9) * 0.018; break
      case 'excited':
      case 'celebrate': {
        const phase = (mt * 2.4) % 1
        ty = -Math.sin(phase * Math.PI) * 0.09
        squash = phase < 0.14 ? 0.92 : phase < 0.35 ? 1.06 : 1.0
        spin = Math.sin(mt * 3.2) * 7; eyeBoost = 1.10; break
      }
      case 'error':
        spin = Math.sin(mt * 4.2) * 5 * Math.exp(-dtState * 0.7); ty = 0.04 + Math.sin(mt * 0.9) * 0.012; squash = 0.97; lid = 0.82; break
      default:
        spin = Math.sin(mt * 0.7) * 1.8; tx = Math.sin(mt * 0.4) * 0.015; ty = Math.sin(mt * 1.2) * 0.02; squash = 1 + Math.sin(mt * 1.2) * 0.01; break
    }
    return { spin, tx, ty, squash, lid, eyeBoost }
  }

  _step(now, dt) {
    if (this.mode === 'onboarding' && now - this.stateAt >= ONBOARD_STEP_MS / 1000) {
      this.moodN += 1
      const nextState = this.moodN % 2 === 0 ? 'idle' : ONBOARD_CYCLE[((this.moodN - 1) / 2) % ONBOARD_CYCLE.length]
      this.setState(nextState)
    }

    // 实时穿戴甲轮廓自动流变形变（飞落收尾或拖拽把玩时自动暂停）
    if (this.autoMorphShapes && !this.dockFlight && !this.grabbingMascot && !this.reduceMotion && now >= this.nextAutoMorphAt) {
      const idx = LUMI_SHAPE_ORDER.indexOf(this.shapeId)
      const nextShape = LUMI_SHAPE_ORDER[(idx + 1) % LUMI_SHAPE_ORDER.length]
      this.nextAutoMorphAt = now + this.autoMorphIntervalSec
      this.setShape(nextShape, { trick: false, auto: true })
    }

    const mt = now - this.t0
    const dtState = now - this.stateAt
    const pose = this._computePose(mt, dtState)

    const pz = frameLerp(0.18, dt)
    this.pointerSmooth.x += (this.pointerTarget.x - this.pointerSmooth.x) * pz
    this.pointerSmooth.y += (this.pointerTarget.y - this.pointerSmooth.y) * pz

    const hop = evalHop(this.hopAt, now)
    if (hop.done) this.hopAt = -1

    this.spin.t = this.reduceMotion ? 0 : pose.spin + this.pointerSmooth.x * 9 + this.slingX.x * 16
    this.tx.t = this.reduceMotion ? 0 : pose.tx + this.pointerSmooth.x * 0.08
    this.ty.t = this.reduceMotion ? 0 : pose.ty + this.pointerSmooth.y * 0.06 + hop.y
    const slingStretch = Math.min(0.12, Math.hypot(this.slingX.v, this.slingY.v) * 0.025)
    this.squash.t = this.reduceMotion ? 1 : clamp(pose.squash + hop.squashKick + slingStretch - this.chargeLevel * 0.08, 0.82, 1.16)
    this.eyeScale.t = this.reduceMotion ? 1 : pose.eyeBoost + this.chargeLevel * 0.14

    if (this.state !== 'waking' && now >= this.eyeUntil) {
      const list = STATE_EYE_LIST[this.state] || STATE_EYE_LIST.idle
      this.eyeIdx = (this.eyeIdx + 1) % list.length
      this._morphEyes(list[this.eyeIdx])
      this.eyeUntil = now + rand(1.9, 3.6)
    }

    if (this.state !== 'waking' && now >= this.blinkUntil && !this.reduceMotion) {
      this._queueBlink(now)
      this.blinkUntil = now + rand(2.6, 5.8)
    }
    let blinkKey = null
    while (this.blinkQueue.length && now >= this.blinkQueue[0].at) {
      blinkKey = this.blinkQueue.shift().v
    }
    this.blink.t = blinkKey != null ? blinkKey : (this.blinkQueue.length ? this.blink.t : pose.lid)

    if (now >= this.gazeUntil) {
      this.gazeX.t = this.state === 'thinking' ? randSign() * rand(0.05, 0.11) : rand(-0.06, 0.06)
      this.gazeY.t = this.state === 'thinking' ? -rand(0.03, 0.08) : rand(-0.04, 0.04)
      this.gazeUntil = now + rand(0.9, 2.4)
    }

    if ((this.state === 'playful' || this.state === 'happy') && now >= this.winkUntil && !this.reduceMotion) {
      this.wink()
      this.winkUntil = now + rand(4.5, 9.0)
    }

    const orbitBoost = 1 + this.chargeLevel * 3.2
    if (!this.reduceMotion) {
      this.orbitPhase += (this.state === 'crafting' ? 1.55 : 0.95) * orbitBoost * dt
      this.catEyePhase += (1.35 + this.chargeLevel * 2.5) * dt
    }

    // 120Hz sub-stepped spring integration
    const nSteps = Math.max(1, Math.ceil(dt / SUB_DT))
    const step = dt / nSteps
    for (let i = 0; i < nSteps; i++) {
      stepSpring(this.spin, SPRINGS.spin[0], SPRINGS.spin[1], step)
      stepSpring(this.tx, SPRINGS.tx[0], SPRINGS.tx[1], step)
      stepSpring(this.ty, SPRINGS.ty[0], SPRINGS.ty[1], step)
      stepSpring(this.slingX, SPRINGS.slingX[0], SPRINGS.slingX[1], step)
      stepSpring(this.slingY, SPRINGS.slingY[0], SPRINGS.slingY[1], step)
      stepSpring(this.squash, SPRINGS.squash[0], SPRINGS.squash[1], step)
      stepSpring(this.blink, SPRINGS.blink[0], SPRINGS.blink[1], step)
      stepSpring(this.eyeScale, SPRINGS.eyeScale[0], SPRINGS.eyeScale[1], step)
      stepSpring(this.gazeX, SPRINGS.gazeX[0], SPRINGS.gazeX[1], step)
      stepSpring(this.gazeY, SPRINGS.gazeY[0], SPRINGS.gazeY[1], step)
      stepSpring(this.eyeMorph, SPRINGS.eyeMorph[0], SPRINGS.eyeMorph[1], step)
      stepSpring(this.shapeMorph, SPRINGS.shapeMorph[0], SPRINGS.shapeMorph[1], step)
      stepSpring(this.orbitBlend, SPRINGS.orbitBlend[0], SPRINGS.orbitBlend[1], step)
      stepSpring(this.fxOpacity, 14.0, 1.0, step)
      stepSpring(this.press, SPRINGS.press[0], SPRINGS.press[1], step)
      if (this.spinTurn) stepSpring(this.spinTurn, SPRINGS.spinTurn[0], SPRINGS.spinTurn[1], step)
    }
    if (this.spinTurn && Math.abs(this.spinTurn.t - this.spinTurn.x) < 0.01 && Math.abs(this.spinTurn.v) < 0.02) {
      this.spinTurn = null
    }

    // Step Magnetic Cat-Eye Shimmer Dust Field (finger/pointer acts as a real magnet!)
    if (this.enableMagneticField && !this.reduceMotion) {
      const baseR = this._baseRadius()
      const magX = (this.pointerLocal.x - this.width * 0.5) / baseR
      const magY = (this.pointerLocal.y - this.height * 0.5) / baseR
      const vortexTight = 1 - this.chargeLevel * 0.52

      for (let i = 0; i < this.magneticDust.length; i++) {
        const d = this.magneticDust[i]
        d.angle += d.speed * orbitBoost * dt
        const ct = Math.cos(d.tilt)
        const st = Math.sin(d.tilt)
        const ox = Math.cos(d.angle) * d.rNorm * vortexTight
        const oy = Math.sin(d.angle) * d.rNorm * 0.56 * vortexTight
        let targetX = ox * ct - oy * st + this.slingX.x * 0.45
        let targetY = ox * st + oy * ct + this.slingY.x * 0.45

        // Magnetic attraction + tangent swirl toward active finger/pointer!
        if (this.pointerActive) {
          const dx = magX - d.x
          const dy = magY - d.y
          const dist = Math.hypot(dx, dy) + 0.08
          if (dist < 2.2) {
            const pull = (1 - dist / 2.2) * (this.pointerDownFlag ? 0.95 : 0.58)
            // Pull toward finger + swirl tangentially for silky cat-eye ribbon feel
            targetX += dx * pull - dy * pull * 0.42
            targetY += dy * pull + dx * pull * 0.42
          }
        }

        const kSpring = 11
        const damp = 0.84
        d.vx = (d.vx + (targetX - d.x) * kSpring * dt) * Math.pow(damp, dt * 60)
        d.vy = (d.vy + (targetY - d.y) * kSpring * dt) * Math.pow(damp, dt * 60)
        d.x += d.vx * dt
        d.y += d.vy * dt
      }
    }

    // Step Full-Canvas 60fps Dock Flight (anticipation lift -> silky curved descent -> elastic touchdown -> handoff)
    if (this.dockFlight) {
      const df = this.dockFlight
      const elapsed = now - df.t0
      const u = clamp(elapsed / df.duration, 0, 1)

      // Smoothly dissolve warm porcelain backdrop & medallion early so real Home page reveals cleanly
      df.bgAlpha = clamp(1 - easeInOutCubic(clamp(u / 0.46, 0, 1)), 0, 1)

      if (u < 0.16) {
        // Phase 1: Subtle anticipation lift (-10px) + prepare orb
        const a = easeInOutCubic(u / 0.16)
        df.curX = df.startX
        df.curY = df.startY - 10 * Math.sin(a * Math.PI * 0.5)
        df.curR = lerp(df.startR, df.startR * 1.025, a)
        df.stretchY = lerp(1, 0.97, a)
      } else {
        // Phase 2: Continuous silky quintic deceleration straight to exact target (zero post-landing wobble!)
        const f = clamp((u - 0.16) / 0.84, 0, 1)
        const posEase = f < 0.42
          ? 0.5 * Math.pow(f / 0.42, 2.2)
          : 1 - 0.5 * Math.pow((1 - f) / 0.58, 3.2)
        const scaleEase = 1 - Math.pow(1 - f, 2.8)
        const liftY = df.startY - 10
        df.curX = lerp(df.startX, df.targetX, posEase)
        df.curY = lerp(liftY, df.targetY, posEase)
        df.curR = lerp(df.startR * 1.025, df.targetR, scaleEase)

        // Aerodynamic stretch peaks mid-flight and cleanly returns to 1.00 before touchdown
        const bell = Math.sin(f * Math.PI)
        df.stretchY = 1 + 0.09 * bell * bell

        // Spawn delicate golden-pearl comet stardust trail along descent (stops cleanly before landing)
        if (!this.reduceMotion && f < 0.84 && now - df.lastTrailAt > 0.032 && this.particles.length < 72) {
          df.lastTrailAt = now
          const pal = LUMI_FINISHES[this.finishId] || LUMI_FINISHES.obsidian
          for (let k = 0; k < 2; k++) {
            this.particles.push({
              x: (df.curX - this.width * 0.5) + rand(-df.curR * 0.42, df.curR * 0.42),
              y: (df.curY - this.height * 0.5) - df.curR * 0.32 + rand(-5, 5),
              vx: rand(-18, 18),
              vy: rand(-48, -14),
              r: k === 0 ? rand(3.2, 5.4) : rand(1.5, 2.8),
              rot: rand(0, TAU),
              vr: rand(-3, 3),
              life: 0,
              maxLife: rand(0.24, 0.42),
              star: k === 0,
              color: pal.particles[(Math.random() * pal.particles.length) | 0]
            })
          }
        }
      }

      // Single-authority handoff right at exact arrival (u >= 0.985)
      if (u >= 0.985 && !df.landed) {
        df.landed = true
        df.curX = df.targetX
        df.curY = df.targetY
        df.curR = df.targetR
        df.stretchY = 1
        if (df.onLand) df.onLand()
      }

      if (elapsed >= df.duration) {
        const ho = clamp((elapsed - df.duration) / df.handoffDur, 0, 1)
        df.orbAlpha = 1 - ho
        if (ho >= 1 && !df.completed) {
          df.completed = true
          this.clear()
          if (df.onComplete) df.onComplete()
        }
      }
    }

    // Step Shockwave Ripples
    for (let i = this.ripples.length - 1; i >= 0; i--) {
      const rp = this.ripples[i]
      rp.life += dt
      if (rp.life >= rp.maxLife) {
        this.ripples.splice(i, 1)
        continue
      }
      const p = rp.life / rp.maxLife
      rp.r = lerp(12, rp.maxR, 1 - Math.pow(1 - p, 3))
    }

    // Step Burst Particles
    for (let i = this.particles.length - 1; i >= 0; i--) {
      const p = this.particles[i]
      p.life += dt
      if (p.life >= p.maxLife) {
        this.particles.splice(i, 1)
        continue
      }
      const drag = Math.pow(0.18, dt)
      p.vx *= drag
      p.vy = p.vy * drag + 110 * dt
      p.x += p.vx * dt
      p.y += p.vy * dt
      p.rot += p.vr * dt
    }
  }

  // ---------- Canvas 2D Render Pipeline ----------

  _render(now) {
    const ctx = this.ctx
    if (!ctx) return
    const W = this.width
    const H = this.height
    const pal = LUMI_FINISHES[this.finishId] || LUMI_FINISHES.obsidian
    const shape = LUMI_SHAPES[this.shapeId] || LUMI_SHAPES.orb

    ctx.save()
    ctx.setTransform(this.dpr, 0, 0, this.dpr, 0, 0)
    ctx.clearRect(0, 0, W, H)

    const df = this.dockFlight
    const bgAlpha = df ? df.bgAlpha : 1
    const orbAlpha = df ? df.orbAlpha : 1

    // 0. Optional Full-Canvas Warm Porcelain Backdrop + Halo + Medallion (zero CSS/Canvas desync on WeChat MP!)
    if (this.drawBackdrop && bgAlpha > 0.008) {
      const mcx = W * 0.5
      const mcy = H * 0.5
      const medR = this.medallionRadius || Math.min(W, H) * 0.255

      ctx.save()
      ctx.globalAlpha = bgAlpha
      const bgGrad = ctx.createRadialGradient(mcx, mcy, 8, mcx, mcy, Math.max(W, H) * 0.72)
      bgGrad.addColorStop(0, '#FDFCF8')
      bgGrad.addColorStop(0.56, '#F7F5EE')
      bgGrad.addColorStop(1, '#ECE6D9')
      ctx.fillStyle = bgGrad
      ctx.fillRect(0, 0, W, H)

      // Subtle breathing antique-gold outer halo
      const haloScale = (1 + 0.03 * Math.sin(now * 1.75)) * (0.76 + 0.24 * bgAlpha)
      ctx.strokeStyle = 'rgba(179, 142, 82, 0.22)'
      ctx.lineWidth = 1
      ctx.beginPath()
      ctx.arc(mcx, mcy, medR * 1.26 * haloScale, 0, TAU)
      ctx.stroke()

      // Soft ambient drop shadow via cheap radial gradient (avoids Android Skia shadowBlur=32 frame stalls!)
      const diskR = Math.max(4, medR * (0.74 + 0.26 * bgAlpha))
      const shGrad = ctx.createRadialGradient(mcx, mcy + 12, diskR * 0.55, mcx, mcy + 12, diskR * 1.24)
      shGrad.addColorStop(0, 'rgba(23, 21, 19, 0.10)')
      shGrad.addColorStop(1, 'rgba(23, 21, 19, 0)')
      ctx.fillStyle = shGrad
      ctx.beginPath()
      ctx.arc(mcx, mcy + 12, diskR * 1.24, 0, TAU)
      ctx.fill()

      // Luminous warm-porcelain medallion disk
      const diskGrad = ctx.createRadialGradient(mcx - diskR * 0.28, mcy - diskR * 0.36, 4, mcx, mcy, diskR)
      diskGrad.addColorStop(0, 'rgba(255, 255, 255, 0.96)')
      diskGrad.addColorStop(0.62, 'rgba(244, 240, 230, 0.90)')
      diskGrad.addColorStop(1, 'rgba(231, 223, 206, 0.88)')
      ctx.fillStyle = diskGrad
      ctx.beginPath()
      ctx.arc(mcx, mcy, diskR, 0, TAU)
      ctx.fill()
      ctx.restore()
    }

    const cx = df ? df.curX : W * 0.5
    const cy = df ? df.curY : H * 0.5
    const baseR = df ? df.curR : this._baseRadius()

    const morphK = easeInOutCubic(clamp(this.shapeMorph.x, 0, 1))
    let ring = morphK < 0.999 ? this._lerpRing(this.prevRing, shape.ring, morphK) : shape.ring
    if (!df && !this.reduceMotion && this.autoMorphShapes) {
      // 轻柔液态甲胶边缘呼吸微澜，让穿戴甲轮廓在形变间隙也呈现活态柔润感
      ring = ring.map((pt, idx) => {
        const a = (idx / ring.length) * TAU
        const wave = 1 + 0.018 * Math.sin(a * 3 + now * 2.1) + 0.011 * Math.cos(a * 2 - now * 1.45)
        return [pt[0] * wave, pt[1] * wave]
      })
    }
    const eyeYOff = lerp(this.prevEyeY, shape.eyeY, morphK)
    const eyeGap = lerp(this.prevEyeGap, shape.eyeGap, morphK)
    const shapeEyeSc = lerp(this.prevEyeScale, shape.eyeScale, morphK)

    const dx = df ? 0 : (this.tx.x + this.slingX.x) * baseR
    const dy = df ? 0 : (this.ty.x + this.slingY.x) * baseR
    const sy = df ? df.stretchY : clamp(this.squash.x * this.press.x, 0.78, 1.18)
    const sx = df ? (1 / Math.sqrt(sy)) : clamp((1 / Math.sqrt(sy)) * this.press.x, 0.82, 1.18)
    const yaw = df ? 0 : (this.spinTurn ? this.spinTurn.x : 0)
    const yawCos = Math.cos(yaw)
    const rotRad = df ? 0 : (this.spin.x * Math.PI) / 180
    const fxAlpha = clamp(this.fxOpacity.x, 0, 1)
    const orbitAmt = clamp(this.orbitBlend.x, 0, 1) * fxAlpha

    // 1. Expanding Shockwave Ripples
    for (let i = 0; i < this.ripples.length; i++) {
      const rp = this.ripples[i]
      const alpha = (1 - rp.life / rp.maxLife) * 0.45 * fxAlpha
      ctx.save()
      ctx.strokeStyle = rp.color
      ctx.globalAlpha = clamp(alpha, 0, 1)
      ctx.lineWidth = 1.4
      ctx.beginPath()
      ctx.arc(rp.x, rp.y, rp.r, 0, TAU)
      ctx.stroke()
      ctx.restore()
    }

    // 2. Soft Warm-Porcelain Ground Shadow
    if (this.showPedestal && fxAlpha > 0.02) {
      const liftFactor = clamp(1 + ((this.ty.x + this.slingY.x) * 1.1), 0.52, 1.18)
      const shadowRx = baseR * 0.76 * liftFactor
      const shadowRy = baseR * 0.16 * liftFactor
      const shadowY = cy + baseR * 1.24
      const shGrad = ctx.createRadialGradient(cx + dx * 0.55, shadowY, 1, cx + dx * 0.55, shadowY, shadowRx)
      shGrad.addColorStop(0, pal.shadow)
      shGrad.addColorStop(1, 'rgba(23, 21, 19, 0)')
      ctx.save()
      ctx.globalAlpha = fxAlpha
      ctx.fillStyle = shGrad
      ctx.beginPath()
      const safeRx = Math.max(0.5, shadowRx)
      const safeRy = Math.max(0.5, shadowRy)
      if (typeof ctx.ellipse === 'function') {
        ctx.ellipse(cx + dx * 0.55, shadowY, safeRx, safeRy, 0, 0, TAU)
      } else {
        ctx.translate(cx + dx * 0.55, shadowY)
        ctx.scale(safeRx, safeRy)
        ctx.arc(0, 0, 1, 0, TAU)
      }
      ctx.fill()
      ctx.restore()
    }

    // 3. Back Layer of Magnetic Cat-Eye Shimmer Dust Field
    if (this.enableMagneticField && fxAlpha > 0.02) {
      ctx.save()
      ctx.globalAlpha = fxAlpha
      this._drawMagneticDust(ctx, cx, cy, baseR, pal, now, false)
      ctx.restore()
    }

    // 4. Back Layer of 2.5D Orbiting Filaments & Craft Jewel Spheres
    this._orbPositions = []
    if (this.showOrbit && orbitAmt > 0.02) {
      this._drawCraftOrbsLayer(ctx, cx + dx * 0.42, cy + dy * 0.42, baseR, orbitAmt, pal, false)
    }

    // 5. Mascot 3D Sculptural Body + Intensified Cat-Eye Magnetic Sheen + Expressive Eyes
    if (orbAlpha > 0.01) {
    ctx.save()
    ctx.globalAlpha = orbAlpha
    ctx.translate(cx + dx, cy + dy)
    ctx.rotate(rotRad)

    const yawBodyScaleX = 0.84 + 0.16 * Math.abs(yawCos)
    const rx = baseR * sx * yawBodyScaleX
    const ry = baseR * sy

    traceClosedSpline(ctx, ring, 0, 0, rx, ry)
    const bodyGrad = ctx.createRadialGradient(-rx * 0.28, -ry * 0.36, rx * 0.06, 0, 0, Math.max(rx, ry) * 1.18)
    bodyGrad.addColorStop(0, pal.bodyTop)
    bodyGrad.addColorStop(0.55, pal.bodyMid)
    bodyGrad.addColorStop(1, pal.bodyBot)
    ctx.fillStyle = bodyGrad
    ctx.fill()

    ctx.save()
    ctx.clip()

    // 5a. High-Intensity Diagonal Cat-Eye Magnetic Beam (Concept A signature!)
    const sweepAngle = -0.62 + this.pointerSmooth.x * 0.55 + Math.sin(this.catEyePhase) * 0.24
    const bandOffset = this.pointerSmooth.y * baseR * 0.40 + Math.sin(this.catEyePhase * 0.72) * baseR * 0.18
    ctx.save()
    ctx.rotate(sweepAngle)
    const catGrad = ctx.createLinearGradient(0, bandOffset - baseR * 0.58, 0, bandOffset + baseR * 0.58)
    catGrad.addColorStop(0, 'rgba(255, 255, 255, 0)')
    catGrad.addColorStop(0.28, pal.catEyeGlow)
    catGrad.addColorStop(0.50, pal.catEyeCore)
    catGrad.addColorStop(0.72, pal.catEyeGlow)
    catGrad.addColorStop(1, 'rgba(255, 255, 255, 0)')
    ctx.fillStyle = catGrad
    ctx.fillRect(-baseR * 1.7, bandOffset - baseR * 0.60, baseR * 3.4, baseR * 1.2)
    ctx.restore()

    // 5b. Sculptural 3D Glass Dome Specular Highlight (gel coat + mercury top reflection)
    const domeGrad = ctx.createRadialGradient(-rx * 0.26, -ry * 0.54, 1, -rx * 0.18, -ry * 0.44, rx * 0.74)
    domeGrad.addColorStop(0, 'rgba(255, 255, 255, 0.34)')
    domeGrad.addColorStop(0.42, 'rgba(255, 255, 255, 0.08)')
    domeGrad.addColorStop(1, 'rgba(255, 255, 255, 0)')
    ctx.fillStyle = domeGrad
    ctx.fillRect(-rx * 1.2, -ry * 1.2, rx * 2.4, ry * 2.4)

    // 5c. Bottom Bounce Rim Light (liquid glass depth)
    const botRim = ctx.createRadialGradient(rx * 0.22, ry * 0.68, 2, rx * 0.15, ry * 0.65, rx * 0.68)
    botRim.addColorStop(0, pal.catEyeGlow)
    botRim.addColorStop(1, 'rgba(255, 255, 255, 0)')
    ctx.fillStyle = botRim
    ctx.fillRect(-rx * 1.2, -ry * 1.2, rx * 2.4, ry * 2.4)

    // 5d. Expressive Parametric Eyes
    if (yawCos > 0.05) {
      const morphT = clamp(this.eyeMorph.x, 0, 1)
      const eyePolys = this._currentEyePolys(morphT)
      const eyePulse = 1 + 0.06 * Math.sin(morphT * Math.PI)
      const yawWrapX = Math.sin(yaw) * baseR * 0.72
      const yawWidthScale = clamp(yawCos, 0.12, 1)
      const gazeOffX = (this.gazeX.x + this.pointerSmooth.x * 0.20) * baseR
      const gazeOffY = (this.gazeY.x + this.pointerSmooth.y * 0.15) * baseR

      for (let i = 0; i < 2; i++) {
        const side = i === 0 ? -1 : 1
        let lid = Math.max(this.blink.x, 0.05)
        if (i === this.winkEye && now < this.winkAt + 0.32) {
          const u = (now - this.winkAt) / 0.32
          const w = u < 0.42 ? 1 - u / 0.42 : (u - 0.42) / 0.58
          lid = Math.max(lid * clamp(w, 0, 1), 0.05)
        }
        const ex = side * eyeGap * rx * yawWidthScale + yawWrapX + gazeOffX
        const ey = eyeYOff * ry + gazeOffY
        const eScaleX = baseR * shapeEyeSc * this.eyeScale.x * eyePulse * yawWidthScale
        const eScaleY = baseR * shapeEyeSc * this.eyeScale.x * eyePulse * lid

        ctx.save()
        ctx.translate(ex, ey)
        ctx.fillStyle = pal.eyeFill
        ctx.shadowColor = pal.eyeGlow
        ctx.shadowBlur = baseR * 0.18
        traceClosedSpline(ctx, eyePolys[i], 0, 0, eScaleX, eScaleY)
        ctx.fill()
        ctx.restore()
      }
    }

    ctx.restore() // end clip

    // 5e. Crisp Fresnel Sculptural Outer Rim
    ctx.save()
    traceClosedSpline(ctx, ring, 0, 0, rx - 0.75, ry - 0.75)
    ctx.strokeStyle = pal.rimLight
    ctx.lineWidth = Math.max(1.25, baseR * 0.028)
    ctx.stroke()
    ctx.restore()

    ctx.restore() // end mascot body transform
    } // end if (orbAlpha > 0.01)

    // 6. Front Layer of 2.5D Orbiting Filaments & Craft Jewel Spheres
    if (this.showOrbit && orbitAmt > 0.02) {
      this._drawCraftOrbsLayer(ctx, cx + dx * 0.42, cy + dy * 0.42, baseR, orbitAmt, pal, true)
    }

    // 7. Front Layer of Magnetic Cat-Eye Shimmer Dust Field
    if (this.enableMagneticField && fxAlpha > 0.02) {
      ctx.save()
      ctx.globalAlpha = fxAlpha
      this._drawMagneticDust(ctx, cx, cy, baseR, pal, now, true)
      ctx.restore()
    }

    // 8. Couture 4-Point Stardust & Pearl Burst Particles (anchored to viewport center)
    const partOriginX = W * 0.5
    const partOriginY = H * 0.5
    for (let i = 0; i < this.particles.length; i++) {
      const p = this.particles[i]
      const progress = p.life / p.maxLife
      const alpha = progress < 0.15 ? progress / 0.15 : 1 - easeInOutCubic((progress - 0.15) / 0.85)
      const px = partOriginX + p.x
      const py = partOriginY + p.y
      const pr = p.r * (1 - progress * 0.35)
      if (p.star) {
        drawFourPointStar(ctx, px, py, pr, p.rot, p.color, alpha)
      } else {
        ctx.save()
        ctx.globalAlpha = clamp(alpha, 0, 1)
        ctx.fillStyle = p.color
        ctx.beginPath()
        ctx.arc(px, py, Math.max(0.6, pr), 0, TAU)
        ctx.fill()
        ctx.restore()
      }
    }

    ctx.restore()
  }

  _drawMagneticDust(ctx, cx, cy, baseR, pal, now, isFront) {
    const colors = pal.dustColors || pal.particles
    const baseAlpha = ctx.globalAlpha
    const step = (typeof wx !== 'undefined') ? 2 : 1
    ctx.save()
    for (let i = 0; i < this.magneticDust.length; i += step) {
      const d = this.magneticDust[i]
      const inFront = Math.sin(d.angle) >= 0
      if (inFront !== isFront) continue
      const px = cx + d.x * baseR
      const py = cy + d.y * baseR
      const twinkle = 0.45 + 0.55 * Math.sin(now * 3.8 + d.twinklePhase)
      const alpha = (isFront ? 0.78 : 0.36) * twinkle * baseAlpha
      ctx.globalAlpha = clamp(alpha, 0, 1)
      ctx.fillStyle = colors[d.colorIdx % colors.length]
      ctx.beginPath()
      ctx.arc(px, py, d.size * (isFront ? 1.05 : 0.8), 0, TAU)
      ctx.fill()
    }
    ctx.restore()
  }

  _drawCraftOrbsLayer(ctx, cx, cy, baseR, amount, pal, isFront) {
    if (!this.enableCraftOrbs) return
    const vortexScale = 1 - this.chargeLevel * 0.28

    for (let i = 0; i < CRAFT_ORBS.length; i++) {
      const orb = CRAFT_ORBS[i]
      const tilt = orb.tilt + this.pointerSmooth.x * 0.10
      const rx = baseR * orb.radiusMul * vortexScale
      const ry = rx * orb.ryRatio

      // Draw ultra-fine metallic orbital filament half
      ctx.save()
      ctx.translate(cx, cy)
      ctx.rotate(tilt)
      ctx.globalAlpha = amount * (isFront ? 0.48 : 0.22)
      ctx.beginPath()
      const safeOrbRx = Math.max(0.5, rx)
      const safeOrbRy = Math.max(0.5, ry)
      if (typeof ctx.ellipse === 'function') {
        ctx.ellipse(0, 0, safeOrbRx, safeOrbRy, 0, isFront ? 0 : Math.PI, isFront ? Math.PI : TAU)
      } else {
        ctx.scale(safeOrbRx, safeOrbRy)
        ctx.arc(0, 0, 1, isFront ? 0 : Math.PI, isFront ? Math.PI : TAU)
      }
      ctx.strokeStyle = isFront ? pal.orbitPrimary : pal.orbitSecondary
      ctx.lineWidth = 1.0
      ctx.stroke()
      ctx.restore()

      // Compute 3D orb position on tilted ellipse
      const ang = (this.orbitPhase * (i === 1 ? -0.78 : 0.92) + orb.phaseOffset) % TAU
      const orbInFront = Math.sin(ang) >= 0
      if (orbInFront !== isFront) continue

      const lx = Math.cos(ang) * rx
      const ly = Math.sin(ang) * ry
      const ct = Math.cos(tilt)
      const st = Math.sin(tilt)
      const wx = cx + (lx * ct - ly * st)
      const wy = cy + (lx * st + ly * ct)
      const depth = 0.76 + 0.34 * ((Math.sin(ang) + 1) / 2)
      const r = baseR * orb.size * depth * amount

      // Save hit-test region (generous radius so charms are super satisfying to tap)
      this._orbPositions.push({ x: wx, y: wy, r: r * 1.25, orb })

      if (r < 1.2) continue
      const charmTilt = Math.sin(ang + i * 1.1) * 0.24 + (i === 0 ? -0.18 : i === 2 ? 0.16 : 0)
      ctx.save()
      ctx.translate(wx, wy)
      ctx.rotate(charmTilt)
      if (orb.charm === 'nail_tip') {
        this._drawNailTipCharm(ctx, r, orb)
      } else if (orb.charm === 'polish_bottle') {
        this._drawPolishBottleCharm(ctx, r, orb)
      } else {
        this._drawPearlBowCharm(ctx, r, orb)
      }
      ctx.restore()
    }
  }

  /** 高定法式金边杏仁穿戴甲片（翠玉猫眼 + 微笑法式金边 + 甲根珍珠） */
  _drawNailTipCharm(ctx, r, orb) {
    const w = r * 0.86
    const h = r * 1.28

    // Soft ambient shadow
    ctx.fillStyle = 'rgba(23, 21, 19, 0.14)'
    ctx.beginPath()
    ctx.arc(0, h * 0.16, w * 0.92, 0, TAU)
    ctx.fill()

    // Almond press-on nail silhouette path
    const traceNail = () => {
      ctx.beginPath()
      ctx.moveTo(0, -h)
      ctx.bezierCurveTo(w * 0.64, -h * 0.68, w * 1.04, -h * 0.04, w * 0.86, h * 0.56)
      ctx.bezierCurveTo(w * 0.72, h * 0.94, w * 0.34, h, 0, h)
      ctx.bezierCurveTo(-w * 0.34, h, -w * 0.72, h * 0.94, -w * 0.86, h * 0.56)
      ctx.bezierCurveTo(-w * 1.04, -h * 0.04, -w * 0.64, -h * 0.68, 0, -h)
      ctx.closePath()
    }

    // Glaze fill
    traceNail()
    const g = ctx.createRadialGradient(-w * 0.28, -h * 0.24, Math.max(0.5, r * 0.08), 0, h * 0.1, h * 1.25)
    g.addColorStop(0, orb.top)
    g.addColorStop(0.54, orb.mid)
    g.addColorStop(1, orb.bot)
    ctx.fillStyle = g
    ctx.fill()

    // Inner cat-eye band & French champagne-gold tip
    ctx.save()
    traceNail()
    ctx.clip()

    // Diagonal velvet cat-eye sheen
    ctx.save()
    ctx.rotate(-0.58)
    ctx.fillStyle = orb.streak
    ctx.globalAlpha = 0.58
    ctx.fillRect(-h * 1.4, -r * 0.14, h * 2.8, r * 0.32)
    ctx.restore()

    // Champagne-gold French smile-line tip
    ctx.beginPath()
    ctx.moveTo(-w * 1.1, -h * 0.28)
    ctx.quadraticCurveTo(0, -h * 0.52, w * 1.1, -h * 0.28)
    ctx.lineTo(w * 1.1, -h * 1.2)
    ctx.lineTo(-w * 1.1, -h * 1.2)
    ctx.closePath()
    const tipGrad = ctx.createLinearGradient(-w, -h, w, -h * 0.25)
    tipGrad.addColorStop(0, '#FFF6DA')
    tipGrad.addColorStop(0.5, '#E3BE78')
    tipGrad.addColorStop(1, '#B38E52')
    ctx.fillStyle = tipGrad
    ctx.fill()

    // Crisp curved glass specular ridge on left side
    ctx.strokeStyle = 'rgba(255, 255, 255, 0.72)'
    ctx.lineWidth = Math.max(1.1, r * 0.12)
    ctx.lineCap = 'round'
    ctx.beginPath()
    ctx.moveTo(-w * 0.44, -h * 0.34)
    ctx.quadraticCurveTo(-w * 0.56, h * 0.12, -w * 0.36, h * 0.52)
    ctx.stroke()
    ctx.restore()

    // Fine gold edge outline
    traceNail()
    ctx.strokeStyle = 'rgba(246, 224, 174, 0.88)'
    ctx.lineWidth = Math.max(0.9, r * 0.08)
    ctx.stroke()

    // Tiny luminous pearl stud near the nail cuticle
    const pr = Math.max(1.6, r * 0.22)
    const py = h * 0.54
    const pg = ctx.createRadialGradient(-pr * 0.3, py - pr * 0.3, 0.4, 0, py, pr)
    pg.addColorStop(0, '#FFFFFF')
    pg.addColorStop(0.6, '#F4EAD5')
    pg.addColorStop(1, '#C5A46A')
    ctx.fillStyle = pg
    ctx.beginPath()
    ctx.arc(0, py, pr, 0, TAU)
    ctx.fill()
  }

  /** 高定玻璃猫眼甲油小瓶（曜石金盖 + 细金瓶颈 + 蜜桃猫眼玻璃瓶身） */
  _drawPolishBottleCharm(ctx, r, orb) {
    const capW = r * 0.44
    const capH = r * 0.76
    const bw = r * 0.88
    const bh = r * 0.96
    const bodyTop = -r * 0.14

    // Tapered obsidian & champagne-gold brush cap
    const capGrad = ctx.createLinearGradient(-capW, -r * 1.18, capW, -r * 1.18)
    capGrad.addColorStop(0, '#3C3630')
    capGrad.addColorStop(0.38, '#1A1714')
    capGrad.addColorStop(0.75, '#4A4239')
    capGrad.addColorStop(1, '#12100E')
    ctx.fillStyle = capGrad
    ctx.beginPath()
    ctx.moveTo(-capW * 0.78, -r * 1.18)
    ctx.lineTo(capW * 0.78, -r * 1.18)
    ctx.lineTo(capW, bodyTop - r * 0.14)
    ctx.lineTo(-capW, bodyTop - r * 0.14)
    ctx.closePath()
    ctx.fill()

    // Cap top gold highlight & gold collar ring
    ctx.fillStyle = '#E6C684'
    ctx.fillRect(-capW * 0.72, -r * 1.18, capW * 1.44, Math.max(1.2, r * 0.12))
    ctx.fillStyle = '#D5B274'
    ctx.fillRect(-capW * 0.84, bodyTop - r * 0.16, capW * 1.68, Math.max(1.6, r * 0.17))

    // Rounded-shoulder glass bottle path
    const traceBottle = () => {
      const cr = r * 0.30
      const x0 = -bw
      const x1 = bw
      const y0 = bodyTop
      const y1 = bodyTop + bh * 1.24
      ctx.beginPath()
      ctx.moveTo(x0 + cr, y0)
      ctx.lineTo(x1 - cr, y0)
      ctx.quadraticCurveTo(x1, y0, x1, y0 + cr)
      ctx.lineTo(x1 * 0.94, y1 - cr)
      ctx.quadraticCurveTo(x1 * 0.94, y1, x1 * 0.94 - cr, y1)
      ctx.lineTo(x0 * 0.94 + cr, y1)
      ctx.quadraticCurveTo(x0 * 0.94, y1, x0 * 0.94, y1 - cr)
      ctx.lineTo(x0, y0 + cr)
      ctx.quadraticCurveTo(x0, y0, x0 + cr, y0)
      ctx.closePath()
    }

    // Clear porcelain-glass outer rim
    traceBottle()
    const bg = ctx.createRadialGradient(-bw * 0.28, bodyTop + bh * 0.25, Math.max(0.5, r * 0.1), 0, bodyTop + bh * 0.6, bw * 1.4)
    bg.addColorStop(0, orb.top)
    bg.addColorStop(0.56, orb.mid)
    bg.addColorStop(1, orb.bot)
    ctx.fillStyle = bg
    ctx.fill()

    // Inner cat-eye shimmer & vertical glass highlight
    ctx.save()
    traceBottle()
    ctx.clip()
    ctx.save()
    ctx.translate(0, bodyTop + bh * 0.62)
    ctx.rotate(-0.52)
    ctx.fillStyle = orb.streak
    ctx.globalAlpha = 0.62
    ctx.fillRect(-bw * 1.5, -r * 0.14, bw * 3.0, r * 0.28)
    ctx.restore()

    // Crisp glass bottle vertical specular bar
    ctx.fillStyle = 'rgba(255, 255, 255, 0.72)'
    ctx.fillRect(-bw * 0.66, bodyTop + bh * 0.18, Math.max(1.5, r * 0.16), bh * 0.76)
    ctx.restore()

    // Glass rim stroke
    traceBottle()
    ctx.strokeStyle = 'rgba(255, 248, 236, 0.88)'
    ctx.lineWidth = Math.max(1.0, r * 0.09)
    ctx.stroke()
  }

  /** 高定 3D 珍珠锆石蝴蝶结美甲钻饰（暖瓷立体蝴蝶结 + 金托心钻 + 四芒星闪光） */
  _drawPearlBowCharm(ctx, r, orb) {
    const w = r * 1.18
    const h = r * 0.76

    // Delicate lower bow ribbon tails
    ctx.strokeStyle = '#DFC48D'
    ctx.lineWidth = Math.max(1.6, r * 0.18)
    ctx.lineCap = 'round'
    ctx.beginPath()
    ctx.moveTo(-r * 0.14, r * 0.18)
    ctx.quadraticCurveTo(-r * 0.42, r * 0.62, -r * 0.56, r * 0.96)
    ctx.moveTo(r * 0.14, r * 0.18)
    ctx.quadraticCurveTo(r * 0.42, r * 0.62, r * 0.56, r * 0.96)
    ctx.stroke()

    // Twin sculpted porcelain-pearl butterfly bow wings
    for (const dir of [-1, 1]) {
      ctx.beginPath()
      ctx.moveTo(0, 0)
      ctx.bezierCurveTo(dir * w * 0.38, -h * 1.08, dir * w * 1.16, -h * 0.88, dir * w * 1.06, -h * 0.04)
      ctx.bezierCurveTo(dir * w * 1.14, h * 0.78, dir * w * 0.36, h * 0.96, 0, 0)
      ctx.closePath()
      const wg = ctx.createRadialGradient(dir * w * 0.46, -h * 0.26, Math.max(0.5, r * 0.08), dir * w * 0.48, 0, w * 0.92)
      wg.addColorStop(0, orb.top)
      wg.addColorStop(0.58, orb.mid)
      wg.addColorStop(1, orb.bot)
      ctx.fillStyle = wg
      ctx.fill()
      ctx.strokeStyle = 'rgba(213, 178, 116, 0.86)'
      ctx.lineWidth = Math.max(0.9, r * 0.08)
      ctx.stroke()
    }

    // Center champagne-gold bezel + faceted pearl-diamond gem
    const gr = Math.max(2.6, r * 0.36)
    ctx.fillStyle = '#D5B274'
    ctx.beginPath()
    ctx.arc(0, 0, gr * 1.18, 0, TAU)
    ctx.fill()

    const gemGrad = ctx.createRadialGradient(-gr * 0.32, -gr * 0.32, 0.4, 0, 0, gr)
    gemGrad.addColorStop(0, '#FFFFFF')
    gemGrad.addColorStop(0.55, '#FAF2DF')
    gemGrad.addColorStop(1, '#C7A466')
    ctx.fillStyle = gemGrad
    ctx.beginPath()
    ctx.arc(0, 0, gr, 0, TAU)
    ctx.fill()

    // Crisp 4-point diamond star glint on upper-right wing
    drawFourPointStar(ctx, w * 0.62, -h * 0.56, Math.max(2.6, r * 0.34), this.orbitPhase * 0.8, '#FFFDF7', 0.94)
  }
}

export default LumiMascotEngine
