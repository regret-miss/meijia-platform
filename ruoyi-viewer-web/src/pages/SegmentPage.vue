<script setup lang="ts">
// 端侧分割验证页（方案 §9-5）：U-Net ONNX + ONNX Runtime Web（WASM）单张裁剪图出 mask。
// 只做「加载 → 裁一块指尖 → 出 mask → 报耗时」，AR-2 的 Alpha 贴合/坐标链在 /tryon 里再接。
import { onMounted, ref } from 'vue';

import { query } from '../query';
import { type CropRect, NailSegmenter, type SegmentResult, squareCrop } from '../tryon/segmenter';

const canvas = ref<HTMLCanvasElement>();
const status = ref('正在加载模型…');
const error = ref('');
const metrics = ref('');
let segmenter: NailSegmenter | undefined;
let image: HTMLImageElement | undefined;
let crop: CropRect | undefined;
let result: SegmentResult | undefined;
let scale = 1;

function errorText(value: unknown) {
  return value instanceof Error ? value.message : String(value);
}

function draw() {
  const element = canvas.value;
  if (!element || !image) return;
  const context = element.getContext('2d');
  if (!context) return;
  context.clearRect(0, 0, element.width, element.height);
  context.drawImage(image, 0, 0, element.width, element.height);
  if (!crop) return;

  if (result) {
    const maskCanvas = document.createElement('canvas');
    maskCanvas.width = result.size;
    maskCanvas.height = result.size;
    const maskContext = maskCanvas.getContext('2d');
    if (maskContext) {
      const pixels = maskContext.createImageData(result.size, result.size);
      for (let index = 0; index < result.mask.length; index += 1) {
        if (!result.mask[index]) continue;
        pixels.data[index * 4] = 255;
        pixels.data[index * 4 + 1] = 40;
        pixels.data[index * 4 + 2] = 40;
        pixels.data[index * 4 + 3] = 120;
      }
      maskContext.putImageData(pixels, 0, 0);
      context.imageSmoothingEnabled = true;
      context.drawImage(
        maskCanvas,
        crop.x * scale,
        crop.y * scale,
        crop.width * scale,
        crop.height * scale,
      );
    }
  }
  context.strokeStyle = '#0a84ff';
  context.lineWidth = 2;
  context.strokeRect(crop.x * scale, crop.y * scale, crop.width * scale, crop.height * scale);
}

async function run() {
  if (!segmenter || !image || !crop) return;
  status.value = '推理中…';
  error.value = '';
  const started = performance.now();
  try {
    result = await segmenter.segment(image, crop);
  } catch (reason) {
    error.value = `推理失败（${errorText(reason)}）`;
    status.value = '';
    return;
  }
  const total = performance.now() - started;
  const coverage = (result.positives / (result.size * result.size)) * 100;
  metrics.value = `后端 ${result.provider} | 裁剪 ${crop.width}×${crop.height}px → 256×256 | 推理 ${result.milliseconds.toFixed(
    0,
  )}ms（含取图 ${total.toFixed(0)}ms）| 前景占比 ${coverage.toFixed(1)}%`;
  status.value = '';
  draw();
}

async function loadImage(source: string) {
  const loaded = new Image();
  loaded.crossOrigin = 'anonymous';
  await new Promise<void>((resolve, reject) => {
    loaded.addEventListener('load', () => resolve(), { once: true });
    loaded.addEventListener('error', () => reject(new Error(`图片加载失败：${source}`)), {
      once: true,
    });
    loaded.src = source;
  });
  image = loaded;
  const element = canvas.value;
  if (element) {
    scale = Math.min(1, 720 / loaded.naturalWidth);
    element.width = Math.round(loaded.naturalWidth * scale);
    element.height = Math.round(loaded.naturalHeight * scale);
  }
  crop = squareCrop(loaded.naturalWidth, loaded.naturalHeight, loaded.naturalWidth / 2, loaded.naturalHeight / 2);
  draw();
  await run();
}

function pick(event: Event) {
  const file = (event.target as HTMLInputElement).files?.[0];
  if (file) void loadImage(URL.createObjectURL(file));
}

function place(event: MouseEvent) {
  const element = canvas.value;
  if (!element || !image) return;
  const bounds = element.getBoundingClientRect();
  crop = squareCrop(
    image.naturalWidth,
    image.naturalHeight,
    (event.clientX - bounds.left) / scale,
    (event.clientY - bounds.top) / scale,
  );
  void run();
}

onMounted(async () => {
  try {
    segmenter = await NailSegmenter.create();
  } catch (reason) {
    error.value = `模型加载失败（${errorText(reason)}）。先在 ruoyi-viewer-web 执行 pnpm run weights 拷贝模型与 ORT 运行时。`;
    status.value = '';
    return;
  }
  const source = query('src');
  if (source) {
    await loadImage(source);
  } else {
    status.value = '选一张照片，或带 ?src=<图片地址> 打开；点击画面可移动裁剪框';
  }
});
</script>
<template>
  <div class="page">
    <header>
      <h1>指甲分割端侧验证</h1>
      <p class="hint">U-Net（ONNX opset 17）+ ONNX Runtime Web（有 WebGPU 走 WebGPU，否则 WASM）；点击画面移动裁剪框并重跑</p>
    </header>
    <label class="picker">
      选择照片
      <input type="file" accept="image/*" @change="pick" />
    </label>
    <p v-if="metrics" class="metrics">{{ metrics }}</p>
    <p v-if="status" class="status">{{ status }}</p>
    <p v-if="error" class="failed">{{ error }}</p>
    <canvas ref="canvas" class="stage" @click="place"></canvas>
  </div>
</template>
<style scoped>
.page {
  box-sizing: border-box;
  min-height: 100vh;
  padding: 16px;
  color: #e8e8e8;
  background: #14161a;
  font-family: system-ui, sans-serif;
}
h1 {
  margin: 0 0 4px;
  font-size: 18px;
}
.hint,
.status {
  margin: 0 0 8px;
  color: #9aa0a6;
  font-size: 12px;
}
.metrics {
  margin: 0 0 8px;
  color: #7fd4a8;
  font-size: 12px;
}
.failed {
  margin: 0 0 8px;
  color: #ff6b6b;
  font-size: 12px;
}
.picker {
  display: inline-block;
  margin-bottom: 12px;
  font-size: 13px;
}
.stage {
  display: block;
  max-width: 100%;
  border-radius: 6px;
  background: #0b0c0e;
}
</style>