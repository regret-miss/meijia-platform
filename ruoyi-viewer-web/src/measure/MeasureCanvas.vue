<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

import type { MeasureResult } from '../api/measure';
import type { Point, ViewTransform } from './calibration';

import {
  clampToImage,
  clampScalar,
  distanceToSegment,
  lineLength,
  MIN_CALIBRATION_PX,
  snapToAxis,
  toDisplayPoint,
  toImagePoint,
  translateSegment,
} from './calibration';
import { decodeMaskBits, maskToCanvas } from './nails';

/**
 * 测量画布：底图 + 标定线（可拖）+ AI 检出覆盖层 + 放大镜（4x + 十字准星，§5.4）。
 *
 * 坐标契约：组件对外只吐**原图像素坐标**（`update:calibration`），显示→原图的换算集中在
 * calibration.ts，叠加层用同一套换算反着画——杜绝"标尺画原图、标定在校正图"的错位。
 */
const props = defineProps<{
  /** 已取到的照片 blob URL（私有对象，父页面负责取与回收）。 */
  source: string;
  /** AI 结果；为空时只显示标定线。 */
  result?: MeasureResult | null;
  /** 已知长度（mm），由父页面按参照物选择给出。 */
  knownMm: number;
}>();

const emit = defineEmits<{
  /** 线段的原图像素坐标；少于两点时为 null。 */
  'update:calibration': [value: { from: Point; to: Point } | null];
}>();

const viewport = ref<HTMLElement>();
const canvas = ref<HTMLCanvasElement>();
const status = ref('正在加载照片…');
const imageWidth = ref(0);
const imageHeight = ref(0);
/** 原图像素坐标下的两个端点；null 表示还没开始拖。 */
const from = ref<Point | null>(null);
const to = ref<Point | null>(null);
/** 正在拖的对象：端点 from/to，或整条线。 */
const dragging = ref<'from' | 'to' | 'line' | null>(null);
/** 拖整条线时记住按下点与当时的线段，位移按增量算（避免累积误差）。 */
const lineGrab = ref<{ origin: Point; from: Point; to: Point } | null>(null);
/** 放大镜锚点（原图像素）。 */
const magnifierAt = ref<Point | null>(null);
/** 微调中的端点：先抓哪一端就微调哪一端，也可以手动切。 */
const activeEnd = ref<'from' | 'to'>('from');
/** 微调期间也要显示放大镜（按钮点击没有 pointerdown，不能靠 dragging 判断）。 */
const nudging = ref(false);
/** 5° 内自动吸附到水平/垂直；斜着拍的参照物上这个"帮忙"会顶手，所以给开关。 */
const snapEnabled = ref(true);
/** 未拖拽时的光标提示目标。 */
const hoverMode = ref<'from' | 'to' | 'line' | 'new'>('new');
const magnifierMirror = ref<HTMLCanvasElement>();
const transform = ref<ViewTransform>({ scale: 1, offsetX: 0, offsetY: 0 });
/** 画布物理像素比（≤2）。绘制用的字号/线宽都要按它放大。 */
const pixelRatio = ref(1);

const magnifierSize = 132;
const magnifierZoom = 4;
/** 放大镜与锚点的间距（CSS px），贴太近会挡住正在对的那一小段。 */
const MAGNIFIER_GAP = 18;
/** 端点把手的屏幕半径（CSS px）与命中容差——触屏上要比视觉半径更宽容。 */
const HANDLE_RADIUS = 9;
const HANDLE_HIT_CSS = 28;
/** 画布最大高度（CSS px）；宽度随容器，两者共同决定显示比例。 */
const MAX_CANVAS_HEIGHT = 520;
/** 微调步长（原图像素）：1px 就是"逐像素对准"，按住 Shift 或长按可走 5px 粗调。 */
const NUDGE_PX = 1;
const NUDGE_PX_COARSE = 5;

