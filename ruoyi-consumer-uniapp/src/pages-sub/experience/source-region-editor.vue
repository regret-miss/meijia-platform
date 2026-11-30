<script setup lang="ts">
import { computed, getCurrentInstance, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { normalizedPoint, regionBounds, regionError, type RegionPoint, type SourceRegion } from '../../../../packages/nail-source-region/src/index'

const props = defineProps<{ src: string; disabled?: boolean }>()
const emit = defineEmits<{ 'update:modelValue': [SourceRegion | undefined]; refresh: [] }>()
const instance = getCurrentInstance()
const stageId = `region-stage-${instance?.uid ?? 0}`
const previewId = `region-preview-${instance?.uid ?? 0}`
const points = ref<RegionPoint[]>([])
const dimensions = ref({ width: 0, height: 0 })
const stageWidth = ref(300)
const stageHeight = ref(320)
const previewHeight = 220
const ready = ref(false)
const loading = ref(false)
const failure = ref('')
const confirmed = ref(false)
const zoom = ref(1)
const pan = ref<RegionPoint>([0, 0])
const tool = ref<'outline' | 'pan'>('outline')
const bounds = computed(() => regionBounds(points.value, dimensions.value.width, dimensions.value.height))
const validation = computed(() => regionError(points.value, dimensions.value.width, dimensions.value.height))
const feedback = computed(() => confirmed.value ? '选区已确认，可以生成 3D。' : validation.value || '检查预览中没有皮肤或其他甲片，再确认选区。')
let imagePath = ''
let revision = 0
let disposed = false
let drawing = false
let dirty = false
let gesture: { start: RegionPoint; previous: RegionPoint; index?: number; moved: boolean } | undefined
let releaseMouse = () => {}

function installMouse() {
  // #ifdef H5
  releaseMouse()
  if (typeof document === 'undefined') return
  const element = document.getElementById(stageId)
  if (!element) return
  const local = (event: PointerEvent) => {
    const rect = element.getBoundingClientRect()
    return { offsetX: event.clientX - rect.left, offsetY: event.clientY - rect.top }
  }
  const down = (event: PointerEvent) => {
    if (event.pointerType !== 'mouse' || event.button !== 0 || props.disabled) return
    begin(local(event))
    if (gesture) element.setPointerCapture(event.pointerId)
  }
  const drag = (event: PointerEvent) => { if (event.pointerType === 'mouse') move(local(event)) }
  const up = (event: PointerEvent) => {
    if (event.pointerType !== 'mouse') return
    end(local(event))
    if (element.hasPointerCapture(event.pointerId)) element.releasePointerCapture(event.pointerId)
  }
  element.addEventListener('pointerdown', down)
  element.addEventListener('pointermove', drag)
  element.addEventListener('pointerup', up)
  element.addEventListener('pointercancel', cancel)
  releaseMouse = () => {
    element.removeEventListener('pointerdown', down)
    element.removeEventListener('pointermove', drag)
    element.removeEventListener('pointerup', up)
    element.removeEventListener('pointercancel', cancel)
  }
  // #endif
}

function invalidate() {
  confirmed.value = false
  emit('update:modelValue', undefined)
}
function reset() {
  points.value = []
  zoom.value = 1
  pan.value = [0, 0]
  gesture = undefined
  invalidate()
}
function imageBox() {
  const scale = Math.min(stageWidth.value / dimensions.value.width, stageHeight.value / dimensions.value.height) * zoom.value
  const width = dimensions.value.width * scale
  const height = dimensions.value.height * scale
  return { left: (stageWidth.value - width) / 2 + pan.value[0], top: (stageHeight.value - height) / 2 + pan.value[1], width, height }
}
function clampPan() {
  const box = imageBox()
  const maxX = Math.max(0, (box.width - stageWidth.value) / 2)
  const maxY = Math.max(0, (box.height - stageHeight.value) / 2)
  pan.value = [Math.max(-maxX, Math.min(maxX, pan.value[0])), Math.max(-maxY, Math.min(maxY, pan.value[1]))]
}
function outline(ctx: UniApp.CanvasContext, convert: (p: RegionPoint) => RegionPoint) {
  ctx.beginPath()
  points.value.forEach((point, i) => {
    const [x, y] = convert(point)
    if (i === 0) ctx.moveTo(x, y)
    else ctx.lineTo(x, y)
  })
  if (points.value.length >= 3) ctx.closePath()
}
function redraw() {
  if (!ready.value || disposed) return
  if (drawing) { dirty = true; return }
  drawing = true
  dirty = false
  const current = revision
  const stage = uni.createCanvasContext(stageId, instance?.proxy)
  const box = imageBox()
  stage.setFillStyle('#eeefec')
  stage.fillRect(0, 0, stageWidth.value, stageHeight.value)
  stage.drawImage(imagePath, box.left, box.top, box.width, box.height)
  const convert = ([x, y]: RegionPoint): RegionPoint => [box.left + x * box.width, box.top + y * box.height]
  outline(stage, convert)
  stage.setStrokeStyle(confirmed.value ? '#36775c' : '#786044')
  stage.setLineWidth(2)
  stage.stroke()
  points.value.forEach((point, i) => {
    const [x, y] = convert(point)
    stage.beginPath()
    stage.arc(x, y, 10, 0, Math.PI * 2)
    stage.setFillStyle('#786044')
    stage.fill()
    stage.setStrokeStyle('#ffffff')
    stage.stroke()
    stage.setFillStyle('#ffffff')
    stage.setFontSize(10)
    stage.setTextAlign('center')
    stage.setTextBaseline('middle')
    stage.fillText(String(i + 1), x, y)
  })
  const preview = uni.createCanvasContext(previewId, instance?.proxy)
  preview.setFillStyle('#eeefec')
  preview.fillRect(0, 0, stageWidth.value, previewHeight)
  const b = bounds.value
  if (points.value.length >= 3 && b && b.width > 0 && b.height > 0 && !validation.value) {
    const scale = Math.min((stageWidth.value - 32) / b.width, (previewHeight - 24) / b.height)
    const left = (stageWidth.value - b.width * scale) / 2 - b.left * scale
    const top = (previewHeight - b.height * scale) / 2 - b.top * scale
    preview.save()
    outline(preview, ([x, y]) => [left + x * dimensions.value.width * scale, top + y * dimensions.value.height * scale])
    preview.clip()
    preview.drawImage(imagePath, left, top, dimensions.value.width * scale, dimensions.value.height * scale)
    preview.restore()
  }
  preview.draw()
  stage.draw(false, () => {
    drawing = false
    if (current !== revision || disposed) return
    if (dirty) redraw()
  })
}

async function loadImage() {
  const current = ++revision
  reset()
  ready.value = false
  failure.value = ''
  loading.value = !!props.src
  dimensions.value = { width: 0, height: 0 }
  imagePath = ''
  drawing = false
  dirty = false
  if (!props.src) { failure.value = '当前设计没有可圈选的原图，请重新选择。'; return }
  try {
    const info = await new Promise<UniApp.GetImageInfoSuccessData>((resolve, reject) => uni.getImageInfo({ src: props.src, success: resolve, fail: reject }))
    if (current !== revision || disposed) return
    if (!(info.width > 0 && info.height > 0)) throw new Error('图片尺寸无效，请重新加载。')
    // H5 使用浏览器解码后的尺寸；小程序非正向 EXIF 图在真机校验前不猜测绘制方向。
    // #ifdef MP-WEIXIN
    if (info.orientation && info.orientation !== 'up') throw new Error('图片带有旋转或镜像信息，请让门店提供正向设计图后重新选择。')
    // #endif
    dimensions.value = { width: info.width, height: info.height }
    imagePath = info.path
    await nextTick()
    const rect = await new Promise<{ width: number } | undefined>(resolve => {
      uni.createSelectorQuery().in(instance?.proxy).select(`#${stageId}`).boundingClientRect(result => resolve(result as { width: number } | undefined)).exec()
    })
    if (current !== revision || disposed) return
    if (!rect || rect.width <= 0) throw new Error('画布暂时无法显示，请重试。')
    stageWidth.value = rect.width
    stageHeight.value = Math.min(420, Math.max(280, rect.width))
    await nextTick()
    if (current !== revision || disposed) return
    ready.value = true
    await nextTick()
    // H5 Canvas 的尺寸传感器在浏览器布局帧中更新缓冲区；不能画进加载时的 1px 画布。
    // #ifdef H5
    if (typeof requestAnimationFrame !== 'undefined') {
      await new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve())))
    }
    // #endif
    if (current !== revision || disposed) return
    installMouse()
    redraw()
  } catch (error) {
    if (current === revision && !disposed) failure.value = error instanceof Error ? error.message : '设计图加载失败，请刷新设计后重试。'
  } finally {
    if (current === revision && !disposed) loading.value = false
  }
}

