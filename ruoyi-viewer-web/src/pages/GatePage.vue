<script setup lang="ts">
// S0 闸门真机验收页（方案 §11.5：①web-view 内 getUserMedia ②业务域名/资质 ③性能 ④通信链路）。
// 用途：拿手机（iOS Safari / iOS 微信 / 安卓微信）打开这一个页面，把 ①③④ 三项的**实测数字**
// 采下来，一键复制回传。②（业务域名 + 企业主体资格）在微信后台配置，页面只能提示，测不了。
//
// 三条设计口径：
//  1) **先判安全上下文**：非 HTTPS/localhost 的 http 源会直接拿不到摄像头，这不是 web-view 的能力问题，
//     页面必须把这句话喊出来，否则会得出"微信不支持摄像头"的错误结论。
//  2) 性能不只看 fps：单线程 WASM 推理会占住主线程，平均帧率会掩盖卡顿，所以同时报**卡顿节奏**
//     （每秒卡几次、每次多少毫秒），分割间隔直接调 tryon/segmentationPlan 的真实调度器算。
//  3) 一律复用产品代码（createTracker / NailSegmenter / planSegmentation / getBridge），
//     避免"闸门页测的是另一套实现"。
import { onBeforeUnmount, onMounted, ref } from 'vue';

import { getBridge, isWechatWebview } from '../bridge';
import { createTracker } from '../tryon/createTracker';
import type { TrackerProvider } from '../tryon/contract';
import { NailSegmenter, squareCrop } from '../tryon/segmenter';
import { planSegmentation, SEGMENT_MOVE_TRIGGER_PX } from '../tryon/segmentationPlan';

/** 与 TryonPage 同口径的模型地址（国内部署用 VITE_HAND_LANDMARKER_MODEL 指向自托管副本）。 */
const HAND_LANDMARKER_CDN =
  'https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task';
const TRACK_SAMPLES = 20;
const SEGMENT_SAMPLES = 5;
/** 玩美 HandAR 的公开口径 ~20fps（方案 §11.5 ③ 的对照基准）。 */
const TARGET_FPS = 20;

const videoHost = ref<HTMLElement>();
const status = ref('');
const failed = ref('');
const report = ref('');

/** ① 环境与安全上下文 */
const env = ref<Record<string, string>>({});
const secureNote = ref('');
/** ② 摄像头 */
const camera = ref<{ verdict: string; detail: string; ok: boolean } | null>(null);
/** ③ 性能 */
const perf = ref<{ tracker: string; segmenter: string; cadence: string; verdict: string } | null>(null);
/** ④ 通信链路 */
const bridge = ref<{ verdict: string; detail: string } | null>(null);

let stream: MediaStream | undefined;
let video: HTMLVideoElement | undefined;
let tracker: TrackerProvider | undefined;
let segmenter: NailSegmenter | undefined;

function errorText(value: unknown) {
  return value instanceof Error ? `${value.name}: ${value.message}` : String(value);
}

function median(values: number[]) {
  const sorted = [...values].sort((a, b) => a - b);
  return sorted[Math.floor(sorted.length / 2)] ?? Number.NaN;
}

/** WebAssembly SIMD 支持探测：一段最小 simd 模块，能校验通过就是支持。 */
function hasWasmSimd() {
  try {
    return WebAssembly.validate(
      new Uint8Array([
        0, 97, 115, 109, 1, 0, 0, 0, 1, 5, 1, 96, 0, 1, 123, 3, 2, 1, 0, 10, 10, 1, 8, 0, 65,
        0, 253, 15, 253, 98, 11,
      ]),
    );
  } catch {
    return false;
  }
}