const lengthPx = computed(() =>
  from.value && to.value ? lineLength(from.value, to.value) : 0,
);
const ready = computed(() => imageWidth.value > 0);
const hint = computed(() => {
  if (!ready.value) return status.value;
  if (!from.value) return '沿参照物（银行卡/硬币）两端拖一条线';
  if (!to.value) return '再点一下另一端';
  if (lengthPx.value < MIN_CALIBRATION_PX) return '标定线太短，请拖长一点';
  return `标定线 ${lengthPx.value.toFixed(0)}px ↔ ${props.knownMm}mm`;
});
/** 放大镜显示条件：拖端点或微调时。 */
const magnifierVisible = computed(
  () => nudging.value || dragging.value === 'from' || dragging.value === 'to',
);
/**
 * 放大镜跟手：贴着锚点摆在另一侧（锚点在右半屏就摆左边），并夹在画布内。
 *
 * <p>以前它被 CSS 钉死在右上角，拖到画面左下角时放大镜隔着半个屏幕——等于没有。
 */
const magnifierStyle = computed(() => {
  const anchor = magnifierAt.value;
  const target = canvas.value;
  if (!anchor || !target) return {};
  const rect = target.getBoundingClientRect();
  if (!rect.width || !rect.height) return {};
  // 物理像素 → CSS 像素（画布按 devicePixelRatio 铺满，两套坐标不能混）
  const ratio = target.width ? target.width / rect.width : 1;
  const display = toDisplayPoint(anchor, transform.value);
  const x = display.x / ratio;
  const y = display.y / ratio;
  const left = x > rect.width / 2 ? x - magnifierSize - MAGNIFIER_GAP : x + MAGNIFIER_GAP;
  // 竖直方向优先摆在锚点上方（不挡线），空间不够才下移
  const top = y - magnifierSize - MAGNIFIER_GAP;
  return {
    left: `${clampScalar(left, 4, rect.width - magnifierSize - 4)}px`,
    top: `${clampScalar(top, 4, rect.height - magnifierSize - 4)}px`,
  };
});

let image: HTMLImageElement | undefined;
let maskCanvases: HTMLCanvasElement[] = [];

/**
 * 画布尺寸 = 照片本身的显示盒（不含留白），因此复合变换里 offset 恒为 0：
 * 少一个会漂移的量，指针换算与叠加层绘制共用同一个 scale 就不会错位。
 */
function layout() {
  const element = viewport.value;
  const target = canvas.value;
  if (!element || !target || !image) return;
  const available = element.clientWidth || element.getBoundingClientRect().width;
  if (!available) return;
  const scale = Math.min(available / imageWidth.value, MAX_CANVAS_HEIGHT / imageHeight.value);
  const displayWidth = imageWidth.value * scale;
  const displayHeight = imageHeight.value * scale;
  // devicePixelRatio 下画布按物理像素铺满，避免叠加层发虚
  const ratio = Math.min(window.devicePixelRatio || 1, 2);
  pixelRatio.value = ratio;
  target.width = Math.round(displayWidth * ratio);
  target.height = Math.round(displayHeight * ratio);
  target.style.width = `${displayWidth}px`;
  target.style.height = `${displayHeight}px`;
  transform.value = { scale: scale * ratio, offsetX: 0, offsetY: 0 };
  draw();
}

/** 屏幕坐标 → 原图像素。画布的 CSS 尺寸 × scale 即物理尺寸，故用 CSS 像素换算即可。 */
function eventPoint(event: PointerEvent): Point {
  const target = canvas.value;
  if (!target) return { x: 0, y: 0 };
  const rect = target.getBoundingClientRect();
  const cssScale = transform.value.scale / (target.width / rect.width);
  const raw = toImagePoint(
    { x: event.clientX - rect.left, y: event.clientY - rect.top },
    { scale: cssScale, offsetX: 0, offsetY: 0 },
  );
  return clampToImage(raw, imageWidth.value, imageHeight.value);
}