type CanvasEvent = {
  touches?: ArrayLike<{ x?: number; y?: number; clientX?: number; clientY?: number }>
  changedTouches?: ArrayLike<{ x?: number; y?: number; clientX?: number; clientY?: number }>
  offsetX?: number; offsetY?: number
}
function eventPoint(event: CanvasEvent): RegionPoint | undefined {
  const touch = event.touches?.[0] || event.changedTouches?.[0]
  const x = touch ? touch.x : event.offsetX
  const y = touch ? touch.y : event.offsetY
  if (typeof x !== 'number' || typeof y !== 'number' || !Number.isFinite(x) || !Number.isFinite(y)) return
  return [x, y]
}
function begin(event: CanvasEvent) {
  if (props.disabled || !ready.value || gesture) return
  const start = eventPoint(event)
  if (!start) return
  const box = imageBox()
  let index: number | undefined
  if (tool.value === 'outline') {
    let distance = 22
    points.value.forEach(([x, y], i) => {
      const d = Math.hypot(start[0] - box.left - x * box.width, start[1] - box.top - y * box.height)
      if (d < distance) { distance = d; index = i }
    })
  }
  gesture = { start, previous: start, index, moved: false }
}
function move(event: CanvasEvent) {
  if (!gesture || props.disabled) return
  const position = eventPoint(event)
  if (!position) return
  if (Math.hypot(position[0] - gesture.start[0], position[1] - gesture.start[1]) > 4) gesture.moved = true
  if (tool.value === 'pan') {
    pan.value = [pan.value[0] + position[0] - gesture.previous[0], pan.value[1] + position[1] - gesture.previous[1]]
    clampPan()
  } else if (gesture.index !== undefined) {
    const point = normalizedPoint(position[0], position[1], imageBox())
    if (point) { points.value[gesture.index] = point; invalidate() }
  }
  gesture.previous = position
  redraw()
}
function end(event: CanvasEvent) {
  if (!gesture) return
  const current = gesture
  gesture = undefined
  if (props.disabled || tool.value !== 'outline' || current.moved || current.index !== undefined) return
  const position = eventPoint(event) || current.start
  const point = normalizedPoint(position[0], position[1], imageBox())
  if (point && points.value.length < 128) { points.value.push(point); invalidate(); redraw() }
}
function cancel() { gesture = undefined }
function undo() {
  if (props.disabled) return
  points.value.pop()
  invalidate()
  redraw()
}
function clear() { if (!props.disabled) { reset(); redraw() } }
function changeZoom(event: { detail: { value: number } }) {
  if (props.disabled) return
  zoom.value = event.detail.value
  clampPan()
  redraw()
}
function confirm() {
  if (props.disabled || !ready.value || validation.value || confirmed.value) return
  confirmed.value = true
  emit('update:modelValue', { confirmed: true, points: points.value.map(([x, y]) => [x, y]) })
  redraw()
}
function refresh() { if (!props.disabled) { void loadImage(); emit('refresh') } }
watch(() => props.src, () => { void loadImage() }, { immediate: true })
onBeforeUnmount(() => { disposed = true; revision++; cancel(); releaseMouse() })
</script>

