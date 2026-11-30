<script setup lang="ts">
import type { RegionPoint } from './source-region';

import type { SourceRegion } from '#/api/nail/experience';

import { computed, ref, watch } from 'vue';

import { Alert, Button, Space } from 'ant-design-vue';

import { normalizedPoint, regionBounds, regionError } from './source-region';

const props = defineProps<{ disabled?: boolean; src: string }>();
const emit = defineEmits<{
  refresh: [];
  'update:modelValue': [SourceRegion | undefined];
}>();
const stage = ref<HTMLDivElement>();
const points = ref<RegionPoint[]>([]);
const dimensions = ref({ width: 0, height: 0 });
const loaded = ref(false);
const failed = ref(false);
const confirmed = ref(false);
const zoom = ref(1);
const imageRevision = ref(0);
const cursor = ref<RegionPoint>([0.5, 0.5]);
let dragging: number | undefined;
const bounds = computed(() =>
  regionBounds(points.value, dimensions.value.width, dimensions.value.height),
);
const validation = computed(() =>
  regionError(points.value, dimensions.value.width, dimensions.value.height),
);
const vertices = computed(() =>
  points.value.map(([x, y]) => `${x * 1000},${y * 1000}`).join(' '),
);
const shade = computed(
  () =>
    `M0 0H1000V1000H0Z ${points.value.length >= 3 ? `M${points.value.map(([x, y]) => `${x * 1000} ${y * 1000}`).join('L')}Z` : ''}`,
);
const previewStyle = computed(() => {
  const b = bounds.value;
  if (!b || !b.width || !b.height) return {};
  return {
    width: `${(dimensions.value.width / b.width) * 100}%`,
    left: `${(-b.left / b.width) * 100}%`,
    top: `${(-b.top / b.height) * 100}%`,
    clipPath: `polygon(${points.value.map(([x, y]) => `${x * 100}% ${y * 100}%`).join(',')})`,
  };
});

function invalidate() {
  confirmed.value = false;
  emit('update:modelValue', undefined);
}
watch(
  () => props.src,
  () => {
    points.value = [];
    loaded.value = false;
    failed.value = false;
    dimensions.value = { width: 0, height: 0 };
    zoom.value = 1;
    dragging = undefined;
    invalidate();
  },
  { immediate: true },
);

function imageLoaded(event: Event) {
  const image = event.target as HTMLImageElement;
  dimensions.value = { width: image.naturalWidth, height: image.naturalHeight };
  loaded.value = image.naturalWidth > 0 && image.naturalHeight > 0;
}
function imageFailed() {
  loaded.value = false;
  failed.value = true;
  invalidate();
}
function refreshImage() {
  points.value = [];
  loaded.value = false;
  failed.value = false;
  imageRevision.value++;
  invalidate();
  emit('refresh');
}
function add(point: RegionPoint) {
  if (props.disabled || !loaded.value || points.value.length >= 128) return;
  points.value.push(point);
  cursor.value = point;
  invalidate();
}
function clickImage(event: MouseEvent) {
  if (!stage.value) return;
  const point = normalizedPoint(
    event.clientX,
    event.clientY,
    stage.value.getBoundingClientRect(),
  );
  if (point) add(point);
}
function movePoint(event: PointerEvent) {
  if (dragging === undefined || props.disabled || !stage.value) return;
  const point = normalizedPoint(
    event.clientX,
    event.clientY,
    stage.value.getBoundingClientRect(),
  );
  if (point) {
    points.value[dragging] = point;
    invalidate();
  }
}
function dragPoint(event: PointerEvent, index: number) {
  if (props.disabled) return;
  dragging = index;
  (event.currentTarget as HTMLElement).setPointerCapture(event.pointerId);
}
function endDrag(event: PointerEvent) {
  dragging = undefined;
  const target = event.currentTarget as HTMLElement;
  if (target.hasPointerCapture(event.pointerId))
    target.releasePointerCapture(event.pointerId);
}
function undo() {
  if (props.disabled) return;
  points.value.pop();
  invalidate();
}
function clear() {
  if (props.disabled) return;
  points.value = [];
  invalidate();
}
function keyMove(event: KeyboardEvent, index?: number) {
  if (props.disabled || !loaded.value) return;
  const point = index === undefined ? cursor.value : points.value[index];
  if (!point) return;
  const arrows: Record<string, RegionPoint> = {
    ArrowLeft: [-1, 0],
    ArrowRight: [1, 0],
    ArrowUp: [0, -1],
    ArrowDown: [0, 1],
  };
  const delta = arrows[event.key];
  if (delta) {
    event.preventDefault();
    const step = event.shiftKey ? 10 : 1;
    const moved: RegionPoint = [
      Math.max(
        0,
        Math.min(1, point[0] + (delta[0] * step) / dimensions.value.width),
      ),
      Math.max(
        0,
        Math.min(1, point[1] + (delta[1] * step) / dimensions.value.height),
      ),
    ];
    if (index === undefined) cursor.value = moved;
    else {
      points.value[index] = moved;
      invalidate();
    }
  } else if (
    (event.key === 'Enter' || event.key === ' ') &&
    index === undefined
  ) {
    event.preventDefault();
    add([...cursor.value]);
  } else if (
    (event.key === 'Delete' || event.key === 'Backspace') &&
    index !== undefined
  ) {
    event.preventDefault();
    points.value.splice(index, 1);
    invalidate();
  }
}
function confirm() {
  if (props.disabled || !loaded.value || validation.value) return;
  confirmed.value = true;
  emit('update:modelValue', {
    confirmed: true,
    points: points.value.map(([x, y]) => [x, y]),
  });
}
</script>

