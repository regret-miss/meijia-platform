<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

import {
  clampMm,
  deltaFromSuggestion,
  MINOR_TICK_MM,
  readingParts,
  rulerTicks,
  rulerWindow,
  snapToStep,
  suggestionTarget,
  valueFromDrag,
} from './ruler';

/**
 * 现代刻度尺控件（§5.4"现代刻度尺"口径）：把尺子本身画出来，用户看着刻度对准，
 * 而不是在一个数字框里盲敲。
 *
 * <p>三条设计约束：
 * ① 大号读数在最显眼处（整数大、小数小一号），单位与"离 AI 建议差多少"贴在旁边；
 * ② 刻度条可拖，窗口跟着当前值滑动（像手里滑一把尺子），指示针基本停在中央；
 * ③ 键盘可操作（← → ±步进，Shift 走十倍），并暴露 role="slider" 的 aria 值。
 */
const props = defineProps<{
  /** 毫米文本（与十指表同口径：允许 1~2 位小数的字符串）。 */
  modelValue: string;
  min: number;
  max: number;
  /** 步进，默认 0.1mm。 */
  step?: number;
  label: string;
  /** AI 建议值（mm）：给出来就在尺子上标一根记号，并提供"跳到建议"。 */
  aiValue?: number | null;
  disabled?: boolean;
}>();
const emit = defineEmits<{ 'update:modelValue': [value: string] }>();

/** 刻度条高度（CSS px）：留给数字标签、主刻度与指示针。 */
const HEIGHT = 52;
/** 拖动判定阈值：小于它算点击，不改数值（避免手抖把数改掉）。 */
const DRAG_SLOP_PX = 3;

const step = computed(() => props.step ?? MINOR_TICK_MM);
const host = ref<HTMLElement>();
const canvas = ref<HTMLCanvasElement>();
const width = ref(0);
const dragging = ref(false);
/** 拖动起点：值 + 屏幕 x，位移按增量算（避免累积误差）。 */
const grab = ref<{ value: number; x: number } | null>(null);
const hover = ref(false);

/** 当前值：空或非法时从下限起步（与 sizes.ts 的 stepMillimeters 同口径）。 */
const value = computed(() => {
  const parsed = Number(props.modelValue.trim());
  return clampMm(Number.isFinite(parsed) ? parsed : props.min, props.min, props.max);
});
/** 可视窗口（以当前值居中、整体夹在 [min,max] 内）。 */
const view = computed(() => rulerWindow(value.value, props.min, props.max));
const pxPerMm = computed(() =>
  width.value > 0 ? width.value / (view.value.to - view.value.from) : 0,
);
const parts = computed(() => readingParts(value.value));
/**
 * AI 建议在尺子上的落点：记号、跳转目标、差值基准共用 `target`（吸附后的值），
 * 按钮文案用 `raw`（后端原值，可能是 6.85 这种尺上不存在的刻度）。
 * 三者若不统一，就会出现"跳到建议之后还显示差 0.05"的假告警。
 */
const aiTarget = computed(() => suggestionTarget(props.aiValue, props.min, props.max, step.value));
const delta = computed(() => deltaFromSuggestion(value.value, aiTarget.value?.target ?? null));
const suggestionInView = computed(() => {
  const target = aiTarget.value?.target;
  return target !== undefined && target >= view.value.from && target <= view.value.to;
});
const canJumpToSuggestion = computed(
  () => aiTarget.value !== null && aiTarget.value.target !== value.value,
);

function publish(next: number) {
  emit('update:modelValue', snapToStep(next, step.value).toFixed(1));
}

/** 步进一次（±step 或 ±10×step）。 */
function nudge(direction: number, coarse = false) {
  if (props.disabled) return;
  const size = step.value * (coarse ? 10 : 1);
  publish(clampMm(snapToStep(value.value + direction * size, step.value), props.min, props.max));
}

function jumpToSuggestion() {
  if (props.disabled || !aiTarget.value) return;
  publish(aiTarget.value.target);
}