async function probeEnv() {
  const rows: Record<string, string> = {
    'UA': navigator.userAgent,
    '页面来源': `${window.location.protocol}//${window.location.host}${window.location.pathname}`,
    '安全上下文': window.isSecureContext ? '是（HTTPS / localhost）' : '否（http 源 → 摄像头必被挡）',
    '微信 web-view': isWechatWebview() ? `是（__wxjs_environment=${window.__wxjs_environment ?? '-'}）` : '否',
    '视口 / 屏幕': `${window.innerWidth}×${window.innerHeight} / ${screen.width}×${screen.height}`,
    'devicePixelRatio': String(window.devicePixelRatio),
    'CPU 核数': String(navigator.hardwareConcurrency ?? '未知'),
    'WASM SIMD': hasWasmSimd() ? '支持' : '不支持（分割会明显变慢）',
    '跨源隔离': window.crossOriginIsolated ? '开（可多线程 WASM）' : '关（单线程 WASM，站点刻意如此）',
    'WebGPU': '探测中…',
  };
  if ('deviceMemory' in navigator) rows['内存(GB, 粗)'] = String((navigator as { deviceMemory?: number }).deviceMemory);
  env.value = rows;
  if (!window.isSecureContext) {
    secureNote.value =
      '当前不是安全上下文：浏览器/微信内核会直接拒绝 getUserMedia，这一项失败**不能**判定 web-view 不支持摄像头。' +
      '请在手机上用下面任一方式打开再测：①安卓 adb reverse tcp:5687 tcp:5687 后访问 http://localhost:5687/gate；' +
      '②部署到已备案 HTTPS 域名；③内网自签证书并让手机信任。';
  }
  try {
    const gpu = (navigator as Navigator & { gpu?: { requestAdapter(): Promise<unknown> } }).gpu;
    env.value['WebGPU'] = gpu
      ? (await gpu.requestAdapter()) ? '有 adapter（快档可用）' : '有 navigator.gpu 但拿不到 adapter'
      : '无（走 WASM 兜底档）';
  } catch (error) {
    env.value['WebGPU'] = `探测异常（${errorText(error)}）`;
  }
}

/** 建一个能播流并等出视频尺寸的 `<video>`（尺寸要等元数据到位，否则宽高是 0）。 */
async function prepareVideo(source: MediaStream): Promise<HTMLVideoElement> {
  const element = document.createElement('video');
  element.autoplay = true;
  element.muted = true;
  element.playsInline = true;
  element.srcObject = source;
  element.className = 'preview';
  await element.play();
  if (!element.videoWidth) {
    await new Promise<void>((resolve) => {
      element.addEventListener('loadedmetadata', () => resolve(), { once: true });
    });
  }
  return element;
}

/** ① 摄像头：成功就把轨道参数（真实分辨率/帧率）报出来——闸门要的是这些数字，不是"打开了"。 */
async function openCamera() {
  camera.value = null;
  failed.value = '';
  status.value = '请求前置摄像头…';
  try {
    stream = await navigator.mediaDevices.getUserMedia({
      audio: false,
      video: { facingMode: 'user', height: { ideal: 1280 }, width: { ideal: 720 } },
    });
    video = await prepareVideo(stream);
    videoHost.value?.replaceChildren(video);
    const track = stream.getVideoTracks()[0];
    const settings = track?.getSettings() ?? {};
    camera.value = {
      ok: true,
      verdict: `成功：${video.videoWidth}×${video.videoHeight}`,
      detail: `facingMode=${settings.facingMode ?? '-'} 帧率=${settings.frameRate?.toFixed(0) ?? '-'} label=${track?.label || '（无权限时不带 label）'} 轨道数=${stream.getVideoTracks().length}`,
    };
    status.value = '';
  } catch (error) {
    camera.value = { ok: false, verdict: `失败：${errorText(error)}`, detail: securityDetail() };
    status.value = '';
    failed.value = '';
  }
}

function securityDetail() {
  if (!window.isSecureContext) return '原因大概率是"非安全上下文"，见上方提示——重开一个 HTTPS / localhost 源再测。';
  if (!navigator.mediaDevices?.getUserMedia) return '该内核没有 mediaDevices.getUserMedia（老 X5 / 老 WebView 可能如此）→ 走 §11.4 兜底（拍照测量）。';
  return '已具备安全上下文且 API 存在，此处失败即为真机内核行为，请把本条原文回传。';
}