function draw() {
  const target = canvas.value;
  if (!target || !image) return;
  const context = target.getContext('2d');
  if (!context) return;
  const { scale, offsetX, offsetY } = transform.value;
  // 画布是物理像素，字号/线宽都要乘像素比，否则 2x 屏上又细又小
  const ui = pixelRatio.value;
  context.clearRect(0, 0, target.width, target.height);
  context.drawImage(image, offsetX, offsetY, imageWidth.value * scale, imageHeight.value * scale);

  // AI 检出：只画指甲形状的柔和高亮，不画矩形框与编号（框对用户没有信息量，
  // 真正要看的是"指甲在哪、量出来多大"，那是建议表的事）
  const result = props.result;
  if (result && maskCanvases.length === result.nails.length) {
    result.nails.forEach((nail, index) => {
      const [left, top, right, bottom] = nail.box;
      const mask = maskCanvases[index];
      if (!mask) return;
      context.drawImage(mask, left * scale + offsetX, top * scale + offsetY,
          (right - left) * scale, (bottom - top) * scale);
    });
  }

  // 标定线：主体 + 中点长度牌 + 两端可抓的把手
  if (from.value && to.value) {
    const a = toDisplayPoint(from.value, transform.value);
    const b = toDisplayPoint(to.value, transform.value);
    const tooShort = lengthPx.value < MIN_CALIBRATION_PX;
    // 太短的线直接标红：它会让 pixelsPerMM 被线性放大，必须让用户一眼看出"这条不算数"
    context.strokeStyle = tooShort
      ? '#ffb4a2'
      : dragging.value === 'line'
        ? '#9fe6c4'
        : '#7fd4a8';
    context.lineWidth = 3 * ui;
    context.setLineDash([7 * ui, 5 * ui]);
    context.beginPath();
    context.moveTo(a.x, a.y);
    context.lineTo(b.x, b.y);
    context.stroke();
    context.setLineDash([]);

    const mid = { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 };
    const label = tooShort
      ? `太短 ${lengthPx.value.toFixed(0)}px，请拖长`
      : `${lengthPx.value.toFixed(0)}px = ${props.knownMm}mm`;
    context.font = `600 ${Math.round(12 * ui)}px system-ui, sans-serif`;
    const textWidth = context.measureText(label).width;
    context.fillStyle = 'rgba(20, 22, 26, 0.8)';
    context.fillRect(mid.x - textWidth / 2 - 6 * ui, mid.y - 20 * ui, textWidth + 12 * ui, 18 * ui);
    context.fillStyle = tooShort ? '#ffb4a2' : '#9fe6c4';
    context.fillText(label, mid.x - textWidth / 2, mid.y - 7 * ui);

    const ends: Array<[Point, 'from' | 'to']> = [
      [a, 'from'],
      [b, 'to'],
    ];
    for (const [point, end] of ends) {
      // 正在微调/拖动的那一端多套一圈，用户才知道"◀▶ 现在动的是哪一头"
      if (activeEnd.value === end) {
        context.beginPath();
        context.arc(point.x, point.y, (HANDLE_RADIUS + 5) * ui, 0, Math.PI * 2);
        context.strokeStyle = 'rgba(215, 196, 163, 0.9)';
        context.lineWidth = 2 * ui;
        context.stroke();
      }
      context.beginPath();
      context.arc(point.x, point.y, HANDLE_RADIUS * ui, 0, Math.PI * 2);
      context.fillStyle = '#14161a';
      context.fill();
      context.strokeStyle = tooShort ? '#ffb4a2' : '#7fd4a8';
      context.lineWidth = 3 * ui;
      context.stroke();
      context.beginPath();
      context.arc(point.x, point.y, 2.5 * ui, 0, Math.PI * 2);
      context.fillStyle = tooShort ? '#ffb4a2' : '#7fd4a8';
      context.fill();
    }
  }
}

/** 放大镜：单独一块小画布，放大锚点周围 4x 并画十字准星。 */
function drawMagnifier() {
  const anchor = magnifierAt.value;
  const target = magnifierMirror.value;
  if (!anchor || !target || !image) return;
  const context = target.getContext('2d');
  if (!context) return;
  target.width = magnifierSize;
  target.height = magnifierSize;
  const span = magnifierSize / magnifierZoom;
  context.fillStyle = '#14161a';
  context.fillRect(0, 0, magnifierSize, magnifierSize);
  context.drawImage(
    image,
    anchor.x - span / 2,
    anchor.y - span / 2,
    span,
    span,
    0,
    0,
    magnifierSize,
    magnifierSize,
  );
  context.strokeStyle = 'rgba(127, 212, 168, 0.9)';
  context.lineWidth = 1;
  const center = magnifierSize / 2;
  context.beginPath();
  context.moveTo(center, 0);
  context.lineTo(center, magnifierSize);
  context.moveTo(0, center);
  context.lineTo(magnifierSize, center);
  context.stroke();
}