function draw() {
  const target = canvas.value;
  if (!target || !width.value) return;
  const context = target.getContext('2d');
  if (!context) return;
  // 画布按物理像素铺满，避免 2x 屏上刻度发虚
  const ratio = Math.min(window.devicePixelRatio || 1, 2);
  target.width = Math.round(width.value * ratio);
  target.height = Math.round(HEIGHT * ratio);
  context.setTransform(ratio, 0, 0, ratio, 0, 0);
  context.clearRect(0, 0, width.value, HEIGHT);

  const perMm = pxPerMm.value;
  if (!(perMm > 0)) return;
  const baseline = HEIGHT - 2;
  context.strokeStyle = 'rgba(255, 255, 255, 0.16)';
  context.lineWidth = 1;
  context.beginPath();
  context.moveTo(0, baseline + 0.5);
  context.lineTo(width.value, baseline + 0.5);
  context.stroke();

  context.font = '10px system-ui, sans-serif';
  context.textAlign = 'center';
  for (const tick of rulerTicks(view.value, perMm)) {
    const height = tick.kind === 'major' ? 26 : tick.kind === 'medium' ? 15 : 9;
    context.strokeStyle =
      tick.kind === 'major' ? 'rgba(255, 255, 255, 0.5)' : 'rgba(255, 255, 255, 0.24)';
    context.beginPath();
    context.moveTo(tick.x + 0.5, baseline);
    context.lineTo(tick.x + 0.5, baseline - height);
    context.stroke();
    if (tick.kind === 'major') {
      context.fillStyle = 'rgba(255, 255, 255, 0.45)';
      context.fillText(String(Math.round(tick.mm)), tick.x, 12);
    }
  }

  // AI 建议记号：单独一根淡青竖线 + 顶部 "AI" 小标，让用户看见"还差多少"
  if (suggestionInView.value && aiTarget.value) {
    const x = (aiTarget.value.target - view.value.from) * perMm;
    context.strokeStyle = 'rgba(127, 212, 168, 0.5)';
    context.setLineDash([3, 3]);
    context.beginPath();
    context.moveTo(x + 0.5, 6);
    context.lineTo(x + 0.5, baseline);
    context.stroke();
    context.setLineDash([]);
    context.fillStyle = 'rgba(127, 212, 168, 0.75)';
    context.fillText('AI', x, 12);
  }

  // 当前值指示：贯穿竖线 + 顶部三角，颜色随拖动/悬停变化
  const x = (value.value - view.value.from) * perMm;
  const accent = dragging.value || hover.value ? '#d7c4a3' : '#e8e8e8';
  context.strokeStyle = accent;
  context.lineWidth = 1.5;
  context.beginPath();
  context.moveTo(x, 4);
  context.lineTo(x, baseline);
  context.stroke();
  context.fillStyle = accent;
  context.beginPath();
  context.moveTo(x - 5, 4);
  context.lineTo(x + 5, 4);
  context.lineTo(x, 11);
  context.closePath();
  context.fill();
}

/** 屏幕 x → 毫米（拖动与点击定位共用）。 */
function valueAt(clientX: number): number {
  const target = canvas.value;
  if (!target || !(pxPerMm.value > 0)) return value.value;
  const rect = target.getBoundingClientRect();
  const mm = view.value.from + (clientX - rect.left) / pxPerMm.value;
  return clampMm(snapToStep(mm, step.value), props.min, props.max);
}

function onPointerDown(event: PointerEvent) {
  if (props.disabled || !(pxPerMm.value > 0)) return;
  dragging.value = true;
  grab.value = { value: value.value, x: event.clientX };
  canvas.value?.setPointerCapture(event.pointerId);
}

function onPointerMove(event: PointerEvent) {
  if (props.disabled) return;
  const start = grab.value;
  if (!dragging.value || !start) return;
  // 拖动方向按滑块直觉：往右拖 = 数值变大
  const dx = event.clientX - start.x;
  const next = valueFromDrag(
    start.value,
    Math.abs(dx) < DRAG_SLOP_PX ? 0 : dx,
    pxPerMm.value,
    props.min,
    props.max,
    step.value,
  );
  publish(next);
}

function onPointerUp(event: PointerEvent) {
  if (!dragging.value) return;
  dragging.value = false;
  grab.value = null;
  canvas.value?.releasePointerCapture(event.pointerId);
}

function onKeyDown(event: KeyboardEvent) {
  if (props.disabled) return;
  const deltas: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1 };
  const direction = deltas[event.key];
  if (direction === undefined) return;
  event.preventDefault(); // 别让方向键把页面滚走
  nudge(direction, event.shiftKey);
}

let observer: ResizeObserver | undefined;

function measure() {
  const element = host.value;
  if (!element) return;
  const next = element.clientWidth || element.getBoundingClientRect().width;
  if (next && next !== width.value) width.value = next;
}

