<script setup lang="ts">
import type { BaseModel, FinishPreset, ViewerManifest, XrMode } from '@nail/experience-viewer';

import { computed, onBeforeUnmount, onMounted, ref } from 'vue';

import {
  deviceQuality,
  DISCLAIMER,
  FINISH_LABELS,
  FINISH_PRESETS,
  MODEL_LABELS,
  NAIL_PROFILES,
  NailViewer,
  OrientationController,
  nailSurface,
} from '@nail/experience-viewer';

import { fetchManifest } from '../api/experience';
import { track, useWebviewBridge } from '../bridge';
import { query } from '../query';

/** WebXR 两种会话模式（方案 §2.9）：头显沉浸式 VR / 手机 AR 取景器。 */
const XR_MODES: XrMode[] = ['immersive-vr', 'immersive-ar'];

const host = ref<HTMLElement>();
const failed = ref('');
const notice = ref('');
const loading = ref(true);
const designLoading = ref(false);
const designError = ref('');
const capturing = ref(false);
const gyroPending = ref(false);
const xrPending = ref(false);
const poster = ref('');
const posterVisible = ref(false);
const posterFailed = ref(false);
const disclaimer = ref(DISCLAIMER);
const finish = ref<FinishPreset>('GLOSS');
const reliefAvailable = ref(true);
const gyro = ref(false);
const gyroAvailable = ref(false);
const auto = ref(false);
const xrModes = ref<XrMode[]>([]);
/** 小程序 web-view 里的桥：有它才出"去下单"（浏览器直达没有原生页可跳）。 */
const { bridge, goOrder } = useWebviewBridge();
let viewer: NailViewer | undefined;
let modelRevision = 0;
let manifestRequest: AbortController | undefined;
const assetId = query('assetId');
const ready = computed(() => !loading.value && !failed.value);
const showingPoster = computed(() => posterVisible.value && !!poster.value && !posterFailed.value);
const interactive = computed(() => ready.value && !showingPoster.value);

/** §2.7 的短、中、长首批参考款；其他兼容 ID 留在底层，待实物轮廓验收后再开放。 */
const DAILY_MODELS = [
  'SQUARE_SHORT', 'OVAL_MEDIUM', 'SQUARE_LONG', 'OVAL_LONG',
  'SQUARE_SLENDER_LONG', 'OVAL_SLENDER_LONG',
] as const satisfies readonly BaseModel[];
const baseModel = ref<BaseModel>('SQUARE_SHORT');
const modelOptions = DAILY_MODELS.map((value) => {
  const surface = nailSurface(NAIL_PROFILES[value]);
  const ys = Array.from(surface.perimeter, (index) => surface.positions[index * 3 + 1]);
  const centerY = (Math.min(...ys) + Math.max(...ys)) / 2;
  const scale = 46 / Math.max(1, Math.max(...ys) - Math.min(...ys));
  const outline = Array.from(surface.perimeter, (index) => {
    const x = 24 + surface.positions[index * 3] * scale;
    const y = 32 - (surface.positions[index * 3 + 1] - centerY) * scale;
    return `${x.toFixed(1)},${y.toFixed(1)}`;
  }).join(' ');
  return { label: MODEL_LABELS[value], value, outline };
});
/** 是不是在展示程序化甲面（清单没有可用资产时它是唯一内容，也决定文案口径）。 */
const usingBuiltIn = ref(true);

function pickModel(value: BaseModel) {
  if (!viewer || !ready.value) return;
  // 用户选型优先于尚未返回的清单和 GLB，避免迟到的设计模型覆盖选择。
  modelRevision++;
  manifestRequest?.abort();
  designLoading.value = false;
  posterVisible.value = false;
  designError.value = '';
  viewer.setBuiltInModel(value);
  baseModel.value = value;
  usingBuiltIn.value = true;
  reliefAvailable.value = true;
  void track('viewer3d.model', { model: value });
}

/** 质感预设与 §2.6 的参数同源（FINISH_PRESETS），标签也由包提供，宿主不自造文案。 */
const finishOptions = (Object.keys(FINISH_PRESETS) as FinishPreset[]).map((value) => ({
  label: FINISH_LABELS[value],
  value,
}));

/** 设备是否具备体感能力（iOS 需授权，属运行期行为；此处只判断是否支持）。 */
const gyroSupported = OrientationController.supported();