<template>
  <view class="region-editor">
    <view class="region-heading">圈选一枚完整甲面</view>
    <view class="region-help">沿甲面边缘依次点选，拖动轮廓点微调，避开皮肤和相邻甲片。</view>
    <view v-if="loading" class="region-notice">正在加载设计原图…</view>
    <view v-if="failure" class="region-notice">
      <view>{{ failure }}</view>
      <button class="btn" :disabled="disabled || loading" @tap="refresh">重新加载设计图</button>
    </view>
    <view v-show="ready" class="region-tools">
      <button class="region-tool" :class="{ active: tool === 'outline' }" :disabled="disabled" @tap="tool = 'outline'; cancel()">圈选 / 调点</button>
      <button class="region-tool" :class="{ active: tool === 'pan' }" :disabled="disabled" @tap="tool = 'pan'; cancel()">移动图片</button>
    </view>
    <canvas :id="stageId" :canvas-id="stageId" class="region-stage" :style="{ height: ready ? `${stageHeight}px` : '1px', opacity: ready ? 1 : 0 }" disable-scroll
      @touchstart="begin" @touchmove="move" @touchend="end" @touchcancel="cancel" />
    <view v-show="ready">
      <view class="region-zoom"><text>放大 {{ zoom }}×</text><slider :value="zoom" :min="1" :max="3" :step="0.25" :disabled="disabled" activeColor="#786044" @change="changeZoom" /></view>
      <view class="region-help">放大后切换“移动图片”查看其他位置。圈选时，拖动空白处不会添加点。</view>
      <view class="region-tools">
        <button class="region-tool" :disabled="disabled || points.length === 0" @tap="undo">撤销最后一点</button>
        <button class="region-tool" :disabled="disabled || points.length === 0" @tap="clear">重新圈选</button>
      </view>
      <view class="region-heading">选区预览</view>
      <canvas :id="previewId" :canvas-id="previewId" class="region-preview" :style="{ height: `${previewHeight}px` }" />
      <view v-if="bounds" class="region-help">原图选区 {{ bounds.width }} × {{ bounds.height }} px · {{ points.length }} 个点</view>
      <view class="region-feedback" :class="{ confirmed }">{{ feedback }}</view>
      <button class="btn btn-primary" :disabled="disabled || !ready || !!validation || confirmed" @tap="confirm">{{ confirmed ? '选区已确认' : '确认使用此甲片' }}</button>
      <view class="region-help">调整轮廓后需重新确认。优先使用正面、无遮挡的甲片图。</view>
    </view>
  </view>