/** 命中判定：按下与悬停共用同一套，避免两处逻辑分叉。 */
function hitTest(point: Point): 'from' | 'to' | 'line' | 'new' {
  if (!from.value || !to.value) return 'new';
  const tolerance = HANDLE_HIT_CSS / cssScale(); // 命中容差按屏幕像素给，触屏才好点
  if (lineLength(point, from.value) <= tolerance) return 'from';
  if (lineLength(point, to.value) <= tolerance) return 'to';
  return distanceToSegment(point, from.value, to.value) <= tolerance ? 'line' : 'new';
}

function onPointerDown(event: PointerEvent) {
  if (!ready.value) return;
  const point = eventPoint(event);
  const hit = hitTest(point);
  // 顺序有意义：先两端把手、再线身平移、最后才当成重画——反了会让人拿不住端点
  if (hit === 'from' || hit === 'to') {
    dragging.value = hit;
    activeEnd.value = hit;
  } else if (hit === 'line') {
    dragging.value = 'line';
    lineGrab.value = { origin: point, from: { ...from.value! }, to: { ...to.value! } };
  } else if (from.value && to.value) {
    from.value = point;
    to.value = null;
    dragging.value = 'to';
  } else if (from.value) {
    to.value = point;
    dragging.value = 'to';
  } else {
    from.value = point;
    dragging.value = 'to';
  }
  magnifierAt.value = point;
  canvas.value?.setPointerCapture(event.pointerId);
  publish();
  draw();
  drawMagnifier();
}

function onPointerMove(event: PointerEvent) {
  const mode = dragging.value;
  const point = eventPoint(event);
  if (!mode) {
    // 未拖拽时只更新光标提示，让"哪里能抓"一眼可见（端点可抓 / 线身可平移 / 空白重画）
    hoverMode.value = hitTest(point);
    return;
  }
  if (mode === 'from' || mode === 'to') {
    const anchor = mode === 'from' ? to.value : from.value;
    // 吸附可以在工具栏关掉：斜着拍的参照物上"帮你摆正"反而是干扰
    const snapped = snapEnabled.value && anchor ? snapToAxis(anchor, point) : point;
    if (mode === 'from') from.value = snapped;
    else to.value = snapped;
    activeEnd.value = mode;
    magnifierAt.value = point;
  } else if (lineGrab.value) {
    const { origin, from: startFrom, to: startTo } = lineGrab.value;
    const moved = translateSegment(startFrom, startTo, point.x - origin.x, point.y - origin.y,
        imageWidth.value, imageHeight.value);
    from.value = moved.from;
    to.value = moved.to;
    // 拖线身时放大镜意义不大（没有"某一端"要对准），只在小范围提示当前位置
    magnifierAt.value = point;
  }
  publish();
  draw();
  drawMagnifier();
}

function onPointerUp(event: PointerEvent) {
  dragging.value = null;
  lineGrab.value = null;
  canvas.value?.releasePointerCapture(event.pointerId);
  draw();
}

/** CSS 像素 → 原图像素的比例（命中容差、把手半径都用它换算）。 */
function cssScale() {
  const target = canvas.value;
  if (!target) return 1;
  const rect = target.getBoundingClientRect();
  return rect.width ? transform.value.scale / (target.width / rect.width) : 1;
}

function publish() {
  emit(
    'update:calibration',
    from.value && to.value ? { from: from.value, to: to.value } : null,
  );
}

let nudgeTimer: number | undefined;
/** 微调期间把放大镜顶起来（按钮点击没有 pointerdown，靠这个标志让它显示）。 */
function markNudging() {
  nudging.value = true;
  if (nudgeTimer) window.clearTimeout(nudgeTimer);
  nudgeTimer = window.setTimeout(() => {
    nudging.value = false;
  }, 1600);
}