function stopCamera() {
  for (const track of stream?.getTracks() ?? []) track.stop();
  stream = undefined;
  video?.remove();
  videoHost.value?.replaceChildren();
  camera.value = null;
}

/** ③ 性能：追踪与分割各测中位耗时，再用真实调度器算分割刷新节奏与卡顿节奏。 */
async function measure() {
  if (!video || !video.videoWidth) {
    failed.value = '先打开摄像头再测性能（需要真实画面）。';
    return;
  }
  perf.value = null;
  failed.value = '';
  try {
    status.value = '加载追踪（首次会下模型）…';
    tracker = await createTracker({
      maxHands: 1,
      mediaPipeModelPath: (import.meta.env.VITE_HAND_LANDMARKER_MODEL as string) || HAND_LANDMARKER_CDN,
      mediaPipeWasmPath: `${import.meta.env.BASE_URL}models/mediapipe-wasm`,
      weightsUrl: `${import.meta.env.BASE_URL}models/handpose`,
      forceTrack: isWechatWebview() ? 'mediapipe' : undefined,
    });
    for (let index = 0; index < 3; index += 1) await tracker.detect(video); // 预热
    const trackCosts: number[] = [];
    let lastHands = 0;
    for (let index = 0; index < TRACK_SAMPLES; index += 1) {
      const started = performance.now();
      const hands = await tracker.detect(video);
      trackCosts.push(performance.now() - started);
      lastHands = hands.length;
    }
    const trackMedian = median(trackCosts);

    status.value = '加载分割模型并推理…';
    segmenter = await NailSegmenter.create();
    const crop = squareCrop(video.videoWidth, video.videoHeight, video.videoWidth / 2, video.videoHeight / 2);
    await segmenter.segment(video, crop); // 预热：首帧包含会话建立与内存分配
    const segmentCosts: number[] = [];
    let provider = '';
    let positives = 0;
    for (let index = 0; index < SEGMENT_SAMPLES; index += 1) {
      const result = await segmenter.segment(video, crop);
      segmentCosts.push(result.milliseconds);
      provider = result.provider;
      positives = result.positives;
    }
    const segmentMedian = median(segmentCosts);

    // 直接问调度器：这个耗时下它会安排多长的间隔（不是另写一套公式）
    const plan = planSegmentation({
      nowMs: 0,
      lastStartedMs: 0,
      lastCostMs: segmentMedian,
      hasMask: true,
      busy: false,
      fingerMovedPx: 0,
    });
    const perSecond = 1000 / plan.intervalMs;
    const loopFps = 1000 / Math.max(1, trackMedian);
    perf.value = {
      tracker: `${tracker.track} 中位 ${trackMedian.toFixed(0)}ms（${TRACK_SAMPLES} 次，检出 ${lastHands} 只手）`,
      segmenter: `${provider} 中位 ${segmentMedian.toFixed(0)}ms（${SEGMENT_SAMPLES} 次，前景 ${positives}/${256 * 256}）`,
      cadence: `调度器给的间隔 ${(plan.intervalMs / 1000).toFixed(2)}s → 每秒刷新 ${perSecond.toFixed(1)} 次、每秒卡顿 ${perSecond.toFixed(1)} 次（每次约 ${segmentMedian.toFixed(0)}ms）；指尖移动 >${SEGMENT_MOVE_TRIGGER_PX}px 会提前刷新`,
      verdict: loopFps >= TARGET_FPS
        ? `追踪帧率上限 ${loopFps.toFixed(1)}fps ≥ ${TARGET_FPS}fps（对照玩美口径）`
        : `追踪帧率上限 ${loopFps.toFixed(1)}fps < ${TARGET_FPS}fps：这台机器上需要降级（只展示不试戴 / 走拍照兜底）`,
    };
    status.value = '';
  } catch (error) {
    status.value = '';
    failed.value = `性能测量失败（${errorText(error)}）`;
  }
}