</template>

<style scoped>
.region-editor { margin: 24rpx 0; padding: 24rpx; border: 1rpx solid #e4e0d9; border-radius: 16rpx; background: #faf9f6; }
.region-heading { margin: 16rpx 0 12rpx; color: #302d28; font-size: 30rpx; font-weight: 600; }
.region-help { margin: 12rpx 0; color: #6c6962; font-size: 24rpx; line-height: 1.65; }
.region-notice { padding: 28rpx 0; color: #6c6962; line-height: 1.65; }
.region-tools { display: flex; flex-wrap: wrap; gap: 12rpx; margin: 20rpx 0; }
.region-tool { flex: 1; margin: 0; min-width: 160rpx; padding: 0 12rpx; font-size: 24rpx; color: #514a40; background: #ffffff; border: 1rpx solid #d8d2c7; }
.region-tool::after { border: 0; }
.region-tool.active { color: #ffffff; background: #786044; border-color: #786044; }
.region-tool[disabled] { opacity: 0.5; }
.region-stage, .region-preview { width: 100%; border-radius: 8rpx; background: #eeefec; }
.region-stage { touch-action: none; }
.region-zoom { display: flex; align-items: center; gap: 16rpx; margin-top: 12rpx; color: #514a40; font-size: 24rpx; }
.region-zoom slider { flex: 1; }
.region-feedback { margin: 20rpx 0; color: #786044; font-size: 26rpx; line-height: 1.6; }
.region-feedback.confirmed { color: #36775c; }
</style>