// AR 试戴入口：把当前查询串原样带过去（token/manifest/assetId 都由小程序壳经 URL 传入，§11.7 E），
// /tryon 按 assetId 现取清单加载同一设计，保留 modelUrl 的旧链接兼容。
const tryonHref = `${import.meta.env.BASE_URL}tryon${window.location.search}`;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : String(error);
}

function pickFinish(value: FinishPreset) {
  if (!viewer || !interactive.value) return;
  if (value === 'RELIEF' && !reliefAvailable.value) return;
  viewer.setFinishPreset(value);
  finish.value = value;
}

function toggleAuto() {
  if (!viewer || !interactive.value) return;
  auto.value = !auto.value;
  viewer.setAutoRotate(auto.value);
}

async function toggleGyro() {
  if (!viewer || !interactive.value || gyroPending.value) return;
  const instance = viewer;
  notice.value = '';
  if (gyro.value) {
    viewer.stopGyro();
    gyro.value = false;
    return;
  }
  try {
    gyroPending.value = true;
    await instance.startGyro();
    if (viewer === instance && ready.value) gyro.value = true;
  } catch (error) {
    // 权限被拒/无传感器：抛的是 OrientationController 的中文原因，原样透出
    gyro.value = false;
    notice.value = errorText(error);
  } finally {
    gyroPending.value = false;
  }
}

async function enterXr(mode: XrMode) {
  if (!viewer || !interactive.value || xrPending.value) return;
  notice.value = '';
  try {
    xrPending.value = true;
    await viewer.enterXR(mode);
  } catch (error) {
    notice.value = errorText(error);
  } finally {
    xrPending.value = false;
  }
}

/** 截图下载：站点里没有 admin-web 那套 utils，用最小的 object URL 方案。 */
function saveBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = filename;
  anchor.click();
  URL.revokeObjectURL(url);
}

async function capture() {
  if (!viewer || !interactive.value || capturing.value) return;
  notice.value = '';
  try {
    capturing.value = true;
    saveBlob(await viewer.screenshot(), `${query('assetId') || 'nail'}.png`);
    notice.value = '截图已生成，请在浏览器下载中查看。';
  } catch (error) {
    notice.value = errorText(error);
  } finally {
    capturing.value = false;
  }
}

/** WebXR 能力探测：逐个模式探，探到哪个才出哪个按钮（方案 §2.9 的"按位展示入口"）。 */
async function probeXr(manifest: ViewerManifest, instance: NailViewer, revision: number) {
  if (!manifest.modes.webxr) return;
  const available: XrMode[] = [];
  for (const mode of XR_MODES) {
    if (await instance.supportsXR(mode)) available.push(mode);
  }
  if (viewer === instance && revision === modelRevision && ready.value) xrModes.value = available;
}

async function loadDesign() {
  if (!viewer || !assetId || !ready.value || designLoading.value) return;
  const instance = viewer;
  const revision = ++modelRevision;
  manifestRequest?.abort();
  const controller = new AbortController();
  manifestRequest = controller;
  designLoading.value = true;
  designError.value = '';
  gyroAvailable.value = false;
  xrModes.value = [];
  try {
    const manifest = await fetchManifest(assetId, controller.signal);
    if (viewer !== instance || revision !== modelRevision || !ready.value) return;
    poster.value = manifest.posterUrl;
    posterFailed.value = false;
    // §11.7 C：清单到达先显原图，STANDARD/LITE 均失败时继续保留原图。
    posterVisible.value = usingBuiltIn.value;
    if (showingPoster.value) {
      instance.stopGyro();
      instance.setAutoRotate(false);
      gyro.value = false;
      auto.value = false;
    }
    if (manifest.disclaimer) disclaimer.value = manifest.disclaimer;
    gyroAvailable.value = manifest.modes.gyro && gyroSupported;
    void probeXr(manifest, instance, revision).catch(() => {
      if (viewer === instance && revision === modelRevision) xrModes.value = [];
    });
    if (revision !== modelRevision) return;
    const quality = deviceQuality();
    const loaded = await instance.load(manifest, quality);
    if (viewer !== instance || revision !== modelRevision || !ready.value) return;
    // load() 在用户切换甲型后会返回 false；这不代表设计模型加载成功。
    if (loaded) {
      usingBuiltIn.value = false;
      reliefAvailable.value = instance.hasReliefDetail();
      if (!reliefAvailable.value && finish.value === 'RELIEF') {
        finish.value = 'GLOSS';
        instance.setFinishPreset('GLOSS');
        notice.value = '该设计未附带浮雕贴图，已显示亮面质感。';
      }
      posterVisible.value = false;
      void track('viewer3d.loaded', { assetId, quality, builtIn: false });
    }
  } catch (error) {
    if (viewer !== instance || revision !== modelRevision) return;
    designError.value = errorText(error);
  } finally {
    if (viewer === instance && revision === modelRevision) designLoading.value = false;
  }
}