/** ④ 通信链路：页面侧只能证明"桥在不在、能不能发"，原生侧建单要小程序那边配合。 */
async function probeBridge() {
  const active = await getBridge();
  if (!active) {
    bridge.value = {
      verdict: '无桥（浏览器直达）',
      detail: '小程序 web-view 里这里应显示 wechat。若在微信里打开仍为"无桥"，多半是 JSSDK 没加载成功（HTTPS + 合法域名）。',
    };
    return;
  }
  const sent = active.postMessage({ event: 'gate.probe', at: Date.now() });
  bridge.value = {
    verdict: `${active.via} 桥可用`,
    detail: `postMessage 已派发=${sent}（注意：postMessage 只在后退/销毁/分享时才送达原生，主通道是 navigateTo 带参跳页）`,
  };
}

function buildReport() {
  // null 表示"这项没测"（过滤掉），'' 是保留下来的分节空行
  const lines: (string | null)[] = [
    `# S0 闸门报告 ${new Date().toLocaleString('zh-CN')}`,
    '',
    '## ① 环境',
    ...Object.entries(env.value).map(([key, value]) => `- ${key}: ${value}`),
    '',
    '## ① 摄像头（web-view 内 getUserMedia）',
    camera.value ? `- ${camera.value.verdict}` : '- 未测（没点"打开摄像头"）',
    camera.value ? `- ${camera.value.detail}` : null,
    secureNote.value ? `- 注意：${secureNote.value}` : null,
    '',
    '## ③ 性能（对照玩美 ~20fps）',
    perf.value ? `- 追踪：${perf.value.tracker}` : '- 未测',
    perf.value ? `- 分割：${perf.value.segmenter}` : null,
    perf.value ? `- 节奏：${perf.value.cadence}` : null,
    perf.value ? `- 判读：${perf.value.verdict}` : null,
    '',
    '## ④ 通信链路',
    bridge.value ? `- ${bridge.value.verdict}` : '- 未测',
    bridge.value ? `- ${bridge.value.detail}` : null,
    '',
    '## ② 业务域名 / 资质（页面测不了，需在微信后台确认）',
    '- web-view 业务域名已备案并配置、主体为企业、域名与 H5 同域或已加白',
  ];
  return lines.filter((line) => line !== null).join('\n');
}

async function copyReport() {
  const text = buildReport();
  report.value = text;
  try {
    await navigator.clipboard.writeText(text);
    status.value = '报告已复制到剪贴板';
  } catch {
    status.value = '剪贴板不可用（非安全上下文常见）：请手动长按选中下方文本复制';
  }
}

onMounted(() => {
  void probeEnv();
  void probeBridge();
});