onMounted(() => {
  measure();
  observer = new ResizeObserver(() => measure());
  if (host.value) observer.observe(host.value);
});
onBeforeUnmount(() => {
  observer?.disconnect();
});

// flush: 'post' 保证画布已经量到宽度再画（mount 那一轮 width 从 0 变到实际值）
watch([width, value, () => props.aiValue, dragging, hover], draw, { flush: 'post' });
</script>

<template>
  <div ref="host" class="ruler" :class="{ disabled }">
    <div class="readout">
      <span class="name">{{ label }}</span>
      <span class="value">
        <b>{{ parts.integer }}</b><i>.{{ parts.fraction }}</i><em>mm</em>
      </span>
      <span v-if="delta !== null" class="delta" :class="{ exact: delta === 0 }">
        {{ delta === 0 ? '＝AI 建议' : `AI ${delta > 0 ? '+' : ''}${delta}` }}
      </span>
    </div>
    <div class="strip">
      <canvas
        ref="canvas"
        class="ticks"
        role="slider"
        tabindex="0"
        :aria-label="`${label}（毫米）`"
        :aria-valuemin="min"
        :aria-valuemax="max"
        :aria-valuenow="value"
        :aria-disabled="disabled"
        @pointerdown="onPointerDown"
        @pointermove="onPointerMove"
        @pointerup="onPointerUp"
        @pointercancel="onPointerUp"
        @pointerenter="hover = true"
        @pointerleave="hover = false"
        @keydown="onKeyDown"
      ></canvas>
    </div>
    <div class="steps">
      <button
        type="button"
        class="key"
        :disabled="disabled"
        :aria-label="`${label}减少 ${step} 毫米`"
        @click="nudge(-1)"
      >
        −{{ step }}
      </button>
      <button
        type="button"
        class="key"
        :disabled="disabled"
        :aria-label="`${label}减少 ${step * 10} 毫米`"
        @click="nudge(-1, true)"
      >
        −{{ step * 10 }}
      </button>
      <button
        v-if="canJumpToSuggestion"
        type="button"
        class="key jump"
        :disabled="disabled"
        @click="jumpToSuggestion"
      >
        跳到 AI {{ aiTarget?.raw }}
      </button>
      <button
        type="button"
        class="key"
        :disabled="disabled"
        :aria-label="`${label}增加 ${step * 10} 毫米`"
        @click="nudge(1, true)"
      >
        +{{ step * 10 }}
      </button>
      <button
        type="button"
        class="key"
        :disabled="disabled"
        :aria-label="`${label}增加 ${step} 毫米`"
        @click="nudge(1)"
      >
        +{{ step }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.ruler {
  padding: 8px 10px 10px;
  background: rgb(255 255 255 / 4%);
  border: 1px solid rgb(255 255 255 / 10%);
  border-radius: 12px;
}
.ruler.disabled {
  opacity: 0.55;
}
.readout {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 2px;
}
.name {
  color: #c8ccd2;
  font-size: 13px;
}
/* 大号读数：整数大、小数小一号、单位最轻——现代量测 UI 的排版层次 */
.value {
  color: #f4f1ea;
  font-variant-numeric: tabular-nums;
}
.value b {
  font-size: 26px;
  font-weight: 600;
  line-height: 1;
}
.value i {
  font-size: 17px;
  font-style: normal;
}
.value em {
  margin-left: 3px;
  color: #9aa0a6;
  font-size: 12px;
  font-style: normal;
}
.delta {
  margin-left: auto;
  color: #9aa0a6;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
.delta.exact {
  color: #7fd4a8;
}
.strip {
  height: 52px;
}
.ticks {
  display: block;
  width: 100%;
  height: 52px;
  touch-action: none; /* 拖动全归自研交互，别让浏览器当成页面滚动 */
  cursor: ew-resize;
}
.ticks:focus-visible {
  outline: 2px solid #d7c4a3;
  outline-offset: 2px;
}
.steps {
  display: flex;
  gap: 6px;
}
.key {
  padding: 5px 10px;
  color: #e8e8e8;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  background: rgb(255 255 255 / 8%);
  border: 1px solid rgb(255 255 255 / 14%);
  border-radius: 8px;
  cursor: pointer;
}
.key:hover:not(:disabled) {
  background: rgb(255 255 255 / 16%);
}
.key:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
.key.jump {
  margin-left: auto;
  color: #9fe6c4;
  border-color: rgb(127 212 168 / 40%);
}
</style>