function boot() {
  manifestRequest?.abort();
  viewer?.dispose();
  viewer = undefined;
  modelRevision++;
  loading.value = true;
  failed.value = '';
  notice.value = '';
  designError.value = '';
  designLoading.value = false;
  posterFailed.value = false;
  posterVisible.value = !!poster.value;
  gyro.value = false;
  auto.value = false;
  gyroAvailable.value = false;
  xrModes.value = [];
  if (!assetId) {
    failed.value = '缺少 assetId 参数，请从选款页重新进入';
    loading.value = false;
    return;
  }
  if (!host.value) return;
  try {
    const instance = new NailViewer(host.value, {
      basisPath: `${import.meta.env.BASE_URL}basis/`,
      onContextLost: () => {
        modelRevision++;
        manifestRequest?.abort();
        designLoading.value = false;
        posterVisible.value = true;
        failed.value = '3D 显示已暂停，请重新加载预览';
        gyro.value = false;
        auto.value = false;
      },
      onGyroStopped: (reason) => {
        // 传感器超时/页面隐藏时 viewer 会主动停下，按钮状态要跟着回到关闭
        gyro.value = false;
        notice.value = reason;
      },
    });
    viewer = instance;
    // ?probe=1 把实例挂到 window（dev/自动化用）：三维场景没法从 DOM 断言，
    // 而 WebGL 画布在 preserveDrawingBuffer=false 下合成后就读不到像素了
    // （实测 readPixels 恒为 0）。探针要验"几何真的换了"只能问场景本身。
    if (query('probe') === '1') {
      (window as Window & { __nailViewer?: NailViewer }).__nailViewer = instance;
    }
    // 清单到达前先展示基础甲面；清单到达后按 §11.7 C 显示原图并加载设计模型。
    instance.setBuiltInModel(baseModel.value);
    instance.setFinishPreset(finish.value);
    usingBuiltIn.value = true;
    reliefAvailable.value = true;
    loading.value = false;
    void loadDesign();
  } catch (error) {
    failed.value = `3D 初始化失败（${errorText(error)}）`;
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  void boot();
});
onBeforeUnmount(() => {
  modelRevision++;
  manifestRequest?.abort();
  viewer?.dispose();
  const probeWindow = window as Window & { __nailViewer?: NailViewer };
  if (probeWindow.__nailViewer === viewer) delete probeWindow.__nailViewer;
  viewer = undefined;
});
</script>
<template>
  <main class="stage">
    <header class="page-header">
      <span class="brand">湖湘非遗<span class="brand-divider" aria-hidden="true"></span>定制穿戴甲</span>
      <span class="page-label">3D 展示</span>
    </header>
    <div class="workspace">
      <section class="preview" aria-label="穿戴甲立体预览">
        <div class="preview-heading">
          <span class="preview-label">{{ showingPoster ? '设计原图' : usingBuiltIn ? '甲型预览' : '设计模型' }}</span>
          <span v-if="ready" class="preview-status" role="status">
            {{ designLoading ? '正在加载设计模型…' : showingPoster ? '原图预览' : '可交互预览' }}
          </span>
        </div>
        <div class="viewport">
          <div ref="host" class="canvas" :class="{ ready: interactive }" :aria-busy="loading || designLoading" :aria-hidden="showingPoster"></div>
          <img v-if="showingPoster" :key="poster" class="poster" :src="poster" alt="设计原图（静态预览）" @error="posterFailed = true" />
          <div v-if="(loading || failed) && !showingPoster" class="viewport-message">
            <template v-if="failed">
              <h2>暂时无法展示 3D</h2>
              <p role="alert">{{ failed }}</p>
              <button v-if="assetId" type="button" class="button" @click="boot">重新加载预览</button>
            </template>
            <p v-else role="status">正在准备立体预览…</p>
          </div>
        </div>
        <div class="preview-footer">
          <div aria-live="polite">
            <strong>{{ showingPoster ? '当前设计原图' : usingBuiltIn ? MODEL_LABELS[baseModel] : '当前设计' }}</strong>
            <span>{{ showingPoster ? '静态图片，不代表 3D 加载成功' : `${FINISH_LABELS[finish]}质感` }}</span>
          </div>
          <p v-if="interactive">拖动旋转 · 双指或滚轮缩放</p>
        </div>
      </section>
      <aside class="controls" aria-labelledby="viewer-title">
        <div class="intro">
          <h1 id="viewer-title">从每个角度，<br />看见指尖细节。</h1>
          <p>挑选甲型，切换质感，再试试戴在手上的效果。</p>
        </div>
        <section class="control-section" aria-labelledby="model-title">
          <div class="section-heading">
            <h2 id="model-title">甲型</h2>
            <span>{{ modelOptions.length }} 款短 · 中 · 长甲型</span>
          </div>
          <div class="model-options" role="group" aria-label="甲型">
            <button
              v-for="option in modelOptions" :key="option.value" type="button" class="option"
              :class="{ active: usingBuiltIn && !showingPoster && option.value === baseModel }"
              :aria-pressed="usingBuiltIn && !showingPoster && option.value === baseModel" :disabled="!ready"
              @click="pickModel(option.value)"
            >
              <svg class="model-outline" viewBox="0 0 48 64" aria-hidden="true"><polygon :points="option.outline" /></svg>
              <span>{{ option.label }}</span>
            </button>
          </div>
          <p class="hint">甲型为实物参考的视觉预览，不代表选码尺寸。切换后展示基础甲面，不包含原设计的纹样。</p>
          <button
            v-if="assetId && (usingBuiltIn || designError) && ready" type="button" class="text-button"
            :disabled="designLoading" @click="loadDesign"
          >{{ designLoading ? '正在加载设计模型…' : designError ? '重试设计模型' : '查看设计模型' }}</button>
        </section>
        <section class="control-section" aria-labelledby="finish-title">
          <div class="section-heading"><h2 id="finish-title">质感</h2></div>
          <div class="finish-options" role="group" aria-label="质感预设">
            <button
              v-for="option in finishOptions" :key="option.value" type="button" class="option finish-option"
              :class="{ active: option.value === finish }" :aria-pressed="option.value === finish"
              :disabled="!interactive || (option.value === 'RELIEF' && !reliefAvailable)" @click="pickFinish(option.value)"
            >
              <span class="finish-swatch" :class="option.value.toLowerCase()" aria-hidden="true"></span>
              {{ option.label }}
            </button>
          </div>
          <p v-if="!reliefAvailable" class="hint">该设计未附带浮雕贴图；选择上方甲型可查看示例雕花。</p>
          <p v-else-if="finish === 'RELIEF'" class="hint">{{ usingBuiltIn ? '示例雕花：用于展示浮雕质感，不是当前设计的雕花图案。' : '正在展示设计模型附带的起伏纹理。' }}</p>
          <p v-else-if="usingBuiltIn" class="hint">统一豆沙色样片，用于对比质感。拖动甲片可观察高光与细闪。</p>
        </section>
        <section class="control-section" aria-labelledby="view-title">
          <div class="section-heading"><h2 id="view-title">展示方式</h2></div>
          <div class="actions">
            <button type="button" class="button" :aria-pressed="auto" :disabled="!interactive" @click="toggleAuto">
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 7v5h-5M4 17v-5h5M5.5 7a7 7 0 0 1 12-1L20 9M4 15l2.5 3a7 7 0 0 0 12-1" /></svg>
              {{ auto ? '停止旋转' : '自动旋转' }}
            </button>
            <button type="button" class="button" :disabled="!interactive || capturing" @click="capture">
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 6l1-2h6l1 2h4v14H4V6Z" /><circle cx="12" cy="12" r="3" /></svg>
              {{ capturing ? '正在截图…' : '保存截图' }}
            </button>
            <button v-if="gyroAvailable" type="button" class="button" :aria-pressed="gyro" :disabled="!interactive || gyroPending" @click="toggleGyro">
              {{ gyroPending ? '正在开启体感…' : gyro ? '关闭体感' : '体感旋转' }}
            </button>
            <button v-if="xrModes.includes('immersive-vr')" type="button" class="button" :disabled="!interactive || xrPending" @click="enterXr('immersive-vr')">进入 VR</button>
            <button v-if="xrModes.includes('immersive-ar')" type="button" class="button" :disabled="!interactive || xrPending" @click="enterXr('immersive-ar')">手机 AR 取景</button>
          </div>
          <p v-if="notice" class="notice" role="status">{{ notice }}</p>
        </section>
        <div v-if="failed && showingPoster" class="design-notice" role="alert">
          <p>{{ failed }}，当前可查看设计原图。</p>
          <button type="button" class="text-button" @click="boot">重新加载预览</button>
        </div>
        <p v-if="posterFailed" class="notice" role="status">设计原图暂不可用，请重试设计模型以刷新资源。</p>
        <div v-if="designError && ready" class="design-notice" role="status">
          <p>设计模型暂不可用。{{ showingPoster ? '已显示设计原图；也可选择甲型，继续预览基础甲面。' : usingBuiltIn ? '当前为基础甲型预览，你仍可切换甲型与质感。' : '已保留当前预览。' }}</p>
          <details><summary>查看失败原因</summary><p>{{ designError }}</p></details>
        </div>
        <div class="next-step">
          <a class="primary-action" :href="tryonHref">
            AR 实时试戴
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12h14m-6-6 6 6-6 6" /></svg>
          </a>
          <p class="hint">打开相机，查看佩戴效果</p>
          <!-- §11.7 E：保留原有人工确认跳转，不写入订单。 -->
          <button v-if="bridge" type="button" class="text-button order-action" @click="goOrder">选款完成，去下单</button>
        </div>
      </aside>
    </div>
    <footer class="disclaimer">{{ disclaimer }}</footer>
  </main>