/**
 * 逐像素微调当前端点：手指拖到 1px 级别很难，但标定线短 2px 就是 0.3mm 的差。
 * 步长 1 原图像素（约 0.1~0.3mm），Shift 或长按走 5px 粗调。
 */
function nudge(dx: number, dy: number, coarse = false) {
  const end = activeEnd.value;
  const point = end === 'from' ? from.value : to.value;
  if (!point) return;
  const step = coarse ? NUDGE_PX_COARSE : NUDGE_PX;
  const moved = clampToImage(
    { x: point.x + dx * step, y: point.y + dy * step },
    imageWidth.value,
    imageHeight.value,
  );
  if (end === 'from') from.value = moved;
  else to.value = moved;
  // 微调时放大镜盯着刚动的那一端，用户才能看清有没有压到参照物边缘
  magnifierAt.value = moved;
  markNudging();
  publish();
  draw();
  drawMagnifier();
}

function swapActiveEnd() {
  activeEnd.value = activeEnd.value === 'from' ? 'to' : 'from';
  const point = activeEnd.value === 'from' ? from.value : to.value;
  if (point) {
    magnifierAt.value = point;
    markNudging();
    draw();
    drawMagnifier();
  }
}

/** 桌面端方向键微调（手机用屏幕上的 ◀▲▼▶）。 */
function onKeyDown(event: KeyboardEvent) {
  if (!from.value || !to.value) return;
  const deltas: Record<string, [number, number]> = {
    ArrowLeft: [-1, 0],
    ArrowRight: [1, 0],
    ArrowUp: [0, -1],
    ArrowDown: [0, 1],
  };
  const delta = deltas[event.key];
  if (!delta) return;
  event.preventDefault(); // 别让方向键把页面滚走
  nudge(delta[0], delta[1], event.shiftKey);
}

/** 清空标定线（换参照物或重画）。父页面通过 ref 调。 */
function reset() {
  from.value = null;
  to.value = null;
  magnifierAt.value = null;
  emit('update:calibration', null);
  draw();
}

defineExpose({ reset });

async function load(source: string) {
  status.value = '正在加载照片…';
  const loaded = await new Promise<HTMLImageElement | null>((resolve) => {
    const element = new Image();
    element.onload = () => resolve(element);
    element.onerror = () => resolve(null);
    element.src = source;
  });
  if (!loaded) {
    status.value = '照片加载失败';
    return;
  }
  image = loaded;
  imageWidth.value = loaded.naturalWidth;
  imageHeight.value = loaded.naturalHeight;
  status.value = '';
  layout();
}

/** AI 结果变化时重建 mask 覆盖层（位图很小，重建成本可忽略）。 */
function rebuildMasks(result: MeasureResult | null | undefined) {
  maskCanvases = (result?.nails ?? []).map((nail) => {
    const size = nail.maskWidth;
    return maskToCanvas(decodeMaskBits(nail.maskBits, size), size);
  });
}

watch(
  () => props.source,
  (value) => {
    if (!value) return;
    // 换图（切手/重拍）后旧的原图坐标就失效了，先清线再加载，免得线画在新照片的错误位置
    reset();
    void load(value);
  },
);
watch(
  () => props.result,
  (value) => {
    rebuildMasks(value);
    draw();
  },
);
watch(() => props.knownMm, draw);