<template>
  <section class="region-editor" aria-label="单甲圈选">
    <div class="region-editor__intro">
      <h4>沿甲面圈选一枚甲片</h4>
      <p>
        依次点击甲面边缘，拖动轮廓点微调。选区只保留一枚完整甲面，避开皮肤和相邻甲片。
      </p>
    </div>
    <Alert
      v-if="failed"
      type="error"
      message="设计图加载失败，请刷新已采纳设计后重试。"
      show-icon
    >
      <template #action>
        <Button size="small" :disabled="disabled" @click="refreshImage">
          重新加载设计图
        </Button>
      </template>
    </Alert>
    <p v-else-if="!loaded" role="status">正在加载设计原图…</p>
    <div v-show="loaded" class="region-editor__layout">
      <div>
        <div class="region-editor__tools">
          <Space wrap>
            <Button :disabled="disabled || points.length === 0" @click="undo">
              撤销最后一点
            </Button>
            <Button :disabled="disabled || points.length === 0" @click="clear">
              重新圈选
            </Button>
          </Space>
          <label class="region-editor__zoom">
            放大
            <input
              v-model.number="zoom"
              type="range"
              min="1"
              max="3"
              step="0.25"
              :disabled="disabled"
              aria-label="图片放大倍数"
            />
            <output>{{ zoom }}×</output>
          </label>
        </div>
        <div class="region-editor__viewport">
          <div
            ref="stage"
            class="region-editor__stage"
            :style="{ width: `${zoom * 100}%` }"
            tabindex="0"
            role="group"
            aria-label="甲片轮廓画布，方向键移动光标，回车添加点"
            @click="clickImage"
            @keydown="keyMove($event)"
          >
            <img
              :key="`${src}:${imageRevision}`"
              :src="src"
              alt="待圈选的已采纳设计原图"
              draggable="false"
              @load="imageLoaded"
              @error="imageFailed"
            />
            <svg
              viewBox="0 0 1000 1000"
              preserveAspectRatio="none"
              aria-hidden="true"
            >
              <path :d="shade" fill="rgba(0,0,0,.38)" fill-rule="evenodd" />
              <polyline
                :points="vertices"
                fill="none"
                stroke="white"
                stroke-width="2"
                vector-effect="non-scaling-stroke"
              />
              <polygon
                v-if="points.length >= 3"
                :points="vertices"
                fill="none"
                stroke="var(--nail-accent)"
                stroke-width="2"
                vector-effect="non-scaling-stroke"
              />
            </svg>
            <span
              class="region-editor__cursor"
              :style="{
                left: `${cursor[0] * 100}%`,
                top: `${cursor[1] * 100}%`,
              }"
              aria-hidden="true"
            ></span>
            <button
              v-for="(point, index) in points"
              :key="index"
              type="button"
              class="region-editor__point"
              :style="{ left: `${point[0] * 100}%`, top: `${point[1] * 100}%` }"
              :disabled="disabled"
              :aria-label="`轮廓点 ${index + 1}，方向键微调，Delete 删除`"
              @click.stop
              @pointerdown.stop="dragPoint($event, index)"
              @pointermove="movePoint"
              @pointerup="endDrag"
              @pointercancel="endDrag"
              @keydown.stop="keyMove($event, index)"
            >
              {{ index + 1 }}
            </button>
          </div>
        </div>
        <p class="region-editor__help">
          放大后滚动查看图片。键盘可用方向键定位、回车加点；聚焦轮廓点后方向键微调，Shift
          加速。
        </p>
      </div>
      <div class="region-editor__result">
        <h4>选区预览</h4>
        <div
          v-if="points.length >= 3 && bounds?.width && bounds?.height"
          class="region-editor__preview"
          :style="{
            aspectRatio: `${bounds.width} / ${bounds.height}`,
            width: `min(100%, ${(320 * bounds.width) / bounds.height}px)`,
          }"
        >
          <img
            :src="src"
            :style="previewStyle"
            alt="仅保留人工圈选甲面的预览"
            draggable="false"
          />
        </div>
        <p v-else class="region-editor__empty">
          圈选后，在这里检查甲面是否完整。
        </p>
        <p v-if="bounds" class="region-editor__size">
          原图选区 {{ bounds.width }} × {{ bounds.height }} px ·
          {{ points.length }} 个点
        </p>
        <p
          class="region-editor__feedback"
          :class="{ 'region-editor__feedback--ok': confirmed }"
          role="status"
        >
          {{
            confirmed
              ? '选区已确认，可以生成 3D。调整轮廓后需要重新确认。'
              : validation || '请检查预览中没有皮肤或其他甲片，再确认选区。'
          }}
        </p>
        <Button
          type="primary"
          :disabled="disabled || !loaded || !!validation || confirmed"
          @click="confirm"
        >
          {{ confirmed ? '选区已确认' : '确认使用此甲片' }}
        </Button>
        <p class="region-editor__help">
          上手照的透视与遮挡会影响展示；优先使用正面、无遮挡的甲片图。
        </p>
      </div>
    </div>
  </section>