</template>
<style scoped>
.stage {
  --ink: #302d28;
  --muted: #706a60;
  --line: #ded8cc;
  --accent: #746044;
  --paper: #fcfaf6;
  min-height: 100vh;
  padding: 0 clamp(20px, 4vw, 64px);
  color: var(--ink);
  background: var(--paper);
  line-height: 1.6;
}
.stage ::selection { color: var(--ink); background: #e8d8bd; }
.page-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  min-height: 88px;
  border-bottom: 1px solid var(--line);
}
.brand { display: flex; align-items: center; gap: 14px; font-size: 15px; font-weight: 600; }
.brand-divider { width: 1px; height: 15px; background: #b6ab99; }
.page-label { color: var(--muted); font-size: 13px; }
.workspace {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(320px, 380px);
  gap: clamp(32px, 5vw, 80px);
  max-width: 1480px;
  margin: 32px auto 0;
  align-items: start;
}
.preview {
  position: sticky;
  top: 24px;
  display: flex;
  flex-direction: column;
  height: min(780px, calc(100vh - 164px));
  min-height: 480px;
  background: #eee8dd;
  border-radius: 12px;
  overflow: hidden;
}
.preview-heading, .preview-footer { display: flex; justify-content: space-between; gap: 12px; padding: 24px; }
.preview-heading { align-items: center; }
.preview-label { font-size: 14px; font-weight: 600; }
.preview-status { color: var(--muted); font-size: 12px; }
.viewport { position: relative; flex: 1; min-height: 0; }
.canvas { position: absolute; inset: 0; opacity: 0; transition: opacity 0.4s ease; }
.canvas.ready { opacity: 1; }
.canvas :deep(canvas) { display: block; width: 100%; height: 100%; }
.poster { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: contain; background: #eee8dd; }
.viewport-message {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 24px;
  text-align: center;
  background: rgb(252 250 246 / 94%);
}
.viewport-message h2 { margin: 0; font-size: 20px; }
.viewport-message p { max-width: 36ch; margin: 0; overflow-wrap: anywhere; }
.preview-footer { align-items: end; }
.preview-footer strong { display: block; font-size: 20px; font-weight: 500; }
.preview-footer span, .preview-footer p { color: var(--muted); font-size: 12px; }
.preview-footer p { margin: 0; }
.controls { min-width: 0; }
.intro h1 { margin: 4px 0 12px; font-size: clamp(26px, 2.4vw, 34px); font-weight: 500; line-height: 1.45; }
.intro p { margin: 0; color: var(--muted); font-size: 14px; }
.control-section { margin-top: 28px; }
.section-heading { display: flex; justify-content: space-between; align-items: baseline; margin-bottom: 12px; }
.section-heading h2 { margin: 0; font-size: 15px; font-weight: 600; }
.section-heading span { color: var(--muted); font-size: 12px; }
.model-options { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; }
.model-options .option { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 3px; min-height: 92px; padding: 10px 6px; }
.model-options .model-outline { width: 34px; height: 48px; fill: #ae817d; stroke: none; }
.option, .button, .text-button { font: inherit; font-size: 13px; cursor: pointer; }
.option, .button {
  min-height: 44px;
  padding: 10px 12px;
  color: var(--ink);
  background: transparent;
  border: 1px solid var(--line);
  border-radius: 6px;
  transition: background-color 160ms ease, border-color 160ms ease;
}
.option.active, .button[aria-pressed='true'] { color: #59462b; background: #efe5d3; border-color: #958061; }
.option:hover:not(:disabled), .button:hover:not(:disabled) { background: #f0ebe1; border-color: #958061; }
.stage :is(button, a, summary):focus-visible { outline: 2px solid var(--accent); outline-offset: 4px; }
.stage button:disabled { opacity: 0.45; cursor: not-allowed; }
.finish-options { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 6px; }
.finish-option { display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 12px 4px; }
.finish-swatch { width: 22px; height: 28px; border-radius: 10px 10px 6px 6px; border: 1px solid rgb(48 45 40 / 20%); background: #b98885; }
.finish-swatch.gloss { box-shadow: inset 5px 1px 3px rgb(255 255 255 / 70%); }
.finish-swatch.matte { background: #aa8680; }
.finish-swatch.gold { background: #bca071; box-shadow: inset 5px 1px 3px #e9d8b3; }
.finish-swatch.glitter { background: #aa98ac; border: 2px dotted #f9f1df; }
.finish-swatch.relief { background: #d2b8a2; box-shadow: inset 3px 1px 2px #f9eadc, inset -4px -2px 2px #b4977d; }
.hint { margin: 10px 0 0; color: var(--muted); font-size: 12px; line-height: 1.7; }
.text-button { min-height: 44px; padding: 8px 0; color: var(--accent); background: transparent; border: 0; text-decoration: underline; text-underline-offset: 4px; }
.text-button:hover:not(:disabled) { color: var(--ink); }
.actions { display: flex; flex-wrap: wrap; gap: 8px; }
.button { display: inline-flex; align-items: center; justify-content: center; gap: 8px; }
.stage svg { width: 18px; height: 18px; fill: none; stroke: currentColor; stroke-width: 1.5; stroke-linecap: round; stroke-linejoin: round; }
.notice, .design-notice { margin: 16px 0 0; font-size: 13px; overflow-wrap: anywhere; }
.design-notice { padding: 16px; color: #695334; background: #f3ebdd; border-radius: 6px; }
.design-notice p { margin: 0; }
.design-notice details { margin-top: 8px; font-size: 12px; }
.design-notice summary { cursor: pointer; text-decoration: underline; text-underline-offset: 3px; }
.design-notice details p { margin-top: 8px; }
.next-step { margin-top: 28px; padding-top: 24px; border-top: 1px solid var(--line); }
.primary-action { display: flex; align-items: center; justify-content: space-between; min-height: 52px; padding: 12px 20px; color: #fcfaf6; background: var(--ink); border-radius: 6px; font-size: 15px; text-decoration: none; transition: background-color 160ms ease; }
.primary-action:hover { background: #514737; }
.order-action { display: block; margin-top: 8px; }
.disclaimer { max-width: 1480px; margin: 28px auto 0; padding-bottom: max(24px, env(safe-area-inset-bottom)); color: var(--muted); font-size: 12px; }
@media (max-width: 900px) {
  .workspace { grid-template-columns: minmax(0, 1fr) 320px; gap: 24px; }
  .preview-footer { flex-direction: column; align-items: start; }
  .brand { font-size: 13px; gap: 10px; }
}
@media (max-width: 700px) {
  .stage { padding: 0 20px; }
  .page-header { min-height: 68px; }
  .workspace { grid-template-columns: minmax(0, 1fr); margin-top: 20px; gap: 24px; }
  .preview { position: relative; top: auto; min-height: 340px; height: 52vh; max-height: 520px; }
  .preview-heading, .preview-footer { padding: 16px; }
  .preview-footer { flex-direction: row; align-items: end; }
  .preview-footer p { max-width: 12ch; text-align: right; }
  .intro h1 { margin-top: 0; font-size: 26px; }
  .intro h1 br { display: none; }
  .control-section { margin-top: 24px; }
  .disclaimer { margin-top: 24px; }
}
@media (prefers-reduced-motion: reduce) {
  .canvas, .option, .button, .primary-action { transition: none; }
}
</style>