let observer: ResizeObserver | undefined;
/** 指针在画布外抬起时也要结束拖拽，否则会一直跟着鼠标。监听器要在卸载时摘掉。 */
function endDrag() {
  dragging.value = null;
}
onMounted(() => {
  if (props.source) void load(props.source);
  observer = new ResizeObserver(() => layout());
  if (viewport.value) observer.observe(viewport.value);
  window.addEventListener('pointerup', endDrag);
  window.addEventListener('pointercancel', endDrag);
  window.addEventListener('keydown', onKeyDown);
});
onBeforeUnmount(() => {
  observer?.disconnect();
  window.removeEventListener('pointerup', endDrag);
  window.removeEventListener('pointercancel', endDrag);
  window.removeEventListener('keydown', onKeyDown);
  if (nudgeTimer) window.clearTimeout(nudgeTimer);
  image = undefined;
  maskCanvases = [];
});
</script>
<template>
  <div class="wrap">
    <p class="hint">{{ hint }}</p>
    <!-- viewport 撑满卡片宽度、负责居中；frame 贴合画布（不留黑边），两者分工不能混 -->
    <div ref="viewport" class="viewport">
      <div class="frame">
        <canvas
          ref="canvas"
          class="canvas"
          @pointerdown="onPointerDown"
          @pointermove="onPointerMove"
          @pointerup="onPointerUp"
          :class="`cursor-${hoverMode}`"
        ></canvas>
        <!-- v-show 而非 v-if：canvas 必须一直存在，否则 pointerdown 那一帧
             drawMagnifier 还取不到它，放大镜会空一帧才出画面 -->
        <div v-show="magnifierVisible" class="magnifier" :style="magnifierStyle">
          <canvas ref="magnifierMirror"></canvas>
          <span class="zoom">{{ magnifierZoom }}x</span>
        </div>
      </div>
    </div>
    <!-- 微调条：手指拖到 1px 精度不现实，标定线短 2px 就是 0.3mm 的差 -->
    <div v-if="from && to" class="nudge">
      <button type="button" class="chip" @click="swapActiveEnd">
        微调{{ activeEnd === 'from' ? '起点' : '终点' }}
      </button>
      <button type="button" class="nudge-key" aria-label="向左 1 像素" @click="nudge(-1, 0)">◀</button>
      <button type="button" class="nudge-key" aria-label="向上 1 像素" @click="nudge(0, -1)">▲</button>
      <button type="button" class="nudge-key" aria-label="向下 1 像素" @click="nudge(0, 1)">▼</button>
      <button type="button" class="nudge-key" aria-label="向右 1 像素" @click="nudge(1, 0)">▶</button>
      <label class="snap">
        <input v-model="snapEnabled" type="checkbox" />
        自动对齐
      </label>
    </div>
  </div>
</template>
<style scoped>
.hint {
  margin: 0 0 6px;
  color: #9aa0a6;
  font-size: 12px;
}
/* 撑满卡片宽度并提供居中；可用宽度从它量，不能从 frame 量（frame 会随画布收缩，形成循环依赖） */
.viewport {
  display: flex;
  justify-content: center;
}
.frame {
  position: relative;
  overflow: hidden;
  background: #0e1013;
  border-radius: 8px;
}
.canvas {
  display: block;
  touch-action: none; /* §5.4：容器禁掉浏览器手势，手势全归自研交互 */
  cursor: crosshair;
}
.cursor-from,
.cursor-to {
  cursor: grab;
}
.cursor-line {
  cursor: move;
}
.magnifier {
  position: absolute;
  width: 132px;
  height: 132px;
  border: 2px solid rgb(127 212 168 / 70%);
  border-radius: 50%;
  overflow: hidden;
  pointer-events: none;
}
/* 位置由 magnifierStyle 按锚点算（跟手 + 夹在画面内），这里不再钉死方位 */
.magnifier canvas {
  display: block;
  border-radius: 50%;
}
.zoom {
  position: absolute;
  right: 8px;
  bottom: 6px;
  color: #7fd4a8;
  font-size: 11px;
}
.nudge {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
}
.chip {
  padding: 5px 12px;
  color: #e8e8e8;
  font-size: 12px;
  background: rgb(255 255 255 / 8%);
  border: 1px solid rgb(255 255 255 / 14%);
  border-radius: 999px;
  cursor: pointer;
}
.chip:hover {
  background: rgb(255 255 255 / 16%);
}
.nudge-key {
  width: 34px;
  height: 30px;
  color: #e8e8e8;
  font-size: 13px;
  background: rgb(255 255 255 / 8%);
  border: 1px solid rgb(255 255 255 / 14%);
  border-radius: 8px;
  cursor: pointer;
}
.nudge-key:active {
  background: rgb(255 255 255 / 22%);
}
.snap {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: #9aa0a6;
  font-size: 12px;
}
</style>