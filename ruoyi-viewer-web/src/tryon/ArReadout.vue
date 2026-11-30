<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

import { rulerTicks, rulerWindow } from '../measure/ruler';

/**
 * AR 实时读数面板（方案 §5.2 FAST 档）：沿用测量页那把尺子的视觉语言，
 * 但**只读**——实时值逐帧变，能拖会让人误以为可以手工调。
 *
 * <p>刻度条上除了当前值指示，还画一条"抖动带"（最近读数的极差）：这是 AR 测量最该让用户看见的东西——
 * 数字在跳的时候，用户需要知道"现在这个数能信到多少"，而不是盯着一串变化的数字猜。
 */
const props = defineProps<{
  label: string;
  /** 当前读数（mm）；null 表示这一刻不该出数（未标定或比例越界）。 */
  valueMm: number | null;
  /** 最近读数极差（mm），画成抖动带。 */
  spreadMm: number;
  /** 极差的一半，即 ±多少 mm。 */
  hint: string;
  min: number;
  max: number;
}>();

const host = ref<HTMLElement>();
const canvas = ref<HTMLCanvasElement>();
const width = ref(0);

const HEIGHT = 44;
/** 抖动带最窄也要有 0.2mm，否则稳的时候看起来像没有带子（会让人以为坏了）。 */
const MIN_BAND_MM = 0.2;

const value = computed(() =>
  props.valueMm === null ? null : Math.min(Math.max(props.valueMm, props.min), props.max),
);
const view = computed(() => rulerWindow(value.value ?? (props.min + props.max) / 2, props.min, props.max));
const pxPerMm = computed(() =>
  width.value > 0 ? width.value / (view.value.to - view.value.from) : 0,
);
const parts = computed(() => {
  const current = value.value;
  if (current === null) return { integer: '—', fraction: '' };
  const text = current.toFixed(1);
  const [integer, fraction = '0'] = text.split('.');
  return { integer: integer ?? '0', fraction };
});

function draw() {
  const target = canvas.value;
  if (!target || !width.value) return;
  const context = target.getContext('2d');
  if (!context) return;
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

  context.font = '9px system-ui, sans-serif';
  context.textAlign = 'center';
  for (const tick of rulerTicks(view.value, perMm)) {
    const height = tick.kind === 'major' ? 18 : tick.kind === 'medium' ? 11 : 7;
    context.strokeStyle =
      tick.kind === 'major' ? 'rgba(255, 255, 255, 0.42)' : 'rgba(255, 255, 255, 0.2)';
    context.beginPath();
    context.moveTo(tick.x + 0.5, baseline);
    context.lineTo(tick.x + 0.5, baseline - height);
    context.stroke();
    if (tick.kind === 'major') {
      context.fillStyle = 'rgba(255, 255, 255, 0.4)';
      context.fillText(String(Math.round(tick.mm)), tick.x, 10);
    }
  }

  const current = value.value;
  if (current === null) return;
  // 抖动带：最近读数的极差。稳的时候也有一个最窄宽度，用户才知道"带子窄=稳"
  const bandMm = Math.max(props.spreadMm, MIN_BAND_MM);
  const centerX = (current - view.value.from) * perMm;
  const halfPx = (bandMm / 2) * perMm;
  context.fillStyle = 'rgba(215, 196, 163, 0.22)';
  context.fillRect(centerX - halfPx, 12, halfPx * 2, baseline - 12);

  context.strokeStyle = '#d7c4a3';
  context.lineWidth = 1.5;
  context.beginPath();
  context.moveTo(centerX, 4);
  context.lineTo(centerX, baseline);
  context.stroke();
  context.fillStyle = '#d7c4a3';
  context.beginPath();
  context.moveTo(centerX - 5, 4);
  context.lineTo(centerX + 5, 4);
  context.lineTo(centerX, 11);
  context.closePath();
  context.fill();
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
onBeforeUnmount(() => observer?.disconnect());
watch([width, value, () => props.spreadMm], draw, { flush: 'post' });
</script>

<template>
  <div ref="host" class="ar-readout">
    <div class="head">
      <span class="name">{{ label }}</span>
      <!-- 口径必须写在脸上：这是端侧预估，不是后端那套 ±1mm 的高精度链 -->
      <span class="badge">参考值 · 预估</span>
    </div>
    <div class="reading">
      <b>{{ parts.integer }}</b><i v-if="parts.fraction">.{{ parts.fraction }}</i><em>mm</em>
      <span class="hint">{{ hint }}</span>
    </div>
    <canvas ref="canvas" class="ticks"></canvas>
  </div>
</template>

<style scoped>
.ar-readout {
  padding: 8px 10px 6px;
  background: rgba(20, 22, 26, 0.82);
  border: 1px solid rgb(255 255 255 / 12%);
  border-radius: 12px;
  backdrop-filter: blur(6px);
}
.head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.name {
  color: #c8ccd2;
  font-size: 12px;
}
.badge {
  margin-left: auto;
  padding: 1px 6px;
  color: #ffd479;
  font-size: 10px;
  border: 1px solid rgb(255 212 121 / 35%);
  border-radius: 999px;
}
.reading {
  display: flex;
  align-items: baseline;
  gap: 4px;
  color: #f4f1ea;
  font-variant-numeric: tabular-nums;
}
.reading b {
  font-size: 28px;
  font-weight: 600;
  line-height: 1.1;
}
.reading i {
  font-size: 17px;
  font-style: normal;
}
.reading em {
  color: #9aa0a6;
  font-size: 12px;
  font-style: normal;
}
.hint {
  margin-left: auto;
  color: #9aa0a6;
  font-size: 11px;
}
.ticks {
  display: block;
  width: 100%;
  height: 44px;
}
</style>