onBeforeUnmount(() => {
  stopCamera();
  tracker?.dispose();
});
</script>
<template>
  <div class="page">
    <header>
      <h1>S0 闸门 · 真机验收</h1>
      <p class="hint">
        手机（iOS Safari / iOS 微信 / 安卓微信）各跑一遍，采 ①摄像头 ③性能 ④通信链路 三项，最后复制报告回传；
        ②业务域名与资质在微信后台配置，页面测不了。
      </p>
    </header>

    <p v-if="secureNote" class="warn">{{ secureNote }}</p>

    <section class="card">
      <h2>① 环境与安全上下文</h2>
      <dl>
        <template v-for="(value, key) in env" :key="key">
          <dt>{{ key }}</dt>
          <dd>{{ value }}</dd>
        </template>
      </dl>
    </section>

    <section class="card">
      <h2>① 摄像头（web-view 内 getUserMedia）</h2>
      <div class="row">
        <button type="button" class="chip" @click="openCamera">打开前置摄像头</button>
        <button type="button" class="chip" @click="stopCamera">停止</button>
      </div>
      <p v-if="camera" :class="camera.ok ? 'pass' : 'fail'">{{ camera.verdict }}</p>
      <p v-if="camera" class="hint">{{ camera.detail }}</p>
      <div ref="videoHost" class="video-host"></div>
    </section>

    <section class="card">
      <h2>③ 性能（追踪 + 分割 + 卡顿节奏）</h2>
      <div class="row">
        <button type="button" class="chip" @click="measure">开始测量</button>
      </div>
      <template v-if="perf">
        <p class="hint">{{ perf.tracker }}</p>
        <p class="hint">{{ perf.segmenter }}</p>
        <p class="hint">{{ perf.cadence }}</p>
        <p class="pass">{{ perf.verdict }}</p>
      </template>
      <p v-else class="hint">先打开摄像头，再点"开始测量"（追踪 20 次 + 分割 5 次取中位）</p>
    </section>

    <section class="card">
      <h2>④ 通信链路（web-view 桥）</h2>
      <p v-if="bridge" :class="bridge.verdict.includes('无桥') ? 'fail' : 'pass'">{{ bridge.verdict }}</p>
      <p v-if="bridge" class="hint">{{ bridge.detail }}</p>
    </section>

    <section class="card">
      <h2>产出</h2>
      <div class="row">
        <button type="button" class="chip" @click="copyReport">复制验收报告</button>
      </div>
      <textarea v-if="report" class="report" readonly rows="18" :value="report"></textarea>
    </section>

    <p v-if="status" class="hint">{{ status }}</p>
    <p v-if="failed" class="fail">{{ failed }}</p>

    <section class="card">
      <h2>怎么在手机上打开</h2>
      <ol class="hint">
        <li>安卓最省事：USB 连电脑 → <code>adb reverse tcp:5677 tcp:5677</code> → 手机浏览器开 <code>http://localhost:5677/gate</code>（localhost 算安全上下文，摄像头能用）。</li>
        <li>iOS：需要 HTTPS——部署到已备案域名，或内网自签证书并让手机信任后再开 <code>https://…/gate</code>。</li>
        <li>微信里测：把上面的 HTTPS 地址配成 web-view 业务域名，用小程序 web-view 打开同一个 <code>/gate</code>。</li>
      </ol>
    </section>
  </div>
</template>
<style scoped>
.page {
  box-sizing: border-box;
  min-height: 100vh;
  padding: 16px 16px 40px;
  color: #e8e8e8;
  background: #14161a;
  font-family: system-ui, sans-serif;
}
h1 {
  margin: 0 0 4px;
  font-size: 18px;
}
h2 {
  margin: 0 0 8px;
  font-size: 14px;
  color: #7fd4a8;
}
.hint,
.status {
  margin: 0 0 6px;
  color: #9aa0a6;
  font-size: 12px;
  line-height: 1.6;
}
.pass {
  margin: 0 0 6px;
  color: #7fd4a8;
  font-size: 12px;
}
.fail {
  margin: 0 0 6px;
  color: #ff6b6b;
  font-size: 12px;
}
.warn {
  margin: 0 0 12px;
  padding: 8px 10px;
  border-left: 3px solid #ffb020;
  border-radius: 4px;
  color: #ffd899;
  background: #241d10;
  font-size: 12px;
  line-height: 1.6;
}
.card {
  margin-bottom: 12px;
  padding: 12px;
  border: 1px solid #24272e;
  border-radius: 10px;
  background: #101216;
}
.row {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
}
.chip {
  padding: 6px 12px;
  border: 1px solid #2f3a34;
  border-radius: 999px;
  color: #d7dae0;
  background: #1b201d;
  font-size: 13px;
}
.chip:active {
  background: #26302a;
}
dl {
  display: grid;
  grid-template-columns: 8.5em 1fr;
  gap: 4px 8px;
  margin: 0;
  font-size: 12px;
}
dt {
  color: #9aa0a6;
}
dd {
  margin: 0;
  word-break: break-all;
}
.video-host :deep(.preview) {
  display: block;
  width: 100%;
  margin-top: 8px;
  border-radius: 8px;
  background: #000;
}
.report {
  box-sizing: border-box;
  width: 100%;
  margin-top: 4px;
  padding: 8px;
  border: 1px solid #24272e;
  border-radius: 8px;
  color: #d7dae0;
  background: #0b0c0e;
  font: 12px/1.5 ui-monospace, Consolas, monospace;
}
code {
  padding: 1px 4px;
  border-radius: 4px;
  color: #9fe6c4;
  background: #1b201d;
}
ol {
  margin: 0;
  padding-left: 18px;
}
</style>