</template>

<style scoped>
.region-editor {
  margin-top: var(--nail-space-4);
  color: var(--nail-text);
}
.region-editor h4 {
  margin: 0 0 var(--nail-space-2);
  font-weight: 600;
}
.region-editor p {
  margin: 0 0 var(--nail-space-3);
}
.region-editor__intro p,
.region-editor__help {
  color: var(--nail-text-secondary);
  font-size: var(--nail-font-sm);
  line-height: 1.7;
}
.region-editor__layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(220px, 280px);
  gap: var(--nail-space-6);
  margin-top: var(--nail-space-4);
}
.region-editor__tools {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--nail-space-3);
  margin-bottom: var(--nail-space-3);
}
.region-editor__zoom {
  display: flex;
  gap: var(--nail-space-2);
  align-items: center;
  font-size: var(--nail-font-sm);
}
.region-editor__zoom input {
  width: 96px;
  accent-color: var(--nail-accent);
}
.region-editor__zoom output {
  min-width: 3em;
  font-variant-numeric: tabular-nums;
}
.region-editor__viewport {
  max-height: 480px;
  overflow: auto;
  border: 1px solid var(--nail-border);
  background: var(--nail-surface-sunken);
}
.region-editor__stage {
  position: relative;
  cursor: crosshair;
}
.region-editor__stage > img {
  display: block;
  width: 100%;
  height: auto;
  user-select: none;
}
.region-editor__stage svg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}
.region-editor__point {
  position: absolute;
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border: 2px solid white;
  border-radius: 50%;
  color: white;
  background: var(--nail-accent-strong);
  font-size: 11px;
  transform: translate(-50%, -50%);
  cursor: grab;
  touch-action: none;
}
.region-editor__point:active {
  cursor: grabbing;
}
.region-editor__stage:focus-visible,
.region-editor__point:focus-visible {
  outline: 3px solid var(--nail-accent);
  outline-offset: 2px;
}
.region-editor__cursor {
  position: absolute;
  width: 12px;
  height: 12px;
  border: 2px solid white;
  box-shadow: 0 0 0 1px black;
  transform: translate(-50%, -50%);
  opacity: 0;
  pointer-events: none;
}
.region-editor__stage:focus-visible .region-editor__cursor {
  opacity: 1;
}
.region-editor__help {
  margin-top: var(--nail-space-3) !important;
}
.region-editor__preview {
  position: relative;
  max-width: 100%;
  max-height: 320px;
  overflow: hidden;
  border: 1px solid var(--nail-border);
  background-color: var(--nail-surface);
  background-image: conic-gradient(
    var(--nail-split) 25%,
    transparent 0 50%,
    var(--nail-split) 0 75%,
    transparent 0
  );
  background-size: 16px 16px;
}
.region-editor__preview img {
  position: absolute;
  max-width: none;
  height: auto;
}
.region-editor__empty {
  padding: var(--nail-space-6) 0;
  color: var(--nail-text-secondary);
}
.region-editor__size {
  margin-top: var(--nail-space-3) !important;
  color: var(--nail-text-secondary);
  font-variant-numeric: tabular-nums;
}
.region-editor__feedback {
  font-size: var(--nail-font-base);
  line-height: 1.7;
}
.region-editor__feedback--ok {
  color: var(--nail-ok);
}
@media (max-width: 760px) {
  .region-editor__layout {
    grid-template-columns: minmax(0, 1fr);
  }
  .region-editor__preview {
    max-width: 220px;
  }
}
</style>
