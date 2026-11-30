<script setup lang="ts">
import * as THREE from 'three';
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js';
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { AssetLoader, assetCandidates, deviceQuality, disposeTree, NAIL_PROFILES, nailMesh, type BaseModel } from '@nail/experience-viewer';

import type { HandKeypoints, TrackedHand, TrackerProvider } from '../tryon/contract';
import type { Anchor } from '../tryon/anchor';
import type { MaskPose } from '../tryon/maskPose';
import type { ArCalibration, NailSizeMm, Stability, VideoPoint } from '../tryon/arMeasure';

// track 这个名字在本页已被"追踪轨道"占用，桥的埋点函数改名导入
import { isWechatWebview, track as trackEvent, useWebviewBridge } from '../bridge';
import { REFERENCE_PRESETS } from '../measure/calibration';
import { indexAnchor, ONE_EURO } from '../tryon/anchor';
import { LANDMARK_NAMES } from '../tryon/contract';
import {
  DEFAULT_FINGER,
  FINGER_LABELS,
  FINGER_LANDMARKS,
  FINGERS,
  MAX_SEGMENT_FAILURES,
  fingerPoints,
  hasFingerLandmarks,
  nextFingerToSegment,
  segmentAttempt,
  type FingerKey,
} from '../tryon/fingers';
import {
  calibrate,
  nailSizeMm,
  normalizedFromVideo,
  overlayToVideo,
  pixelsPerMmAt,
  spanPx,
  stabilityHint,
  stabilityOf,
  videoToOverlay,
} from '../tryon/arMeasure';
import ArReadout from '../tryon/ArReadout.vue';
import { startCamera, cameraFailure, type CameraFailure, type Facing } from '../tryon/camera';
import { createTracker } from '../tryon/createTracker';
import { createTrackingFrame } from '../tryon/trackingFrame';
import handLandmarkerModelUrl from '../../assets/models/hand_landmarker_lite.task?url';
import { estimateLight, LIGHT_SAMPLE_SIZE } from '../tryon/lighting';
import { nailPlacement, nailScreenMatrix } from '../tryon/nailPlacement';
import { fingerCrop, fingerRecoveryCrop, maskTouchesBorder, maskFitsCrop, localOffset, maskPose, nearestComponent, propagateOffset, propagateMaskPose } from '../tryon/maskPose';
import type { MaskOffset } from '../tryon/maskPose';
import { OneEuroAngleFilter, OneEuroFilter } from '../tryon/oneEuro';
import { maskToAlphaCanvas, NailSegmenter } from '../tryon/segmenter';
import { evaluateMaskQuality } from '../tryon/maskQualityGate';
import { createRfNailLocator, RF_FRAME_MAX_AGE_MS, type RfNailLocator } from '../tryon/rfNailLocator';
import { associateNail, propagateRfPose, type RfAnchor } from '../tryon/nailAssociation';
import { RfPositionSmoother } from '../tryon/rfPosition';
import { planSegmentation } from '../tryon/segmentationPlan';
import { FRAME_INTERVAL_MS, samplePerformance, type PerformanceState } from '../tryon/performancePolicy';
import { query } from '../query';
import { fetchManifest } from '../api/experience';
import { createFrozenTask, getFrozenTask, type FrozenResult } from '../api/freeze';
import { newRequestId } from '../api/handProfile';
import { closestFrozenTip, frozenSelection } from '../tryon/freezeResult';
import { placementFromMask } from '../tryon/nailPlacement';
import { alignNailMask, prepareTryonModel } from '../tryon/designAsset';
import { tryonAppearance } from '../tryon/appearance';
import { composeTryonFrame } from '../tryon/capture';
import { coverageTraceEnabled, makeCoverageTrace, type CoverageFrame, type CoverageMesh } from '../tryon/coverageTrace';
import type { FinishPreset } from '../../../packages/nail-viewer/src/types';

const host = ref<HTMLElement>();
/** 动态创建的视频/画布要挂进模板里的容器，scoped 样式才套得上（见模板注释）。 */
const cameraSlot = ref<HTMLElement>();
const overlaySlot = ref<HTMLElement>();
const failed = ref('');
const status = ref('正在初始化…');
const track = ref('');
const trackingMode = ref<'stable' | 'fast'>(query('track') === 'micro-handpose' ? 'fast' : 'stable');
const highPrecision = ref(query('precision') === 'rf');
const settingsOpen = ref(false);
const fps = ref(0);
const trackingDiagnostics = ref('');
const fitDiagnostics = ref('');
const segInfo = ref('');
const designState = ref('基础甲型预览');
const designError = ref('');
const designLoading = ref(false);
const finish = ref<FinishPreset>('GLOSS');
const reliefAvailable = ref(false);
const comparing = ref(false);
const comparePercent = ref(50);
const saving = ref(false);
const captureMessage = ref('');
const finishOptions: { id: FinishPreset; label: string }[] = [
  { id: 'GLOSS', label: '亮面' }, { id: 'MATTE', label: '磨砂' },
  { id: 'GOLD', label: '金属' }, { id: 'GLITTER', label: '闪粉' }, { id: 'RELIEF', label: '浮雕' },
];
let appearance: ReturnType<typeof tryonAppearance> | undefined;
let environmentTarget: THREE.WebGLRenderTarget | undefined;
const viewerHref = `${import.meta.env.BASE_URL}3d${window.location.search}`;
let assetRequest: AbortController | undefined;
let assetLoader: AssetLoader | undefined;
let bootRevision = 0;
/** 摄像头失败的归因与建议：不给原文而是给"能照做"的下一步（iOS 权限被拒时原文只有 Permission denied）。 */
const failure = ref<CameraFailure | null>(null);
/** 实际取景参数（轨道真实 settings），HUD 显示，真机排查时就是看这几个数。 */
const cameraInfo = ref('');
const facing = ref<Facing | 'file'>('user');
const frozen = ref(false);
/** 前置镜像（照镜子的手感）：显示层镜像，视频与叠加画布一起翻，坐标对齐不变。 */
const mirrored = ref(false);
/** 摄像头会话已就绪（不是"初始化中"也不是"失败"），控制条据此出现。 */
const live = ref(false);
const switching = ref(false);
const sessionReady = ref(false);
const handVisible = ref(false);
const performanceNotice = ref('');
let performanceState: PerformanceState = { quality: 'segmented', lowSince: null };
let renderLoop: ((time: number) => void) | undefined;
let renderOnce: (() => void) | undefined;
let sceneDirty = false;
let previewFrame: HTMLCanvasElement | undefined;
let segmentRetirement: Promise<void> = Promise.resolve();
const freezeConfirmed = ref(false);
const refining = ref(false);
const refineMessage = ref('');
const refineError = ref('');
const refinedResult = ref<FrozenResult | null>(null);
const refinedIndex = ref(-1);
let refinementRevision = 0;
let refinementRequest: AbortController | undefined;
let refinementTimer: ReturnType<typeof setTimeout> | undefined;
let refinementKey = '';
let refinementFrame: Blob | undefined;
let refinementDigest = '';
const canRefine = computed(() => frozen.value && sessionReady.value && designState.value === '当前设计试戴' && !!query('assetId') && !!query('token'));

// ── AR 实时测量（§5.2 FAST 档 / §5.5 P1）────────────────────────────────
// 口径：银行卡比例校准 + 关键点尺度传播，端侧预估（±1.5~2mm 量级），只作参考、不写业务数据。
const measuring = ref(false);
const refIndex = ref(0);
/** 用户点下的校准点（视频像素，最多留最近两个）。 */
const calibrationPts = ref<VideoPoint[]>([]);
const calibration = ref<ArCalibration | null>(null);
const nailReading = ref<NailSizeMm | null>(null);
const arHint = ref('');
const stability = ref<Stability>({ samples: 0, spreadMm: 0, stable: false });
const arCanvas = ref<HTMLCanvasElement>();
/** 清掉全部读数与稳定度窗口（标定变化、手离场、退出测量时调用）。 */
function resetReadings() {
  for (const finger of FINGERS) {
    recentWidthsByFinger[finger].length = 0;
    readings[finger].widthMm = null;
    readings[finger].lengthMm = null;
    readings[finger].spreadMm = 0;
  }
  nailReading.value = null;
  stability.value = stabilityOf([]);
}
/** 最近一帧的关键点：标定要用它当尺度参照，所以标定时必须看得见手。 */
let latestKeypoints: HandKeypoints | null = null;
let latestTrackedAt = 0;

const knownMm = computed(() => REFERENCE_PRESETS[refIndex.value]?.knownMm ?? 85.6);
const arStabilityHint = computed(() => stabilityHint(stability.value, !!calibration.value));
/** 大号读数跟着"当前正在测的那根"走；列表里每行各有自己的读数。 */
const arLabel = computed(
  () => `${FINGER_LABELS[activeFinger.value]}甲宽（${calibration.value ? '已标定' : '未标定'}）`,
);
/** 读数列表（模板用）：五指顺序固定，便于对照。 */
const fingerRows = computed(() =>
  FINGERS.map((finger) => ({
    finger,
    label: FINGER_LABELS[finger],
    active: finger === activeFinger.value,
    widthMm: readings[finger].widthMm,
    lengthMm: readings[finger].lengthMm,
    spreadMm: readings[finger].spreadMm,
  })),
);
/** 已出数的手指数（面板上给一句"3/5 指已测"）。 */
const measuredCount = computed(
  () => FINGERS.filter((finger) => readings[finger].widthMm !== null).length,
);

// ── dev/自动化钩子：?hand=synthetic 用合成手驱动，?probe=1 暴露甲面位姿 ──────
// 无头 Chromium 里追踪器在那个视频片段上检不到手（实测等 12 秒也没有），
// "甲面到底落在哪里"因此完全没法验——而用户报的恰恰是贴合问题。
// 合成手把"手指在已知位置/朝向时甲面应当落在哪"变成可断言的量，与既有的
// ?video= / ?provider= / ?mirror= 同一类旋钮，只用于本地验证。
interface SyntheticPose {
  angle: number;
  length: number;
  width: number;
  x: number;
  y: number;
}
interface SyntheticSpec {
  mcp: { x: number; y: number };
  dip: { x: number; y: number };
  tip: { x: number; y: number };
  /** 给了就走 mask 分支（合成可见指甲轮廓），不给就验关键点兜底 */
  pose?: SyntheticPose | null;
  /** 逐指 mask 位姿（探针验"五指读数各用各的位姿"）；给了的指头直接出数，优先于 pose。 */
  poses?: Partial<Record<FingerKey, SyntheticPose>>;
  /**
   * 这几根手指的**指甲被挡住**（手指仍在画面里、关键点仍有）：只有配 `?segment=stub`
   * 才有意义——桩分割器对它们的裁剪框返回空 mask，复现"读数留在面板上"的场景。
   */
  occluded?: FingerKey[];
  /** 掌根（尺度传播的基准端）：给了才可能算出 ppm——span 为 0 时读数一律是 null。 */
  wrist?: { x: number; y: number };
}
const syntheticMode = query('hand') === 'synthetic';
const probeMode = query('probe') === '1';
const coverageMode = coverageTraceEnabled(probeMode, query('coverage'), query('video'));
const coverageArmed = ref(false);
const coverageUrl = ref('');
const coverageMessage = ref('');
let latestCoverageFrame: CoverageFrame | null = null;
/** 最近一次算出的 px/mm（探针据此独立复算 mm，不必重写一遍 cover 换算）。 */
let lastPpm: number | null = null;

function syntheticSpec(): SyntheticSpec | null {
  return (window as Window & { __syntheticHand?: SyntheticSpec }).__syntheticHand ?? null;
}

/**
 * 合成手：把 spec 里的位姿翻译成关键点。
 *
 * <p>食指的 mcp/dip/tip 由 spec 直接给（既有探针就是那么用的）；`poses` 里的其它指头没有手写
 * 关键点，就按位姿几何反推——指尖在甲面中心前方半张甲长，指根再往回 1.5 张甲长。
 * 只要"甲面只占末节一部分"这个量级对得上即可（不经人体测量常数，这里只为几何自洽）。
 * 关键点是位姿的**同源**产物：分开写死的话，"位姿中心"与"由关键点算出的指尖"会各说各话。
 */
function buildSyntheticHand(spec: SyntheticSpec): TrackedHand {
  const keypoints = Object.fromEntries(
    LANDMARK_NAMES.map((name) => [name, { x: 0, y: 0, z: 0 }]),
  ) as unknown as HandKeypoints;
  keypoints.index_mcp = { ...spec.mcp, z: 0 };
  keypoints.index_dip = { ...spec.dip, z: 0 };
  keypoints.index_tip = { ...spec.tip, z: 0 };
  // 掌长是尺度传播的基准：不给就保持 0,0（span 为 0 → ppm 算不出来，老探针不需要它）
  if (spec.wrist) keypoints.wrist = { ...spec.wrist, z: 0 };
  const video = camera?.video;
  if (!video?.videoWidth || !video?.videoHeight) return { keypoints } as unknown as TrackedHand;
  const frame = { width: video.videoWidth, height: video.videoHeight };
  for (const finger of FINGERS) {
    const pose = spec.poses?.[finger];
    if (!pose) continue;
    // 位姿角度是**图像空间**（x 向右、y 向下）的主轴方位，与 maskPose 同口径
    const lengthPx = pose.length * frame.width;
    const ux = Math.cos(pose.angle);
    const uy = Math.sin(pose.angle);
    const centerX = pose.x * frame.width;
    const centerY = pose.y * frame.height;
    const names = FINGER_LANDMARKS[finger];
    const tip = {
      x: (centerX + (ux * lengthPx) / 2) / frame.width,
      y: (centerY + (uy * lengthPx) / 2) / frame.height,
      z: 0,
    };
    const mcp = {
      x: (centerX - ux * lengthPx * 1.5) / frame.width,
      y: (centerY - uy * lengthPx * 1.5) / frame.height,
      z: 0,
    };
    keypoints[names.tip] = tip;
    keypoints[names.mcp] = mcp;
    keypoints[names.dip] = { x: (tip.x + mcp.x) / 2, y: (tip.y + mcp.y) / 2, z: 0 };
  }
  return { keypoints } as unknown as TrackedHand;
}

/**
 * 合成手专用：把 spec 里的位姿灌进 fingerState（视频里没有真手，分割跑不了，位姿只能直接给）。
 * 偏移用**同一只手的关键点**算，与真实链路（analyse 里 mask→localOffset）走的是同一条公式。
 */
function syncSyntheticFingers(spec: SyntheticSpec, hand: TrackedHand): void {
  // 有分割器时位姿由分割给（哪怕只是个桩），注入会把它盖掉——而"注入盖掉"恰好会掩盖
  // 要复现的那个 bug：被挡住的手指本应保留旧位姿，注入却每帧给它一个新位姿
  if (segmenter) return;
  const video = camera?.video;
  if (!video?.videoWidth || !video.videoHeight) return;
  for (const finger of FINGERS) {
    const pose = spec.poses?.[finger] ?? (finger === DEFAULT_FINGER ? spec.pose : undefined);
    const state = fingerState[finger];
    if (!pose) {
      state.pose = undefined;
      state.offset = undefined;
      state.maskAtMs = undefined;
      continue;
    }
    const points = fingerPoints(hand.keypoints, finger);
    state.pose = { ...pose, coverage: 1, pixels: 500 };
    state.offset = localOffset(state.pose, points.tip, points.dip, { width: video.videoWidth, height: video.videoHeight });
    state.maskAtMs = performance.now();
  }
}

/** 桩分割器返回的 mask 边长（与 U-Net 同尺寸，后处理链路完全一致）。 */
const STUB_SIZE = 256;

/**
 * 这个裁剪框是裁哪根手指的：用**同一个** `fingerCrop` 把五指各算一遍，逐字段对上就是它。
 *
 * <p>为什么不按"框里有没有那枚指甲的中心"来猜：相邻手指的裁剪框本来就互相盖得住
 * （框边长取整节指骨长，而相邻甲面中心只隔约一个甲宽），实测会同时命中两根。
 * 裁剪框是纯函数算出来的，所以直接反查是精确的，不必用启发式。
 */
function fingerOfCrop(
  crop: { height: number; width: number; x: number; y: number },
  hand: TrackedHand,
  frame: { height: number; width: number },
): FingerKey | null {
  for (const finger of FINGERS) {
    if (!hasFingerLandmarks(hand.keypoints, finger)) continue;
    const points = fingerPoints(hand.keypoints, finger);
    const expected = fingerCrop(points.mcp, points.tip, frame.width, frame.height);
    if (
      expected.x === crop.x &&
      expected.y === crop.y &&
      expected.width === crop.width &&
      expected.height === crop.height
    ) {
      return finger;
    }
  }
  return null;
}

/**
 * 桩分割器（`?segment=stub`，dev-only）：把"裁剪框里到底有没有指甲"变成可控输入。
 *
 * <p>为什么需要它：无头环境既没有摄像头也没有能检出真手的视频，而"指甲被挡住"这件事
 * 在真实链路里表现为 **U-Net 在裁剪框里找不到指甲（返回空 mask）**——`analyse` 于是
 * 走 `if (!found) return`，**保留旧位姿**。用桩把这一步做出来，就能复现
 * "手指还在画面里（关键点仍有）、指甲被挡住 → 读数留在面板上"这个场景，
 * 而且走的是与生产完全相同的 analyse → maskPose → 覆盖率闸门 那条路径。
 *
 * <p>判定：`spec.occluded` 里的手指，其裁剪框返回空 mask；其余画一个居中椭圆当指甲。
 * 椭圆尺寸只为量级合理，复现只关心"找得到 / 找不到"。
 */
function stubSegmenter(): Pick<NailSegmenter, 'segment'> {
  return {
    segment: async (source, crop) => {
      const spec = syntheticSpec();
      const width = (source as HTMLVideoElement).videoWidth || 1;
      const height = (source as HTMLVideoElement).videoHeight || 1;
      const finger = spec ? fingerOfCrop(crop, buildSyntheticHand(spec), { width, height }) : null;
      const covered = Boolean(finger && spec?.occluded?.includes(finger));
      const mask = new Uint8Array(STUB_SIZE * STUB_SIZE);
      let positives = 0;
      if (!covered) {
        const rx = STUB_SIZE * 0.16;
        const ry = STUB_SIZE * 0.24;
        for (let y = 0; y < STUB_SIZE; y += 1) {
          for (let x = 0; x < STUB_SIZE; x += 1) {
            const dx = (x - STUB_SIZE / 2) / rx;
            const dy = (y - STUB_SIZE / 2) / ry;
            if (dx * dx + dy * dy <= 1) {
              mask[y * STUB_SIZE + x] = 1;
              positives += 1;
            }
          }
        }
      }
      // 让出宏任务：与合成追踪器同理，纯微任务会把 while + await 的主循环饿死
      await new Promise((resolve) => setTimeout(resolve, 0));
      return { mask, milliseconds: 1, positives, provider: 'wasm', size: STUB_SIZE };
    },
  };
}
/** 小程序 web-view 里的桥：有它才出"去下单"（浏览器直达没有原生页可跳）。 */
const { bridge, goOrder } = useWebviewBridge();

/** 稳定模式使用锁定来源/摘要的自托管模型；构建准备脚本负责复制。 */
const HAND_LANDMARKER_MODEL = handLandmarkerModelUrl;

/** 方案 §4 AR-2：分割按实测耗时降频（segmentationPlan），中间帧靠关键点仿射传播续位姿。 */
/** 方案 §4 AR-3：光照每 10 帧估一次就够（环境光不会逐帧跳）。 */
const LIGHT_EVERY = 10;

let camera: Awaited<ReturnType<typeof startCamera>> | undefined;
let tracker: TrackerProvider | undefined;
let renderer: THREE.WebGLRenderer | undefined;
let nail: THREE.Object3D | undefined;
/**
 * 页面只用到 `segment` 这一个方法，所以按结构取类型：`?segment=stub` 的桩分割器
 * （见 stubSegmenter）才塞得进来，不必为了 dev 复现去改 NailSegmenter 的构造函数。
 */
let segmenter: (Pick<NailSegmenter, 'segment'> & Partial<Pick<NailSegmenter, 'dispose'>>) | undefined;
let rfLocator: RfNailLocator | undefined;
let running = false;
/** 循环代次：切换摄像头/定格后旧循环靠它退出，避免两个循环同时跑（会互相抢 tracker）。 */
let loopToken = 0;
let segmenting = false;

/**
 * 每根手指各自的 mask 位姿与传播偏移。
 *
 * <p>从前这里只有一对 `pose`/`offset` 全局变量，等于"只认食指"——分割一次只裁一根手指，
 * 而那根手指被写死成食指，所以 AR 测量也只对食指出数。现在按手指分开存，
 * 分割在五指间**轮转**（一次推理仍只跑一根，见 fingers.ts 的代价说明）。
 */
interface FingerState {
  pose?: MaskPose;
  offset?: MaskOffset;
  rfAnchor?: RfAnchor;
  rfHidden?: boolean;
  /** 该指上一次 mask 刷新的时刻（轮转调度用；有值即代表测过）。 */
  maskAtMs?: number;
  /** 连续几次轮到分割都没拿到指甲（见 fingers.ts 的 segmentAttempt）。 */
  failures?: number;
  wideCrop?: boolean;
}
const fingerState: Record<FingerKey, FingerState> = {
  THUMB: {},
  INDEX: {},
  MIDDLE: {},
  RING: {},
  LITTLE: {},
};
/** 正在跑分割的那根手指（读数列表高亮、大号读数跟着它走）。用 ref：模板高亮要跟着它变。 */
const activeFinger = ref<FingerKey>(DEFAULT_FINGER);
/** 各指最近的宽度读数（非响应式，逐帧 push 不该触发渲染），用于稳定度。 */
const recentWidthsByFinger: Record<FingerKey, number[]> = {
  THUMB: [],
  INDEX: [],
  MIDDLE: [],
  RING: [],
  LITTLE: [],
};
/** 读数列表（响应式）：每指一项，mask 还没覆盖到的显示"测量中"。 */
const readings = reactive<Record<FingerKey, { widthMm: number | null; lengthMm: number | null; spreadMm: number }>>({
  THUMB: { widthMm: null, lengthMm: null, spreadMm: 0 },
  INDEX: { widthMm: null, lengthMm: null, spreadMm: 0 },
  MIDDLE: { widthMm: null, lengthMm: null, spreadMm: 0 },
  RING: { widthMm: null, lengthMm: null, spreadMm: 0 },
  LITTLE: { widthMm: null, lengthMm: null, spreadMm: 0 },
});

let alphaTexture: THREE.CanvasTexture | undefined;
let segmentationRevision = 0;
let keyLight: THREE.DirectionalLight | undefined;
let fillLight: THREE.HemisphereLight | undefined;
/** 降频调度的状态：上次推理开始时刻/实测耗时、上次跑分割时的指尖位置。 */
let segmentStartedAt: number | null = null;
let segmentCostMs: number | null = null;
let segmentOrigin: { x: number; y: number } | null = null;
/** 自上次分割以来渲染了多少帧（复用了几帧 mask），HUD 用。 */
let reusedFrames = 0;
/** 上一轮复用了几帧、以及最近一次成功分割的说明文字（HUD 每秒拼一次）。 */
let reusedInLastCycle = 0;
let segmentIntervalMs = 0;
let segmentLabel = '';

/** §2.4：普通模式沿用屏幕像素平滑；RF单独平滑局部像素偏移，共用ONE_EURO参数。 */
const nailX = new OneEuroFilter(ONE_EURO);
const nailY = new OneEuroFilter(ONE_EURO);
const rfPosition = new RfPositionSmoother();
const angleFilter = new OneEuroAngleFilter(ONE_EURO);
const lightIntensity = new OneEuroFilter(ONE_EURO);
const lightTint = [new OneEuroFilter(ONE_EURO), new OneEuroFilter(ONE_EURO), new OneEuroFilter(ONE_EURO)];
const lightCanvas = document.createElement('canvas');

function errorText(error: unknown) {
  return error instanceof Error ? error.message : String(error);
}

/**
 * 当前甲型的长宽比（甲长 ÷ 甲宽）。贴合时用它把"实测甲长"换算成甲长方向的缩放——
 * 甲面网格宽恒为 1、长 = aspect，所以分轴缩放才是"让显示出来的宽/长等于实测值"的唯一办法。
 */
let nailAspect = NAIL_PROFILES.OVAL_MEDIUM.aspect;

/** §6.2 / §11.7：进入 AR 现取清单，保持与 3D 选中的资产一致。 */
async function buildNail(signal: AbortSignal): Promise<THREE.Object3D> {
  const requested = query('model') as BaseModel;
  const model: BaseModel = NAIL_PROFILES[requested] ? requested : 'OVAL_MEDIUM';
  const assetId = query('assetId');
  const modelUrl = query('modelUrl');
  designError.value = '';
  designState.value = '基础甲型预览';
  designLoading.value = !!(assetId || modelUrl);
  try {
    if (assetId || modelUrl) {
      if (!assetLoader) throw new Error('模型加载器尚未就绪');
      const manifest = assetId ? await fetchManifest(assetId, signal) : null;
      signal.throwIfAborted();
      // HERO 没有 Worker 的轴向契约，不能按包围盒猜手指方向。
      if (manifest?.assetType === 'TRIPO_HERO') throw new Error('该增强模型暂不支持 AR 贴合，请查看 3D 展示');
      const candidates = manifest ? assetCandidates(manifest, deviceQuality()) : [{ url: modelUrl }];
      let lastError: unknown;
      for (const resource of candidates) {
        let object: THREE.Object3D | undefined;
        try {
          object = await assetLoader.load(resource, signal);
          signal.throwIfAborted();
          const prepared = prepareTryonModel(object);
          nailAspect = prepared.aspect;
          designState.value = '当前设计试戴';
          return prepared.object;
        } catch (error) {
          if (object) disposeTree(object);
          signal.throwIfAborted();
          lastError = error;
        }
      }
      throw lastError;
    }
  } catch (error) {
    signal.throwIfAborted();
    designError.value = `当前设计未能载入：${errorText(error)}。现为基础甲型，不含所选纹样。`;
  } finally {
    if (!signal.aborted) designLoading.value = false;
  }
  const material = new THREE.MeshPhysicalMaterial({
    clearcoat: 1, clearcoatRoughness: 0.12, color: 0xb58486, metalness: 0, roughness: 0.32,
  });
  const prepared = prepareTryonModel(nailMesh(model, material));
  nailAspect = prepared.aspect;
  return prepared.object;
}

async function bootSession(revision: number) {
  if (!host.value) return;
  assetRequest?.abort();
  const controller = new AbortController();
  assetRequest = controller;
  try {
    // ?video=<url> 用文件视频源代替摄像头（dev/对拍：没有摄像头也能跑实时循环）
    const session = await startCamera(query('video') || undefined, {
      facing: query('facing') === 'environment' ? 'environment' : 'user',
    });
    if (revision !== bootRevision) { session.stop(); return; }
    camera = session;
    attachCamera(camera);
  } catch (error) {
    // 归因 + 建议一起给：真机上"打不开摄像头"有一半是环境问题，只说失败用户没法自救
    if (revision === bootRevision) failure.value = cameraFailure(error);
    return;
  }

  // 正交相机覆盖归一化空间 [0,1]²，y 轴向上；图像坐标在渲染时翻转（见 applyAnchor 注释）
  const activeScene = new THREE.Scene();
  const view = new THREE.OrthographicCamera(0, 1, 1, 0, -1, 1);
  const viewRenderer = new THREE.WebGLRenderer({ alpha: true, antialias: true });
  renderer = viewRenderer;
  assetLoader = new AssetLoader(viewRenderer, `${import.meta.env.BASE_URL}basis/`);
  viewRenderer.setPixelRatio(Math.min(devicePixelRatio, 2));
  viewRenderer.toneMapping = THREE.ACESFilmicToneMapping;
  viewRenderer.toneMappingExposure = 0.88;
  const room = new RoomEnvironment();
  const pmrem = new THREE.PMREMGenerator(viewRenderer);
  try {
    environmentTarget = pmrem.fromScene(room);
    activeScene.environment = environmentTarget.texture;
  } finally { room.dispose(); pmrem.dispose(); }
  let renderedAt = -Infinity;
  renderOnce = () => { sceneDirty = false; viewRenderer.render(activeScene, view); };
  renderLoop = (time) => {
    if (document.hidden || frozen.value || !sceneDirty || time - renderedAt < FRAME_INTERVAL_MS) return;
    renderedAt = time;
    renderOnce?.();
  };
  viewRenderer.setAnimationLoop(renderLoop);
  overlaySlot.value?.append(viewRenderer.domElement);
  fitOverlay();

  // 光照底座与主线一同口径（平行光 + 半球光补底），强度/色温由 AR-3 的环境估计实时调整
  const light = new THREE.DirectionalLight(0xfff3e4, 2);
  light.position.set(-2, 3, 4);
  const hemisphere = new THREE.HemisphereLight(0xffffff, 0x6a3445, 0.8);
  keyLight = light;
  fillLight = hemisphere;

  activeScene.add(light, hemisphere);

  try {
    const loaded = await buildNail(controller.signal);
    if (revision !== bootRevision) { disposeTree(loaded); return; }
    nail = loaded;
    appearance = tryonAppearance(nail, designState.value !== '当前设计试戴', nailAspect);
    reliefAvailable.value = appearance.hasRelief;
    if (finish.value === 'RELIEF' && !reliefAvailable.value) finish.value = 'GLOSS';
    appearance.apply(finish.value);
    nail.visible = false;
    activeScene.add(nail);
    if (probeMode) {
      // 三维场景没法从 DOM 断言，画布在 preserveDrawingBuffer=false 下也读不到像素；
      // 贴合效果只能问"甲面此刻的变换是什么"（同 /3d 的 ?probe=1）
      (window as Window & { __nailTransform?: () => unknown }).__nailTransform = () =>
        nail
          ? {
              visible: nail.visible,
              position: nail.position.toArray(),
              rotation: nail.rotation.z,
              scale: nail.scale.toArray(),
              // 位姿本身也带出来：只报最终变换的话，"为什么是这个值"没法判断
              placement: lastPlacement,
              frame: camera ? { width: camera.video.videoWidth, height: camera.video.videoHeight } : null,
            }
          : null;
    }
  } catch (error) {
    if (revision !== bootRevision) return;
    failed.value = `甲片模型加载失败（${errorText(error)}）`;
    return;
  }

  if (probeMode) {
    // 逐指读数不方便从 DOM 逐项核对（行里只有渲染后的文本），把内部状态交给探针独立复算：
    // ppm、每指的位姿与算出的 mm 都要能互相对上（见 public/test/probe-ar-fingers.py）
    (window as Window & { __arState?: () => unknown }).__arState = () => ({
      activeFinger: activeFinger.value,
      calibration: calibration.value,
      frame: camera ? { width: camera.video.videoWidth, height: camera.video.videoHeight } : null,
      measured: measuredCount.value,
      // 每指最近一次分割**尝试**的时刻：探针靠它区分"分割一直在跑但没找到指甲"
      // 与"根本没轮到这一指"——后者不是同一个问题
      maskAt: Object.fromEntries(
        FINGERS.map((finger) => [finger, fingerState[finger].maskAtMs ?? null]),
      ),
      ppm: lastPpm,
      poses: Object.fromEntries(FINGERS.map((finger) => [finger, fingerState[finger].pose ?? null])),
      readings: Object.fromEntries(FINGERS.map((finger) => [finger, { ...readings[finger] }])),
    });
  }

  if (syntheticMode) {
    // 合成手：不建追踪器（无头环境检不到手），每帧从 window.__syntheticHand 造一只
    status.value = '';
    track.value = 'micro-handpose';
    tracker = {
      track: 'micro-handpose',
      detect: async () => {
        // 必须让出**宏任务**：直接返回已 resolve 的 promise 只让出微任务，
        // 而主循环是 while + await，会把主线程彻底饿死——实测连 page.evaluate 都进不去（探针挂住）。
        // 顺带也更贴近真实追踪器的节奏（真轨每帧几十毫秒）。
        await new Promise((resolve) => setTimeout(resolve, 33));
        const spec = syntheticSpec();
        return spec ? [buildSyntheticHand(spec)] : [];
      },
      reset: () => undefined,
      dispose: () => undefined,
    };
    void trackEvent('tryon.started', { track: 'synthetic' });
  } else {
    try {
      status.value = '正在加载手部追踪…';
      const createdTracker = await createTracker({
        maxHands: 1,
        mediaPipeModelPath:
          import.meta.env.VITE_HAND_LANDMARKER_MODEL || HAND_LANDMARKER_MODEL,
        mediaPipeWasmPath: `${import.meta.env.BASE_URL}models/mediapipe-wasm`,
        weightsUrl: `${import.meta.env.BASE_URL}models/handpose`,
        // 微信 web-view 大概率没有 WebGPU（§11.7 D-2）：跳过探测，直接稳妥轨
        forceTrack: trackingMode.value === 'stable' || isWechatWebview() ? 'mediapipe' : undefined,
        worker: trackingMode.value === 'stable',
        signal: controller.signal,
      });
      if (revision !== bootRevision) { createdTracker.dispose(); return; }
      tracker = createdTracker;
      track.value = tracker.track;
      if (trackingMode.value === 'stable' && tracker.execution === 'main') {
        performanceNotice.value = '当前浏览器不支持后台追踪，稳定模式可能较慢。可定格或切换快速模式。';
      }
      void trackEvent('tryon.started', { track: tracker.track });
    } catch (error) {
      if (revision !== bootRevision) return;
      failed.value = `手部追踪初始化失败（${errorText(error)}）`;
      return;
    }
  }

  // 端侧分割是可选的增强：拿不到模型（未跑 weights 拷贝）就退回 AR-1 的关键点贴合，不阻断试戴。
  // 合成手模式下视频里没有手，跑分割只会白耗一次推理（位姿由 spec.pose 直接注入）。
  if (highPrecision.value && !syntheticMode) {
    status.value = '正在准备高精度定位，首次加载约129MB，请稍候…';
    camera?.video.pause();
    try {
      const created = await createRfNailLocator(
        new URL(`${import.meta.env.BASE_URL}models/rf-nail/ep79.onnx`, location.href).href,
        new URL(`${import.meta.env.BASE_URL}models/ort/`, location.href).href, controller.signal,
      );
      if (revision !== bootRevision) { created.dispose(); return; }
      rfLocator = created;
      await camera?.video.play();
    } catch (error) { throw new Error(`高精度定位不可用，可切换普通贴合（${errorText(error)}）`); }
  } else if (syntheticMode && query('segment') === 'stub') {
    // 桩分割器（dev 复现）：位姿改由分割给（哪怕只是个桩），不再从 spec 注入。
    // 这样"某一指的指甲被挡住 → 分割找不到 → analyse 保留旧位姿"才会真的发生。
    segmenter = stubSegmenter();
    segInfo.value = '分割（桩）';
  } else if (!syntheticMode && query('segment') !== '0') {
    try {
      // ?provider=wasm 强制走兜底后端（dev：无 WebGPU 的环境只能这样验，见 segmentationPlan 注释）
      const forced = query('provider');
      const createdSegmenter = await NailSegmenter.create(undefined, {
        provider: forced === 'wasm' || forced === 'webgpu' ? forced : undefined,
      });
      if (revision !== bootRevision) { void createdSegmenter.dispose().catch(() => undefined); return; }
      segmenter = createdSegmenter;
    } catch (error) {
      if (revision !== bootRevision) return;
      segInfo.value = `分割不可用，已退回关键点贴合（${errorText(error)}）`;
    }
  }

  status.value = '';
  sessionReady.value = true;
  settingsOpen.value = false;
  performanceState = { quality: segmenter || rfLocator ? 'segmented' : 'keypoints', lowSince: null };
  running = true;
  if (document.hidden) {
    toggleFreeze();
    performanceNotice.value = '页面切到后台，已暂停试戴；返回后点继续。';
  } else {
    void loop();
  }
}

/** 初始化失败也要退场；摄像头成功不意味着模型、追踪器或 WebGL 已就绪。 */
async function boot() {
  const revision = ++bootRevision;
  await segmentRetirement;
  if (revision !== bootRevision) return;
  try {
    await bootSession(revision);
    if (revision === bootRevision && (failure.value || failed.value)) {
      stopAll();
      status.value = '';
    }
  } catch (error) {
    if (revision !== bootRevision) return;
    stopAll();
    failed.value = `试戴暂时无法启动（${errorText(error)}）`;
    status.value = '';
  }
}

/**
 * AR 测量：每帧把**每一根**已有 mask 的手指读数重算一次。
 *
 * <p>像素尺度逐帧在变（手前后移动），所以 pixelsPerMm 必须每帧按掌长比例重算（尺度传播）；
 * 而甲面轮廓来自分割 mask，它的**形状**不随物距变，沿用该指上一次分割的结果即可——
 * 这也正是"一次推理轮转五指"能成立的前提：轮廓不重测，只把尺度重算，代价是几次乘法。
 *
 * <p>没有 mask 的手指不出数（列表显示"测量中"）。这里**不用关键点系数硬估宽度**：
 * 那需要"甲宽 ÷ 远节指骨长"的人体测量常数，手头没有可引用的真值，编一个数就是假数据。
 *
 * <p>反过来，**读数赖以成立的每一样东西没了，读数就必须跟着作废**：位姿没了清那一行，
 * 标定没了（重标失败、参照物换过）或拿不到帧尺寸时整个面板清空。留着旧数会与标题里的
 * 「未标定」自相矛盾——面板显示 26.9mm、标题却说未标定，用户没法判断该信哪个。
 */
function updateArReading(hand: TrackedHand) {
  if (!measuring.value) return;
  const video = camera?.video;
  const current = calibration.value;
  const frame =
    video?.videoWidth && video?.videoHeight
      ? { width: video.videoWidth, height: video.videoHeight }
      : null;
  if (!frame || !current) {
    // 没有尺度就没有毫米：ppm 也要一起清（否则探针/界面读到的还是上一轮的尺度）
    lastPpm = null;
    resetReadings();
    return;
  }
  const span = spanPx(
    { x: hand.keypoints.wrist.x, y: hand.keypoints.wrist.y },
    { x: hand.keypoints.middle_mcp.x, y: hand.keypoints.middle_mcp.y },
    frame.width,
    frame.height,
  );
  const ppm = pixelsPerMmAt(current, span);
  // 探针据此独立复算每指的 mm（不必在探针里重写一遍 cover/归一化换算）
  lastPpm = ppm;
  for (const finger of FINGERS) {
    const state = fingerState[finger];
    // 位姿没了（这一指被遮住、离场，或换取景后作废）读数就不能赖着：
    // 留着上一帧的数会让用户以为"这一指也量到了"，而它其实没有依据
    if (!state.pose) {
      readings[finger].widthMm = null;
      readings[finger].lengthMm = null;
      readings[finger].spreadMm = 0;
      recentWidthsByFinger[finger].length = 0;
      continue;
    }
    const size = nailSizeMm(state.pose, frame, ppm);
    readings[finger].widthMm = size.widthMm;
    readings[finger].lengthMm = size.lengthMm;
    if (size.widthMm !== null) {
      const recent = recentWidthsByFinger[finger];
      recent.push(size.widthMm);
      if (recent.length > 24) recent.shift();
      readings[finger].spreadMm = stabilityOf(recent).spreadMm;
    }
  }
  // 大号读数与大抖动带跟着"当前正在测的那根"走（列表里高亮的那行）
  const active = readings[activeFinger.value];
  nailReading.value = { widthMm: active.widthMm, lengthMm: active.lengthMm };
  stability.value = stabilityOf(recentWidthsByFinger[activeFinger.value]);
}

/** 标定：用户在参照物上点两端。第二点落下时用当前掌长把尺度锚住。 */
function onArTap(event: PointerEvent) {
  const video = camera?.video;
  const target = arCanvas.value;
  if (!measuring.value || !video?.videoWidth || !target) return;
  const frame = { width: video.videoWidth, height: video.videoHeight };
  const rect = target.getBoundingClientRect();
  const point = overlayToVideo(
    { x: event.clientX - rect.left, y: event.clientY - rect.top },
    { width: rect.width, height: rect.height },
    frame,
    mirrored.value,
  );
  if (!point) return;
  const points = [...calibrationPts.value, point].slice(-2);
  calibrationPts.value = points;
  if (points.length < 2) {
    arHint.value = '再点参照物的另一端';
    drawArLayer();
    return;
  }
  // 尺度参照只能是手：看不见手就没法把"这一刻的物距"锚住，硬标出来的数会随距离漂
  const keypoints = latestKeypoints;
  if (!keypoints) {
    arHint.value = '把手也放进画面（标定要用掌长当尺度参照）';
    drawArLayer();
    return;
  }
  const span = spanPx(
    { x: keypoints.wrist.x, y: keypoints.wrist.y },
    { x: keypoints.middle_mcp.x, y: keypoints.middle_mcp.y },
    video.videoWidth,
    video.videoHeight,
  );
  const result = calibrate(
    // 点选拿到的是**视频像素**（overlayToVideo 的口径），而 calibrate 收归一化点（spanPx 会再乘帧尺寸）
    normalizedFromVideo(points[0]!, frame),
    normalizedFromVideo(points[1]!, frame),
    knownMm.value,
    span,
    video.videoWidth,
    video.videoHeight,
  );
  if (!result) {
    calibration.value = null;
    arHint.value = '标定线太短或长度不合法，请沿参照物两端重标';
    drawArLayer();
    return;
  }
  calibration.value = result;
  resetReadings();
  arHint.value = `已标定：${knownMm.value}mm ↔ ${Math.round(result.pixelsPerMm * knownMm.value)}px`;
  void trackEvent('tryon.measure.calibrated', { knownMm: knownMm.value });
  drawArLayer();
}

function resetCalibration() {
  calibration.value = null;
  calibrationPts.value = [];
  resetReadings();
  arHint.value = '';
  drawArLayer();
}

function toggleMeasuring() {
  measuring.value = !measuring.value;
  if (!measuring.value) resetCalibration();
}

/**
 * 当前展示读数那根手指的甲面中心（归一化图像坐标，已按关键点传播到当前帧）。
 *
 * <p>必须传播、不能用 mask 原始质心：分割在五指间轮转，同一根两次刷新之间可能隔好几拍，
 * 直接画原始质心会让准星落在"指甲刚才在的地方"——准星是用户用来确认"量的是哪一枚"的，
 * 落在错的地方比不画更糟。
 */
function activeNailCenter(): { x: number; y: number } | null {
  const state = fingerState[activeFinger.value];
  if (!state.pose) return null;
  const keypoints = latestKeypoints;
  if (!keypoints || !state.offset) return { x: state.pose.x, y: state.pose.y };
  const points = fingerPoints(keypoints, activeFinger.value);
  const video = camera?.video;
  if (!video?.videoWidth || !video.videoHeight) return null;
  return propagateOffset(state.offset, points.tip, points.dip, { width: video.videoWidth, height: video.videoHeight });
}

/** AR 图层：校准线段 + 甲面十字准星（读数本身在面板里，画布上只标"量的是哪一枚"）。 */
function drawArLayer() {
  const target = arCanvas.value;
  const video = camera?.video;
  if (!target || !video?.videoWidth) return;
  const context = target.getContext('2d');
  if (!context) return;
  const ratio = Math.min(window.devicePixelRatio || 1, 2);
  const width = target.width / ratio;
  const height = target.height / ratio;
  context.setTransform(ratio, 0, 0, ratio, 0, 0);
  context.clearRect(0, 0, width, height);
  if (!measuring.value) return;
  const size = { width, height };
  const frame = { width: video.videoWidth, height: video.videoHeight };
  // 注意这里的 mirrored 传 false：AR 图层的画布已经被 CSS `scaleX(-1)` 镜像过了，
  // 若在这里再翻一次就是双重翻转，标记会落到手指的另一侧（点选方向要镜像、绘制方向不要，
  // 这两个方向的不对称由 test/arMeasure.test.mjs 里那条"屏幕→视频要镜像、视频→位图不要"钉住）。
  const toDisplay = (point: VideoPoint) => videoToOverlay(point, size, frame, false);

  // 校准线段
  const points = calibrationPts.value;
  const display = points.map((point) => toDisplay(point)).filter((point) => point !== null);
  if (display.length === 2) {
    const [a, b] = display;
    context.strokeStyle = calibration.value ? '#7fd4a8' : '#ffd479';
    context.lineWidth = 2;
    context.setLineDash(calibration.value ? [] : [6, 4]);
    context.beginPath();
    context.moveTo(a!.x, a!.y);
    context.lineTo(b!.x, b!.y);
    context.stroke();
    context.setLineDash([]);
    for (const point of display) {
      context.beginPath();
      context.arc(point!.x, point!.y, 7, 0, Math.PI * 2);
      context.fillStyle = 'rgba(20, 22, 26, 0.7)';
      context.fill();
      context.strokeStyle = calibration.value ? '#7fd4a8' : '#ffd479';
      context.lineWidth = 2;
      context.stroke();
    }
  } else if (display.length === 1) {
    context.beginPath();
    context.arc(display[0]!.x, display[0]!.y, 7, 0, Math.PI * 2);
    context.strokeStyle = '#ffd479';
    context.lineWidth = 2;
    context.stroke();
  }

  // 甲面十字准星：标出这一读数取自哪一枚（大号读数当前跟的是 activeFinger）
  const center = activeNailCenter();
  if (center && calibration.value) {
    const marker = toDisplay({ x: center.x * frame.width, y: center.y * frame.height });
    if (marker) {
      const arm = 10;
      context.strokeStyle = 'rgba(215, 196, 163, 0.9)';
      context.lineWidth = 1.5;
      context.beginPath();
      context.moveTo(marker.x - arm, marker.y);
      context.lineTo(marker.x + arm, marker.y);
      context.moveTo(marker.x, marker.y - arm);
      context.lineTo(marker.x, marker.y + arm);
      context.stroke();
    }
  }
}

/** ?mirror=0/1 覆盖默认镜像（dev 对拍用；默认前置镜像、后置不镜像）。 */
function mirrorOverride(): boolean | null {
  const flag = query('mirror');
  if (flag === '1') return true;
  if (flag === '0') return false;
  return null;
}

/**
 * 把会话的视频元素挂进舞台容器（动态 createElement 的节点拿不到 scoped 样式，必须挂模板容器），
 * 顺带把取景参数读到 HUD，并在元数据到达时重算叠加层位置。
 */
function attachCamera(session: Awaited<ReturnType<typeof startCamera>>) {
  cameraSlot.value?.querySelector('video')?.remove();
  cameraSlot.value?.append(session.video);
  facing.value = session.facing;
  mirrored.value = mirrorOverride() ?? session.facing === 'user';
  const stream = session.video.srcObject;
  const settings =
    typeof MediaStream !== 'undefined' && stream instanceof MediaStream
      ? stream.getVideoTracks()[0]?.getSettings?.() ?? {}
      : {};
  const width = settings.width ?? session.video.videoWidth;
  const height = settings.height ?? session.video.videoHeight;
  const rate = settings.frameRate ? `@${Math.round(settings.frameRate)}fps` : '';
  cameraInfo.value =
    session.facing === 'file'
      ? `取景 文件视频 ${width}×${height}`
      : `取景 ${settings.facingMode ?? session.facing} ${width}×${height}${rate}`;
  live.value = true;
  // 元数据晚到（首帧还没有尺寸）时 cover 换算会算出 0×0，叠加层就偏了：等真实尺寸到了再算一次
  if (session.video.videoWidth) fitOverlay();
  else session.video.addEventListener('loadedmetadata', () => fitOverlay(), { once: true });
  // 轨道参数中途变化（前后台切换、系统改分辨率）也要跟着重算
  session.video.addEventListener('resize', fitOverlay);
}

/** 停掉当前摄像头会话并摘掉视频元素（切前后摄/重试/卸载共用，避免设备流泄漏）。 */
function stopCamera() {
  camera?.stop();
  camera = undefined;
  live.value = false;
  cameraInfo.value = '';
  cameraSlot.value?.querySelector('video')?.remove();
  previewFrame?.remove();
  previewFrame = undefined;
}

/** 展示与关键点属于同一帧的背景；连续视频只作为采集源，不让旧叠加追逐已前进的视频。 */
function presentTrackedFrame(source: HTMLCanvasElement) {
  if (!cameraSlot.value || !camera) return;
  if (!previewFrame) {
    previewFrame = document.createElement('canvas');
    previewFrame.className = 'tracked-preview';
    cameraSlot.value.append(previewFrame);
    fitOverlay();
  }
  if (previewFrame.width !== source.width) previewFrame.width = source.width;
  if (previewFrame.height !== source.height) previewFrame.height = source.height;
  const context = previewFrame.getContext('2d');
  if (!context) throw new Error('无法显示已追踪画面');
  context.drawImage(source, 0, 0);
  camera.video.style.visibility = 'hidden';
  sceneDirty = true;
  renderOnce?.();
}

/** 掐掉所有长生命周期资源（重试与卸载共用）。 */
function stopAll() {
  if (coverageMode) clearCoverageTrace();
  cancelRefinement();
  bootRevision++;
  assetRequest?.abort();
  designLoading.value = false;
  assetLoader?.dispose();
  assetLoader = undefined;
  running = false;
  loopToken += 1;
  frozen.value = false;
  sessionReady.value = false;
  handVisible.value = false;
  tracker?.dispose();
  tracker = undefined;
  rfLocator?.dispose();
  rfLocator = undefined;
  stopCamera();
  renderer?.setAnimationLoop(null);
  appearance?.dispose();
  appearance = undefined;
  reliefAvailable.value = false;
  environmentTarget?.dispose();
  environmentTarget = undefined;
  renderer?.dispose();
  renderer?.forceContextLoss();
  renderer = undefined;
  renderLoop = undefined;
  renderOnce = undefined;
  clearAlpha();
  if (nail) disposeTree(nail);
  nail = undefined;
  const retired = segmenter;
  segmenter = undefined;
  segmentRetirement = retired?.dispose?.().catch(() => undefined) ?? segmentRetirement;
  segmenting = false;
  segmentStartedAt = null;
  segmentCostMs = null;
  segmentOrigin = null;
  segmentLabel = '';
  segInfo.value = '';
  performanceNotice.value = '';
  performanceState = { quality: 'segmented', lowSince: null };
  resetSmoothing();
  overlaySlot.value?.querySelector('canvas')?.remove();
}

/** 失败后一键重试：整条链路重来（含追踪与分割模型），不再要求用户刷新页面。 */
async function retry() {
  if (switching.value) return;
  switching.value = true;
  failure.value = null;
  failed.value = '';
  status.value = '正在重试…';
  try {
    stopAll();
    await boot();
  } catch (error) {
    failed.value = `重试失败（${errorText(error)}）`;
    status.value = '';
  } finally {
    switching.value = false;
  }
}

/** 用户切换时完整重开会话，不在一段追踪中混用两轨 ROI、mask 和滤波状态。 */
async function selectTrackingMode(mode: 'stable' | 'fast') {
  if (mode === trackingMode.value || switching.value) return;
  trackingMode.value = mode;
  await retry();
}

async function selectPrecision(enabled: boolean) {
  if (enabled === highPrecision.value || switching.value) return;
  highPrecision.value = enabled;
  measuring.value = false;
  await retry();
}

function selectFinish(next: FinishPreset) {
  if (!appearance?.apply(next)) return;
  finish.value = next;
  if (latestKeypoints && handVisible.value) applyAnchor(latestKeypoints, indexAnchor(latestKeypoints));
  renderOnce?.();
}

async function saveTryonFrame() {
  const video = camera?.video, canvas = renderer?.domElement, stage = host.value;
  if (!video || !canvas || !stage || !sessionReady.value || saving.value) return;
  saving.value = true;
  const revision = bootRevision;
  captureMessage.value = '';
  try {
    renderOnce?.();
    if (latestKeypoints && handVisible.value) applyAnchor(latestKeypoints, indexAnchor(latestKeypoints));
    renderOnce?.();
    const image = composeTryonFrame(previewFrame ?? video, canvas, { width: stage.clientWidth, height: stage.clientHeight }, mirrored.value, comparing.value ? comparePercent.value / 100 : 1);
    const blob = await new Promise<Blob>((resolve, reject) => image.toBlob(result => result ? resolve(result) : reject(new Error('保存失败，请重试或使用系统截图。')), 'image/png'));
    if (revision !== bootRevision || !sessionReady.value) return;
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `湖湘非遗-试戴-${new Date().toISOString().replace(/[:.]/g, '-')}.png`;
    document.body.append(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 30_000);
    captureMessage.value = '已发起保存。图片仅保存在本机；若未下载，可用系统截图。';
  } catch (error) { if (revision === bootRevision) captureMessage.value = errorText(error); }
  finally { saving.value = false; }
}

/** 切前后摄：手模自拍常用前置，单手近景常用后置（清晰度更高，便于量尺寸）。 */
async function switchCamera() {
  if (switching.value || !camera || camera.facing === 'file') return;
  switching.value = true;
  const next: Facing = camera.facing === 'user' ? 'environment' : 'user';
  const resume = running;
  const revision = bootRevision;
  loopToken++;
  resetSmoothing();
  if (nail) nail.visible = false;
  try {
    stopCamera();
    // 先停旧流再开新流：移动端同时开两路前后摄像头常报 NotReadableError
    const session = await startCamera(undefined, { facing: next });
    if (revision !== bootRevision) { session.stop(); return; }
    camera = session;
    attachCamera(session);
    frozen.value = false;
    resetSmoothing();
    // 换了取景（视角/分辨率都变了）：旧 mask 与位姿不再有意义，下一次立刻重测
    segmentStartedAt = null;
    segmentOrigin = null;
    void trackEvent('tryon.camera.switched', { facing: next });
    // 旧循环会在 token 检查处退出；这里用新 token 起一个，避免"切完就不动了"
    if (resume) void loop();
  } catch (error) {
    if (revision !== bootRevision) return;
    failure.value = cameraFailure(error);
    stopAll();
  } finally {
    switching.value = false;
  }
}

/** 定格：停画面也停追踪（省电），贴好的甲片留在最后一位姿上；再点继续。 */
function toggleFreeze() {
  if (!camera || !sessionReady.value || switching.value) return;
  // 先按实时新鲜度锁定最后一次显示，再冻结；不能借冻结豁免复活过期锚点。
  if (!frozen.value && latestKeypoints && handVisible.value) applyAnchor(latestKeypoints, indexAnchor(latestKeypoints));
  frozen.value = !frozen.value;
  cancelRefinement();
  if (frozen.value) {
    camera.video.pause();
    // 让在跑的循环退出：定格后手指不再移动，继续推理纯属白耗电
    loopToken += 1;
    renderer?.setAnimationLoop(null);
    // 只对刚核验仍可见的甲面锁定原位姿，避免把平滑滞后保存在定格图上。
    if (latestKeypoints && handVisible.value && nail?.visible) applyAnchor(latestKeypoints, indexAnchor(latestKeypoints));
    renderOnce?.();
  } else {
    resetSmoothing();
    void camera.video.play().catch((error) => {
      stopAll();
      failure.value = cameraFailure(error);
    });
    if (renderLoop) renderer?.setAnimationLoop(renderLoop);
    performanceState = { quality: rfLocator || performanceState.quality === 'segmented' ? 'segmented' : 'keypoints', lowSince: null };
    performanceNotice.value = '';
    // 画面对齐关系可能变了（手机被挪动过），下一次出现要立刻重测而不是等上个间隔
    segmentStartedAt = null;
    segmentOrigin = null;
    if (running) void loop();
  }
}

function cancelRefinement() {
  refinementRevision++;
  refinementRequest?.abort();
  clearTimeout(refinementTimer);
  refining.value = false;
  freezeConfirmed.value = false;
  refinedResult.value = null;
  refinedIndex.value = -1;
  refineMessage.value = '';
  refineError.value = '';
  refinementFrame = undefined;
  refinementKey = '';
  refinementDigest = '';
}

/** 上传只取无叠加、无镜像的原视频帧；超预算等比缩小，不放大小图。 */
async function frozenFrame(): Promise<Blob> {
  const video = camera?.video;
  if (!video?.videoWidth || !video.videoHeight || !frozen.value) throw new Error('请先定格有效画面。');
  const source = previewFrame ?? video;
  const width = previewFrame?.width ?? video.videoWidth;
  const height = previewFrame?.height ?? video.videoHeight;
  const scale = Math.min(1, 1920 / Math.max(width, height));
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(width * scale);
  canvas.height = Math.round(height * scale);
  const context = canvas.getContext('2d');
  if (!context) throw new Error('暂时无法读取定格画面。');
  context.drawImage(source, 0, 0, canvas.width, canvas.height);
  return new Promise((resolve, reject) => canvas.toBlob(blob => blob ? resolve(blob) : reject(new Error('定格画面保存失败。')), 'image/png'));
}

/** 所选甲面只在冻结帧内贴合；不把AI分割写入毫米或尺寸档案。 */
function pickRefinedNail(index: number) {
  const result = refinedResult.value;
  const video = camera?.video;
  if (!result || !video || !nail || !frozen.value || !latestKeypoints) return;
  try {
    const frame = { width: video.videoWidth, height: video.videoHeight };
    const selected = frozenSelection(result, index, frame);
    const tips = FINGERS.filter(f => hasFingerLandmarks(latestKeypoints!, f)).map(f => fingerPoints(latestKeypoints!, f).tip);
    const tip = closestFrozenTip(tips, selected.pose, frame);
    if (!tip) throw new Error('未找到手指方向，请重新定格。');
    const placement = placementFromMask(selected.pose, tip, frame, nailAspect);
    if (!placement) throw new Error('无法贴合该甲面，请重新定格。');
    applyAlpha(alignNailMask(selected.mask, selected.size, selected.pose, selected.crop, frame, tip), selected.size);
    nail.matrixAutoUpdate = false;
    nail.matrix.fromArray(nailScreenMatrix(placement, frame));
    nail.matrixWorldNeedsUpdate = true;
    nail.visible = true;
    refinedIndex.value = index;
    refineError.value = '';
    renderOnce?.();
  } catch (error) { refineError.value = errorText(error); }
}

async function refineFrozenFrame() {
  if (!canRefine.value || !freezeConfirmed.value || refining.value) return;
  const revision = refinementRevision;
  refinementRequest?.abort();
  const controller = new AbortController();
  refinementRequest = controller;
  const stillCurrent = () => revision === refinementRevision && frozen.value;
  const current = () => stillCurrent() && !controller.signal.aborted;
  const timeout = setTimeout(() => controller.abort(), 60_000);
  refining.value = true;
  refineError.value = '';
  refineMessage.value = '正在提交当前定格帧…';
  try {
    let frame = refinementFrame;
    if (!frame) {
      frame = await frozenFrame();
      if (!current()) return;
      refinementFrame = frame;
    }
    if (!refinementDigest && crypto.subtle) {
      const bytes = await crypto.subtle.digest('SHA-256', await frame.arrayBuffer());
      if (!current()) return;
      refinementDigest = Array.from(new Uint8Array(bytes), b => b.toString(16).padStart(2, '0')).join('');
    }
    if (!current()) return;
    refinementKey ||= newRequestId();
    let task = await createFrozenTask(query('assetId'), frame, true, refinementKey, controller.signal);
    const deadline = performance.now() + 60_000;
    while (current()) {
      if (task.assetId !== query('assetId')) throw new Error('精修结果与当前设计不一致，请重新定格。');
      if (refinementDigest && task.sourceSha256 !== refinementDigest) throw new Error('精修结果与当前定格帧不一致，请重新定格。');
      refineMessage.value = task.message;
      if (task.status === 'DONE') {
        refinedResult.value = task.result;
        // 仅调整显示顺序，不声称自动识别拇指/食指；用户明确选择甲面。
        refinedResult.value?.nails.sort((a, b) => a.box[0] - b.box[0]);
        pickRefinedNail(0);
        return;
      }
      if (task.status === 'FAILED_FINAL' || task.status === 'EXPIRED') throw new Error(task.message);
      if (performance.now() >= deadline) throw new Error('精修仍在处理中，可重试查询或继续实时试戴。');
      await new Promise<void>((resolve, reject) => {
        const abort = () => { clearTimeout(refinementTimer); reject(new DOMException('已取消', 'AbortError')); };
        refinementTimer = setTimeout(() => { controller.signal.removeEventListener('abort', abort); resolve(); }, 1000);
        controller.signal.addEventListener('abort', abort, { once: true });
      });
      if (!current()) return;
      task = await getFrozenTask(task.taskId, controller.signal);
    }
  } catch (error) {
    if (stillCurrent()) { refineError.value = controller.signal.aborted ? '精修等待超时，可重试或继续实时试戴。' : errorText(error); refineMessage.value = ''; }
  } finally {
    clearTimeout(timeout);
    if (stillCurrent()) refining.value = false;
  }
}

async function loop() {
  const token = ++loopToken;
  let frames = 0;
  let lastSample = performance.now();
  let frameAt = -Infinity;
  let videoTime = -Infinity;
  const trackingFrame = createTrackingFrame();
  while (running && token === loopToken && camera && tracker && nail) {
    const waitingAt = performance.now();
    await new Promise<void>((resolve) => requestAnimationFrame(() => resolve()));
    const waitingMs = performance.now() - waitingAt;
    if (!running || token !== loopToken || !camera || !tracker || !nail) return;
    if (document.hidden || frozen.value) return;
    if (performance.now() - frameAt < FRAME_INTERVAL_MS) continue;
    // 回放循环或用户 seek 后，旧 ROI 和传播基准不属于新帧。
    if (camera.video.currentTime < videoTime) {
      tracker.reset();
      resetSmoothing();
    }
    videoTime = camera.video.currentTime;
    frameAt = performance.now();
    const source = trackingFrame.capture(camera.video);
    const snapshot = { capturedAt: frameAt, mediaTime: videoTime, frame: { width: source.width, height: source.height } };
    const trackedAt = performance.now();
    let hands: TrackedHand[];
    try {
      hands = await tracker.detect(source);
    } catch (error) {
      if (token !== loopToken) return;
      stopAll();
      failed.value = `手部追踪已暂停（${errorText(error)}），请重试或查看 3D 展示。`;
      return;
    }
    if (!running || token !== loopToken || !camera || !nail) return;
    if (probeMode) trackingDiagnostics.value = `调度等待 ${waitingMs.toFixed(1)}ms · 追踪 ${(performance.now() - trackedAt).toFixed(1)}ms`;
    const hand = hands[0];
    handVisible.value = !!hand;
    frames += 1;
    if (frames % LIGHT_EVERY === 0) sampleLight();
    if (hand) {
      const anchor = indexAnchor(hand.keypoints);
      // 标定与尺度传播都要用最近一帧的关键点，先存下来
      latestKeypoints = hand.keypoints;
      latestTrackedAt = snapshot.capturedAt;
      if (syntheticMode) {
        // 合成 mask 位姿（给了就走 mask 分支）：视频里没有真手，分割不可用，位姿只能直接给。
        // 关键点已在 buildSyntheticHand 里按位姿反推过，这里只是把位姿灌进各指状态
        const spec = syntheticSpec();
        if (spec) syncSyntheticFingers(spec, hand);
      }
      updateArReading(hand);
      // 降频：按上一次推理的实测耗时算这次该不该跑（见 tryon/segmentationPlan）。
      // 不 await：推理的耗时由调度器管（慢速档自动退到 2~3 次/秒），渲染帧不被它阻塞。
      const plan = planSegmentation({
        nowMs: performance.now(),
        lastStartedMs: segmentStartedAt,
        lastCostMs: segmentCostMs,
        hasMask: FINGERS.some((finger) => Boolean(fingerState[finger].pose)),
        busy: segmenting,
        // "手动了"以食指指尖为代理：整只手是一起动的，而轮转本身不算移动
        fingerMovedPx: fingerMovedPixels(anchor),
      });
      segmentIntervalMs = plan.intervalMs;
      // 轮转：只把**有关键点**的手指放进候选，否则漏点的指头会永远被选中
      // （它拿不到 maskAtMs，round-robin 每次都判它"最旧"），白耗一次推理
      const candidates = (measuring.value ? FINGERS : [DEFAULT_FINGER]).filter((finger) => hasFingerLandmarks(hand.keypoints, finger));
      const rotation: Partial<Record<FingerKey, number>> = {};
      for (const finger of candidates) rotation[finger] = fingerState[finger].maskAtMs;
      // segmenter 不可用（模型没拷/合成手）就不要转：轮转的目的是"轮流重测"，
      // 没有推理可跑时它只会让高亮在五指间空闪、大号读数一路"测量中"
      // RF同样遵守30%时间预算；不使用轻量分割的“无mask立即重试/移动提前跑”分支。
      const ready = rfLocator ? !segmenting && (segmentStartedAt === null || performance.now() - segmentStartedAt >= plan.intervalMs) : plan.run;
      if (performanceState.quality === 'segmented' && ready && candidates.length && (segmenter || rfLocator)) {
        const target = nextFingerToSegment(rotation, candidates);
        // 只在**真的要跑**的时候切高亮：等待帧里大号读数该继续显示刚测过的那根，
        // 而不是提前跳到下一根（那根此刻还没读数，界面会闪成"测量中"）
        activeFinger.value = target;
        segmenting = true;
        segmentStartedAt = performance.now();
        segmentOrigin = { x: anchor.x, y: anchor.y };
        reusedInLastCycle = reusedFrames;
        reusedFrames = 0;
        const started = segmentStartedAt;
        const revision = bootRevision;
        const work = rfLocator ? analyseRf(hand, source, snapshot) : analyse(hand, target, source);
        void work.finally(() => {
          if (revision !== bootRevision) return;
          // 记整个 analyse 的墙钟耗时（含裁剪与后处理）——单线程 WASM 下这就是被占住的主线程时间
          segmentCostMs = performance.now() - started;
          segmenting = false;
        });
      } else {
        reusedFrames += 1;
      }
      applyAnchor(hand.keypoints, anchor);
      // 准星跟着手走：分割轮转后同一根手指可能隔几拍才刷新，画布必须逐帧重绘
      // （合并线是静态的，一起重画的代价只是几次描边）
      if (measuring.value) drawArLayer();
    } else {
      nail.visible = false;
      // 位姿与读数一起作废：AR 读数对手没了就不成立，留着就是上一帧的假数
      resetSmoothing();
      // 手离开画面：下一次出现要立刻重测，别等上一次的间隔
      segmentStartedAt = null;
      segmentOrigin = null;
      reusedFrames = 0;
      latestKeypoints = null;
    }
    presentTrackedFrame(source);
    if (coverageMode) latestCoverageFrame = hand ? { ...snapshot, points: Object.fromEntries(Object.entries(hand.keypoints).map(([name, point]) => [name, { ...point }])) as HandKeypoints } : null;
    const now = performance.now();
    if (now - lastSample >= 1000) {
      fps.value = Math.round((frames * 1000) / (now - lastSample));
      frames = 0;
      lastSample = now;
      let next = samplePerformance(performanceState, {
        nowMs: now, fps: fps.value, hasHand: !!hand, active: sessionReady.value && !frozen.value && !document.hidden,
      });
      if (next.quality !== performanceState.quality) {
        if (rfLocator) {
          toggleFreeze();
          next = { quality: 'frozen', lowSince: null };
          performanceNotice.value = '高精度定位运行较慢，已定格。可继续或切换普通贴合。';
        } else if (next.quality === 'keypoints') {
          resetSmoothing();
          performanceNotice.value = '当前设备运行较慢，已切换关键点贴合。你仍可定格或查看 3D。';
        } else {
          toggleFreeze();
          performanceNotice.value = '当前设备持续运行较慢，已定格画面。可继续试戴或查看 3D。';
        }
      }
      performanceState = next;
      // HUD 每秒拼一次，避免每帧写响应式数据
      if (segmentLabel) {
        segInfo.value = segmentCostMs === null ? segmentLabel
          : `${segmentLabel} · 间隔 ${(segmentIntervalMs / 1000).toFixed(1)}s · 复用 ${reusedInLastCycle} 帧`;
      }
    }
  }
}

/** RF返回的是捕获帧，依会话代次和帧龄拒收；渲染用该帧关键点传播到当前帧。 */
async function analyseRf(hand: TrackedHand, source: HTMLCanvasElement, snapshot: { capturedAt: number; mediaTime?: number; frame: { width: number; height: number } }) {
  const locator = rfLocator, video = camera?.video;
  if (!locator || !video) return;
  const revision = segmentationRevision, { capturedAt, frame } = snapshot;
  const points = Object.fromEntries(Object.entries(hand.keypoints).map(([name, point]) => [name, { ...point }])) as HandKeypoints;
  let captureImage: string | undefined;
  if (coverageMode && coverageArmed.value) {
    try { captureImage = source.toDataURL('image/png'); }
    catch (error) { coverageArmed.value = false; coverageMessage.value = errorText(error); }
  }
  const state = fingerState[DEFAULT_FINGER];
  const reject = (message: string) => {
    state.rfHidden = true;
    state.pose = undefined;
    state.offset = undefined;
    const attempt = segmentAttempt(state.failures ?? 0, false);
    state.failures = attempt.failures;
    if (attempt.expired) state.rfAnchor = undefined;
    clearAlpha();
    if (nail) nail.visible = false;
    segmentLabel = '';
    segInfo.value = message;
    renderOnce?.();
  };
  try {
    const result = await locator.detect(source, frame);
    if (revision !== segmentationRevision || frozen.value || locator !== rfLocator) return;
    state.maskAtMs = performance.now();
    if (video.videoWidth !== frame.width || video.videoHeight !== frame.height) {
      reject('取景已变化，正在重新定位'); state.rfAnchor = undefined; return;
    }
    if (performance.now() - capturedAt > RF_FRAME_MAX_AGE_MS) { reject('定位结果已过期，请保持手部稳定或切换普通贴合'); return; }
    const selected = associateNail(result.nails, points, frame, state.rfAnchor);
    if (probeMode) fitDiagnostics.value = JSON.stringify({ mode: 'rf', capturedAt, ageMs: performance.now() - capturedAt, detections: result.nails.map(n => ({ query: n.query, score: n.score, crop: n.crop })), selected: selected.nail?.query ?? null, reason: selected.reason });
    if (!selected.nail || !selected.pose) { reject(selected.reason); return; }
    if (!state.pose) { nailX.reset(); nailY.reset(); angleFilter.reset(); rfPosition.reset(); }
    state.rfAnchor = { nail: selected.nail, pose: selected.pose, points, frame, capturedAt };
    state.pose = selected.pose;
    state.offset = undefined;
    state.rfHidden = false;
    state.failures = 0;
    const p = fingerPoints(points, DEFAULT_FINGER);
    const aligned = alignNailMask(selected.nail.mask, selected.nail.size, selected.pose, selected.nail.crop, frame, p.tip);
    applyAlpha(aligned, selected.nail.size);
    segmentLabel = probeMode ? `高精度定位 ${result.milliseconds.toFixed(0)}ms · 帧龄 ${(performance.now() - capturedAt).toFixed(0)}ms` : '食指甲面已定位';
    segInfo.value = segmentLabel;
    // 异步定位不能再等下一次rAF追踪才显示；以最新配对关键点传播并立即重画。
    if (latestKeypoints && handVisible.value) {
      applyAnchor(latestKeypoints, indexAnchor(latestKeypoints));
      renderOnce?.();
    }
    if (captureImage && coverageArmed.value) recordCoverageTrace({ ...snapshot, mediaTime: snapshot.mediaTime!, points, imagePng: captureImage }, selected.nail, selected.pose, aligned);
  } catch (error) {
    if (revision === segmentationRevision && locator === rfLocator && !frozen.value) reject(`甲面定位暂不可用（${errorText(error)}）`);
  }
}

function clearCoverageTrace() {
  if (coverageUrl.value) URL.revokeObjectURL(coverageUrl.value);
  coverageUrl.value = '';
  coverageArmed.value = false;
  coverageMessage.value = '';
  latestCoverageFrame = null;
}

function armCoverageTrace() {
  clearCoverageTrace();
  coverageArmed.value = true;
  coverageMessage.value = '等待下一次有效定位；仅保存到本机，不上传。';
}

/** 在同一绘制任务内读取已显示背景、叠加和矩阵；不在下一帧重新截取视频。 */
function recordCoverageTrace(capture: CoverageFrame & { imagePng: string }, selected: import('../tryon/rfNailDecode').RfNail, pose: MaskPose, alpha: Uint8Array) {
  coverageArmed.value = false;
  try {
    if (!nail?.visible || !previewFrame || !renderer || !latestCoverageFrame || !lastPlacement) throw new Error('尚无配对显示帧，请重新采集');
    const capturePlacement = nailPlacement({ pose, keypoints: capture.points, frame: capture.frame, aspect: nailAspect });
    const propagated = propagateRfPose({ nail: selected, pose, points: capture.points, frame: capture.frame, capturedAt: capture.capturedAt }, latestCoverageFrame.points, latestCoverageFrame.frame);
    const displayPlacement = propagated && nailPlacement({ pose: propagated, keypoints: latestCoverageFrame.points, frame: latestCoverageFrame.frame, aspect: nailAspect });
    if (!capturePlacement || !displayPlacement) throw new Error('诊断传播位姿无效');
    const meshes: CoverageMesh[] = [];
    nail.traverse(child => {
      const mesh = child as THREE.Mesh;
      if (!mesh.isMesh) return;
      const position = mesh.geometry.getAttribute('position'), uv = mesh.geometry.getAttribute('uv1');
      if (!position || !uv) throw new Error('网格缺少诊断坐标');
      const positions: number[] = [], uv1: number[] = [];
      for (let i = 0; i < position.count; i++) { positions.push(position.getX(i), position.getY(i), position.getZ(i)); uv1.push(uv.getX(i), uv.getY(i)); }
      const index = mesh.geometry.index;
      const indices = Array.from({ length: index ? index.count : position.count }, (_, i) => index ? index.getX(i) : i);
      const materials = Array.isArray(mesh.material) ? mesh.material : [mesh.material];
      meshes.push({ name: mesh.name, positions, uv1, indices, matrix: mesh.matrix.toArray(), sides: materials.map(material => material.side) });
    });
    const trace = makeCoverageTrace({
      capture: { ...capture, matrix: nailScreenMatrix(capturePlacement, capture.frame) }, nail: selected, pose, alpha, meshes, aspect: nailAspect, mirrored: mirrored.value,
      display: { ...latestCoverageFrame, renderedAt: performance.now(), imagePng: previewFrame.toDataURL('image/png'), overlayPng: renderer.domElement.toDataURL('image/png'),
        matrix: nail.matrix.toArray(), unfilteredMatrix: nailScreenMatrix(displayPlacement, latestCoverageFrame.frame), visible: nail.visible, placement: lastPlacement as import('../tryon/nailPlacement').NailPlacement,
        rendererSize: { width: renderer.domElement.width, height: renderer.domElement.height } },
    });
    coverageUrl.value = URL.createObjectURL(new Blob([JSON.stringify(trace)], { type: 'application/json' }));
    coverageMessage.value = `已配对：定位帧 ${capture.mediaTime.toFixed(3)}s → 显示帧 ${latestCoverageFrame.mediaTime.toFixed(3)}s。可下载诊断。`;
  } catch (error) { coverageMessage.value = `诊断未保存：${errorText(error)}`; }
}

function pauseWhenHidden() {
  if (document.hidden && sessionReady.value && !frozen.value) {
    toggleFreeze();
    performanceNotice.value = '页面切到后台，已暂停试戴；返回后点继续。';
  }
}

/** 指尖自上次分割以来移动了多少（视频像素）。没有基准时给 0，让预算规则先跑起来。 */
function fingerMovedPixels(anchor: Anchor): number {
  const video = camera?.video;
  if (!segmentOrigin || !video?.videoWidth || !video?.videoHeight) return 0;
  const dx = (anchor.x - segmentOrigin.x) * video.videoWidth;
  const dy = (anchor.y - segmentOrigin.y) * video.videoHeight;
  return Math.hypot(dx, dy);
}

/**
 * 分割 + 位姿：裁剪**指定手指**的指尖 → mask → 取最近连通域 → PCA 位姿 → 更新该指状态。
 *
 * <p>按手指分开存（`fingerState[finger]`），这样五指都能各自积累位姿，而一次推理仍只裁一根
 * （轮转由调用方决定裁哪根）。**alpha 贴图只对食指更新**：贴图是给那枚渲染出来的甲片用的，
 * 拿中指轮廓去裁食指甲片显然是错的。
 *
 * <p>失败也要**记账**（`maskAtMs` 记的是"最近一次尝试"而不是"最近一次成功"）：否则一根
 * 抠不出 mask 的手指（指甲被遮住/卷曲/裁剪框里没指甲）会一直判为"最旧"，轮转永远停在它身上，
 * 别的手指再也刷不到，读数就悄悄停在最后一次成功的样子。
 *
 * <p>但"保留上一次位姿"只该容忍单帧抖动：连着 {@link MAX_SEGMENT_FAILURES} 次都拿不到，
 * 说明这一枚指甲**已经不在画面里了**（被挡住/蜷起/移出），位姿就判过期并作废——
 * 否则面板上会一直挂着一个不再更新的数，而用户看不出它已经不作数了（读数由 `updateArReading`
 * 的 `!state.pose` 分支跟着清掉）。
 */
async function analyse(hand: TrackedHand, finger: FingerKey, source: HTMLCanvasElement | HTMLVideoElement = camera!.video) {
  if (!segmenter || !camera || !nail) return;
  const { videoHeight, videoWidth } = camera.video;
  if (!videoWidth || !videoHeight) return;
  if (!hasFingerLandmarks(hand.keypoints, finger)) return; // 模型漏点就不该对这根跑
  const state = fingerState[finger];
  const points = fingerPoints(hand.keypoints, finger);
  const distalCrop = fingerCrop(points.mcp, points.tip, videoWidth, videoHeight, undefined, points.dip);
  const crop = state.wideCrop
    ? fingerRecoveryCrop([points.mcp, points.pip, points.dip, points.tip].filter(Boolean), videoWidth, videoHeight)
    : distalCrop;
  const revision = segmentationRevision;

  /** 记一次尝试：成功清零、失败累加，到上限就把这一指的位姿作废。 */
  const record = (ok: boolean) => {
    const outcome = segmentAttempt(state.failures ?? 0, ok);
    state.failures = outcome.failures;
    if (!outcome.expired) return;
    state.pose = undefined;
    state.offset = undefined;
    state.wideCrop = true;
    if (finger === DEFAULT_FINGER) {
      clearAlpha();
      // 重获甲面必须从新位置起算，不能从已经作废的甲面缓慢滑回。
      nailX.reset();
      nailY.reset();
      angleFilter.reset();
    }
  };

  try {
    const result = await segmenter.segment(source, crop);
    if (revision !== segmentationRevision || frozen.value) return;
    // 大框可能包含邻甲；仍以原远节裁框中心选目标，不改为整根手指的大框中心。
    const targetX = (distalCrop.x + distalCrop.width / 2 - crop.x) / crop.width * result.size;
    const targetY = (distalCrop.y + distalCrop.height / 2 - crop.y) / crop.height * result.size;
    const component = nearestComponent(result.mask, result.size, targetX, targetY);
    const found = maskPose(component, result.size, crop, videoWidth, videoHeight);
    const touchesBorder = maskTouchesBorder(component, result.size);
    const quality = evaluateMaskQuality({
      coverage: found?.coverage ?? 0,
      touchesBorder,
    });
    if (typeof probeMode !== 'undefined' && probeMode && finger === DEFAULT_FINGER) {
      fitDiagnostics.value = JSON.stringify({ crop, wide: state.wideCrop, target: [targetX, targetY], found, quality, failures: state.failures });
    }
    state.maskAtMs = performance.now();
    if (touchesBorder) {
      segmentLabel = '';
      segInfo.value = `${FINGER_LABELS[finger]}甲面靠近裁剪边缘，正在重新定位`;
      state.wideCrop = true;
      record(false);
      return;
    }
    if (!found || !quality.accepted) {
      segmentLabel = '';
      const reason = quality.reasons.includes('border')
        ? '甲面靠近裁剪边缘'
        : quality.reasons.includes('coverage')
          ? '甲面轮廓不完整'
          : '甲面轮廓未确认';
      segInfo.value = `${FINGER_LABELS[finger]} ${reason}，请保持指甲完整入镜`;
      record(false);
      return;
    }
    record(true);
    if (state.wideCrop && maskFitsCrop(component, result.size, crop, distalCrop)) state.wideCrop = false;
    state.pose = found;
    state.offset = localOffset(found, points.tip, points.dip, { width: videoWidth, height: videoHeight });
    segmentLabel =
      `${FINGER_LABELS[finger]} 分割 ${result.provider} ${result.milliseconds.toFixed(0)}ms` +
      ` · 覆盖 ${(found.coverage * 100).toFixed(1)}%`;
    segInfo.value = segmentLabel;
    if (finger === DEFAULT_FINGER) {
      applyAlpha(alignNailMask(component, result.size, found, crop, { width: videoWidth, height: videoHeight }, points.tip), result.size);
    }
  } catch (error) {
    if (revision !== segmentationRevision || frozen.value) return;
    // 单帧失败不致命：保留上一次位姿与贴图，但下一次轮转该轮到别的指头
    state.maskAtMs = performance.now();
    record(false);
    segmentLabel = '';
    segInfo.value = `分割失败（${errorText(error)}）`;
  }
}

/**
 * 方案 §4 AR-3：取视频帧的平均亮度/色温，平滑后调灯光——室内白光/暖光下甲片高光都跟得上环境。
 * 取 16×16 小图就够（只要均值），每 10 帧一次，基本不占帧预算。
 */
function sampleLight() {
  const video = camera?.video;
  if (!video || !video.videoWidth) return;
  lightCanvas.width = LIGHT_SAMPLE_SIZE;
  lightCanvas.height = LIGHT_SAMPLE_SIZE;
  const context = lightCanvas.getContext('2d', { willReadFrequently: true });
  if (!context) return;
  context.drawImage(video, 0, 0, LIGHT_SAMPLE_SIZE, LIGHT_SAMPLE_SIZE);
  const estimate = estimateLight(
    context.getImageData(0, 0, LIGHT_SAMPLE_SIZE, LIGHT_SAMPLE_SIZE).data,
  );
  const intensity = lightIntensity.filter(estimate.intensity);
  const tint = estimate.color.map((value, index) => lightTint[index]!.filter(value));
  if (keyLight) {
    keyLight.intensity = 2 * intensity;
    keyLight.color.setRGB(tint[0]!, tint[1]!, tint[2]!);
  }
  if (fillLight) {
    fillLight.intensity = 0.8 * intensity;
    fillLight.color.setRGB(tint[0]!, tint[1]!, tint[2]!);
  }
}

/** §4 AR-4：回退到关键点贴合时，不能继续用过期 mask 裁剪甲片。 */
function clearAlpha() {
  const previous = alphaTexture;
  if (!previous) return;
  nail?.traverse((child) => {
    const mesh = child as THREE.Mesh;
    if (!mesh.isMesh) return;
    const materials = Array.isArray(mesh.material) ? mesh.material : [mesh.material];
    for (const material of materials) {
      const target = material as THREE.MeshStandardMaterial;
      if (target.alphaMap !== previous) continue;
      target.alphaMap = null;
      target.needsUpdate = true;
    }
  });
  previous.dispose();
  alphaTexture = undefined;
}

/** 方案 §4 AR-2 Step 3①：mask 当 alphaMap 用，甲片边缘跟着指甲轮廓裁。 */
function applyAlpha(mask: Uint8Array, size: number) {
  if (!nail) return;
  const canvas = maskToAlphaCanvas(mask, size);
  if (alphaTexture) {
    alphaTexture.image = canvas;
    alphaTexture.needsUpdate = true;
  } else {
    alphaTexture = new THREE.CanvasTexture(canvas);
    alphaTexture.channel = 1;
  }
  nail.traverse((child) => {
    const mesh = child as THREE.Mesh;
    if (!mesh.isMesh) return;
    const materials = Array.isArray(mesh.material) ? mesh.material : [mesh.material];
    for (const material of materials) {
      // alphaMap 只声明在 MeshStandardMaterial 族上（GLB 导入的材质基本都属该族）
      const target = material as THREE.MeshStandardMaterial;
      target.alphaMap = alphaTexture ?? null;
      target.alphaTest = 0.5;
      target.transparent = true;
      target.needsUpdate = true;
    }
  });
}

/** 最近一帧的贴合位姿（?probe=1 的探针要拿它判断"为什么是这个变换"）。 */
let lastPlacement: unknown = null;

/**
 * 每帧贴合。
 *
 * <p>位姿（位置 / 朝向 / 尺寸）优先取分割 mask 的可见指甲轮廓，没有 mask 时退到 dip→tip 兜底
 * （见 tryon/nailPlacement.ts 顶部：这三件事此前都是按"对称球体占位"写的，换成细长甲面后
 * 朝向差 90°、原点在甲根、尺度是球体系数，症状就是甲面伸到指尖外面、贴不住）。
 *
 * <p>位置仍走"质心相对指尖的局部偏移 + 仿射传播"：mask 只在分割节拍上更新，
 * 间隔帧靠关键点把质心续到当前帧，甲面才不会一跳一跳。
 *
 * <p>渲染出来的那一枚甲片**始终跟食指**（`DEFAULT_FINGER`）。配合的 alpha 贴图也只由食指的
 * 分割更新——轮转到中指时那一次 mask 是给读数用的，不能拿去裁这枚甲片。
 */
function applyAnchor(keypoints: HandKeypoints, anchor: Anchor) {
  if (!nail) return;
  const video = camera?.video;
  if (!video?.videoWidth || !video?.videoHeight) {
    nail.visible = false;
    return;
  }
  const indexState = fingerState[DEFAULT_FINGER];
  if (indexState.rfHidden || (indexState.rfAnchor && !frozen.value && performance.now() - indexState.rfAnchor.capturedAt > 2 * RF_FRAME_MAX_AGE_MS)) {
    rfPosition.reset();
    indexState.rfHidden = true;
    nail.visible = false;
    return;
  }
  // 精确贴合模式必须先确认甲面；关键点降级模式仍保留方案 AR-1 的估算预览。
  if (performanceState.quality === 'segmented' && !indexState.pose) {
    nail.visible = false;
    return;
  }
  // 连续分割失败达到现有失效阈值后，遮罩与位姿都已过期；此时不能退回关键点整片显示，
  // 否则遮挡物上会出现悬浮甲片。下一次有效分割会先清零 failures 并恢复 pose。
  if (indexState.failures !== undefined && indexState.failures >= MAX_SEGMENT_FAILURES && !indexState.pose) {
    nail.visible = false;
    return;
  }
  const frame = { width: video.videoWidth, height: video.videoHeight };
  const pose = indexState.rfAnchor ? propagateRfPose(indexState.rfAnchor, keypoints, frame) : indexState.pose && indexState.offset
    ? propagateMaskPose(indexState.pose, indexState.offset, keypoints.index_tip, keypoints.index_dip, frame)
    : indexState.pose;
  if (indexState.rfAnchor && !pose) {
    rfPosition.reset();
    nail.visible = false;
    return;
  }
  const placement = nailPlacement({
    pose,
    keypoints,
    frame,
    aspect: nailAspect,
  });
  if (!placement) {
    nail.visible = false;
    return;
  }
  lastPlacement = placement;
  // RF局部偏移去抖，当前配对帧的指尖、方向和掌长运动直接传递；普通模式保持既有路径。
  const target = frozen.value ? { x: placement.x, y: placement.y } : indexState.rfAnchor
    ? rfPosition.position(indexState.rfAnchor, keypoints, frame, latestTrackedAt)
    : { x: nailX.filter(placement.x * frame.width) / frame.width, y: nailY.filter(placement.y * frame.height) / frame.height };
  if (!target) { nail.visible = false; return; }
  // 朝向：先平滑"图像空间方位角"再求渲染旋转——旋转量本身跨 ±π 不平滑
  const axis = frozen.value ? placement.axisAngle : angleFilter.filter(placement.axisAngle);
  nail.matrixAutoUpdate = false;
  nail.matrix.fromArray(nailScreenMatrix({ ...placement, ...target }, frame, axis));
  nail.matrixWorldNeedsUpdate = true;
  nail.visible = true;
}

function resetSmoothing() {
  rfPosition.reset();
  latestTrackedAt = 0;
  latestCoverageFrame = null;
  // 手离场或取景重置后，旧推理结果不能重新挂回位姿和遮罩。
  segmentationRevision++;
  segmentLabel = '';
  segInfo.value = '';
  clearAlpha();
  for (const finger of FINGERS) {
    fingerState[finger].pose = undefined;
    fingerState[finger].offset = undefined;
    fingerState[finger].rfAnchor = undefined;
    fingerState[finger].rfHidden = undefined;
    fingerState[finger].maskAtMs = undefined;
    fingerState[finger].failures = undefined;
    fingerState[finger].wideCrop = undefined;
  }
  // 读数是从"位姿 + 尺度"推出来的：位姿全作废时读数也失去了依据。不一起清的话，
  // 切摄像头/重试之后面板会一直挂着上一个取景算出的数（updateArReading 不会再覆盖它）。
  resetReadings();
  nailX.reset();
  nailY.reset();
  angleFilter.reset();
}

/**
 * 让 3D 叠加画布**精确盖住摄像头画面的显示区域**。
 *
 * 视频用 `object-fit: cover` 铺满舞台（放不下的部分被裁掉），叠加层必须按同一套 cover 换算摆位，
 * 否则关键点归一化坐标与画布不重合，甲片会整体偏移（横屏/竖屏比例不同时尤其明显）。
 * 顺带把 three 的绘制缓冲设成同一尺寸：默认 300×150 会被拉伸糊掉，且形状比例也不对。
 */
function fitOverlay() {
  const stage = host.value;
  const video = camera?.video;
  if (!stage || !video || !renderer || !video.videoWidth) return;
  const width = stage.clientWidth;
  const height = stage.clientHeight;
  if (!width || !height) return;
  const scale = Math.max(width / video.videoWidth, height / video.videoHeight);
  const displayWidth = Math.round(video.videoWidth * scale);
  const displayHeight = Math.round(video.videoHeight * scale);
  const canvas = renderer.domElement;
  canvas.style.width = `${displayWidth}px`;
  canvas.style.height = `${displayHeight}px`;
  canvas.style.left = `${Math.round((width - displayWidth) / 2)}px`;
  canvas.style.top = `${Math.round((height - displayHeight) / 2)}px`;
  if (previewFrame) {
    previewFrame.style.width = canvas.style.width;
    previewFrame.style.height = canvas.style.height;
    previewFrame.style.left = canvas.style.left;
    previewFrame.style.top = canvas.style.top;
  }
  // 第三个参数 false：画布的内联尺寸由上面的 cover 换算决定，不让 three 覆盖它
  renderer.setSize(displayWidth, displayHeight, false);

  // AR 图层必须与叠加画布**同几何**：校准点与十字准星都按同一套 cover 换算定位，
  // 两者只要差一点，准星就会落在指甲旁边的肉上（用户据此判断"量的是哪一枚"）
  const layer = arCanvas.value;
  if (layer) {
    const ratio = Math.min(window.devicePixelRatio || 1, 2);
    layer.style.width = `${displayWidth}px`;
    layer.style.height = `${displayHeight}px`;
    layer.style.left = canvas.style.left;
    layer.style.top = canvas.style.top;
    layer.width = Math.round(displayWidth * ratio);
    layer.height = Math.round(displayHeight * ratio);
    drawArLayer();
  }
  // setSize 会清空绘制缓冲区；定格没有持续渲染，窗口变化后必须重画一次。
  if (frozen.value) renderOnce?.();
}

onMounted(() => {
  window.addEventListener('resize', fitOverlay);
  window.addEventListener('orientationchange', fitOverlay);
  document.addEventListener('visibilitychange', pauseWhenHidden);
  void boot();
});
onBeforeUnmount(() => {
  window.removeEventListener('resize', fitOverlay);
  window.removeEventListener('orientationchange', fitOverlay);
  document.removeEventListener('visibilitychange', pauseWhenHidden);
  // 与"重试"共用同一份清理：漏掉任何一项在真机上就是"退出页面后摄像头指示灯还亮着"
  stopAll();
});
</script>
<template>
  <div ref="host" class="stage" :class="{ mirror: mirrored }">
    <a class="back-link" :href="viewerHref">返回 3D 展示</a>
    <!-- 摄像头画面与 3D 叠加层都是 JS 动态 createElement 出来的：scoped 样式给不了动态节点
         data-v 属性，直接 append 到 stage 会连定位都套不上（实测画布停在默认 300×150、
         视频落进普通流里，叠加层根本没盖在画面上）。所以放进模板里的容器，样式用 :deep() 命中。 -->
    <div ref="cameraSlot" class="slot camera-slot"></div>
    <div ref="overlaySlot" class="slot overlay-slot" :style="comparing ? { clipPath: `inset(0 ${100 - comparePercent}% 0 0)` } : undefined"></div>
    <!-- AR 测量图层：与叠加画布同几何（fitOverlay 里一起摆位），负责画校准线与甲面准星；
         测量模式下它同时是点击层——平时 pointer-events: none，别挡住 AR 试戴的交互 -->
    <div class="slot ar-slot">
      <canvas
        ref="arCanvas"
        class="ar-layer"
        :class="{ picking: measuring }"
        @pointerdown="onArTap"
      ></canvas>
    </div>
    <section v-if="failure" class="failure">
      <p class="failure-title">{{ failure.message }}</p>
      <p class="failure-advice">{{ failure.advice }}</p>
      <button type="button" class="chip" :disabled="switching" @click="retry">
        {{ switching ? '正在重试…' : '重试' }}
      </button>
    </section>
    <section v-if="coverageMode && highPrecision && sessionReady" class="coverage-panel" aria-label="本机覆盖诊断">
      <p>覆盖诊断 · 仅录制视频 · 本机保存</p>
      <button type="button" class="chip" :disabled="coverageArmed || frozen || switching" @click="armCoverageTrace">采集下一次有效定位</button>
      <a v-if="coverageUrl" class="chip" :href="coverageUrl" download="ar-coverage.json">下载配对诊断</a>
      <p role="status">{{ coverageMessage }}</p>
    </section>
    <section v-if="failed" class="failure" role="alert">
      <p class="failure-title">暂时无法继续试戴</p>
      <p class="failure-advice">{{ failed }}</p>
      <button type="button" class="chip" :disabled="switching" @click="retry">{{ switching ? '正在重试…' : '重试' }}</button>
      <button v-if="highPrecision" type="button" class="chip" :disabled="switching" @click="selectPrecision(false)">切换普通贴合</button>
      <button type="button" class="chip" :disabled="switching" @click="selectTrackingMode(trackingMode === 'stable' ? 'fast' : 'stable')">切换{{ trackingMode === 'stable' ? '快速' : '稳定' }}模式</button>
    </section>
    <section v-if="live && !failure" class="design-status" aria-label="试戴款式">
      <p role="status">{{ designLoading ? '正在加载当前设计…' : designState }}</p>
      <p v-if="sessionReady && !frozen && !handVisible">手背朝向镜头，五指自然张开，把指甲放进画面。</p>
      <p v-if="performanceNotice" role="status">{{ performanceNotice }}</p>
      <p v-if="designError" role="alert">{{ designError }}</p>
      <button v-if="designError" type="button" class="chip" :disabled="switching || designLoading" @click="retry">重试当前设计</button>
      <a :href="viewerHref">查看 3D 展示</a>
      <button type="button" class="chip" :aria-expanded="settingsOpen" @click="settingsOpen = !settingsOpen">{{ settingsOpen ? '收起设置' : '试戴设置' }}</button>
      <p v-if="!settingsOpen && sessionReady">{{ highPrecision ? '高精度 · 食指试戴 · 本机处理' : '普通贴合' }}</p>
      <div v-if="settingsOpen">
      <div class="finish-options" role="group" aria-label="追踪方式">
        <button type="button" class="chip" :aria-pressed="trackingMode === 'stable'" :class="{ on: trackingMode === 'stable' }" :disabled="switching" @click="selectTrackingMode('stable')">稳定追踪</button>
        <button type="button" class="chip" :aria-pressed="trackingMode === 'fast'" :class="{ on: trackingMode === 'fast' }" :disabled="switching" @click="selectTrackingMode('fast')">快速追踪</button>
      </div>
      <div class="finish-options" role="group" aria-label="贴合模式">
        <button type="button" class="chip" :aria-pressed="!highPrecision" :class="{ on: !highPrecision }" :disabled="switching" @click="selectPrecision(false)">普通贴合</button>
        <button type="button" class="chip" :aria-pressed="highPrecision" :class="{ on: highPrecision }" :disabled="switching" @click="selectPrecision(true)">高精度贴合 · 测试中</button>
      </div>
      <p v-if="highPrecision">单手食指试戴，仅在本机处理，首次需加载约129MB。请保持手背朝向镜头；暂不提供尺寸测量。</p>
      <div v-if="sessionReady && !measuring" class="finish-options" role="group" aria-label="试戴质感">
        <button v-for="option in finishOptions" :key="option.id" type="button" class="chip" :class="{ on: finish === option.id }" :aria-pressed="finish === option.id" :disabled="option.id === 'RELIEF' && !reliefAvailable" @click="selectFinish(option.id)">{{ option.label }}</button>
      </div>
      <p v-if="sessionReady && finish === 'RELIEF' && designState !== '当前设计试戴'">基础甲型雕花样片，仅示意质感。</p>
      <p v-else-if="sessionReady && !reliefAvailable">当前设计没有起伏贴图，暂不支持浮雕。</p>
      </div>
    </section>
    <template v-if="!failure && !failed">
      <p class="hud">
        <span v-if="status">{{ status }}</span>
        <span v-else>轨道 {{ track }} · {{ fps }} fps</span>
        <span v-if="probeMode">{{ trackingDiagnostics }}</span>
        <span v-if="probeMode">{{ fitDiagnostics }}</span>
      </p>
      <p v-if="segInfo" class="hud hud-second">{{ segInfo }}</p>
      <p v-if="cameraInfo" class="hud hud-camera">{{ cameraInfo }}</p>
    </template>
    <!-- 摄像头控制：切换前后摄（文件视频源没有可切的）、定格/继续、AR 测量开关 -->
    <div v-if="sessionReady && !failure && !failed" class="controls">
      <button
        type="button"
        class="chip"
        :class="{ on: measuring }"
        :aria-pressed="measuring"
        :disabled="highPrecision"
        @click="toggleMeasuring"
      >
        {{ measuring ? '退出测量' : 'AR 测量' }}
      </button>
      <button
        v-if="facing !== 'file'"
        type="button"
        class="chip"
        :disabled="switching"
        @click="switchCamera"
      >
        {{ switching ? '切换中…' : facing === 'user' ? '用后置' : '用前置' }}
      </button>
      <button type="button" class="chip" @click="toggleFreeze">
        {{ frozen ? '继续' : '定格' }}
      </button>
      <button type="button" class="chip" :aria-pressed="comparing" @click="comparing = !comparing">{{ comparing ? '退出对比' : '原图对比' }}</button>
      <button type="button" class="chip" :disabled="saving || !handVisible" @click="saveTryonFrame">{{ saving ? '保存中…' : '保存试戴图' }}</button>
    </div>
    <div v-if="comparing && sessionReady && !measuring" class="compare-control">
      <label for="tryon-comparison">试戴 ← 拖动对比 → 原图</label>
      <input id="tryon-comparison" v-model.number="comparePercent" type="range" min="0" max="100" aria-label="试戴画面比例" />
    </div>
    <p v-if="captureMessage" class="capture-message" role="status">{{ captureMessage }}</p>
    <section v-if="frozen && sessionReady && !failure && !failed && !measuring" class="freeze-panel" aria-label="定格精修">
      <h2>定格精修</h2>
      <p v-if="!canRefine">从已登录的选款入口载入当前设计后，可精修指甲边缘。现在仍可继续试戴或返回 3D。</p>
      <template v-else>
        <p>让五枚指甲完整入镜。精修会上传这一帧照片，仅用于本次视觉预览，一小时后失效并进入清理，不写入尺寸档案。</p>
        <label class="freeze-confirm"><input v-model="freezeConfirmed" type="checkbox" :disabled="refining" /> 我确认上传当前定格帧进行精修</label>
        <button type="button" class="chip" :disabled="!freezeConfirmed || refining" @click="refineFrozenFrame">{{ refining ? '精修中…' : '精修当前画面' }}</button>
        <p v-if="refineMessage" role="status">{{ refineMessage }}</p>
        <p v-if="refineError" role="alert">{{ refineError }}</p>
        <div v-if="refinedResult" class="refined-nails" role="group" aria-label="选择要试戴的甲面">
          <button v-for="(_, index) in refinedResult.nails" :key="index" type="button" class="chip" :class="{ on: refinedIndex === index }" :aria-pressed="refinedIndex === index" @click="pickRefinedNail(index)">甲面 {{ index + 1 }}</button>
          <p>按画面从左到右选择甲面，当前仅展示选中的一枚。</p>
        </div>
      </template>
    </section>
    <!-- AR 测量面板：参照物选择 + 实时读数（刻度尺语言，与测量页同一套） -->
    <div v-if="measuring && !failure" class="ar-panel">
      <div class="ar-refs">
        <button
          v-for="(preset, index) in REFERENCE_PRESETS"
          :key="preset.key"
          type="button"
          class="chip"
          :class="{ on: refIndex === index }"
          :aria-pressed="refIndex === index"
          @click="refIndex = index; resetCalibration()"
        >
          {{ preset.label }}
        </button>
        <button type="button" class="chip" :disabled="!calibration" @click="resetCalibration">
          重标
        </button>
      </div>
      <p class="ar-hint">
        {{ arHint || '把参照物和手放在同一平面，点它的两端各一次' }}
      </p>
      <ArReadout
        :label="arLabel"
        :value-mm="nailReading?.widthMm ?? null"
        :spread-mm="stability.spreadMm"
        :hint="arStabilityHint"
        :min="1"
        :max="50"
      />
      <!-- 五指读数：分割在五指间轮转（一次推理仍只裁一根），每根各自积累位姿；
           还没轮到的显示"测量中"，不做关键点硬估——那需要人体测量常数，编一个数就是假数据 -->
      <ul class="ar-fingers">
        <li v-for="row in fingerRows" :key="row.finger" :class="{ active: row.active }">
          <span class="fname">{{ row.label }}</span>
          <template v-if="row.widthMm !== null">
            <span class="fvalue">{{ row.widthMm.toFixed(1) }}</span>
            <span class="funit">mm</span>
            <span v-if="row.lengthMm !== null" class="flen">长 {{ row.lengthMm.toFixed(1) }}</span>
            <span class="fspread" :class="{ steady: row.spreadMm <= 0.3 }">
              ±{{ (row.spreadMm / 2).toFixed(1) }}
            </span>
          </template>
          <span v-else class="fpending">测量中…</span>
        </li>
      </ul>
      <p class="ar-note">
        已出数 {{ measuredCount }}/5 指 · 分割在五指间轮转，每指隔几拍刷新一次。
      </p>
      <p class="ar-note">
        端侧预估（±1.5~2mm 量级），只作实时参考；下单尺寸请走拍照测量并由门店复核。
      </p>
    </div>
    <!-- 试戴完成 → 回原生下单页（§11.7 E 主通道）；浏览器直达时没有桥，按钮不出现 -->
    <button v-if="bridge && !measuring" type="button" class="order" @click="goOrder">试戴完成，去下单</button>
  </div>
</template>
<style scoped>
.freeze-panel { position: absolute; z-index: 4; bottom: 84px; left: 12px; right: 12px; max-width: 460px; max-height: calc(100vh - 280px); overflow-y: auto; padding: 16px; color: #f1f1f1; background: rgb(20 22 26 / 92%); border: 1px solid rgb(255 255 255 / 12%); border-radius: 14px; font-size: 13px; }
.freeze-panel h2 { margin: 0 0 8px; font-size: 16px; }
.coverage-panel { position: absolute; z-index: 4; top: 12px; right: 12px; width: min(320px, 45vw); padding: 12px; color: #fff; background: rgb(20 22 26 / 92%); border-radius: 12px; font-size: 12px; }
.coverage-panel p { margin: 0 0 8px; overflow-wrap: anywhere; }
.freeze-panel p { margin: 8px 0; line-height: 1.6; }
.freeze-confirm { display: flex; align-items: center; gap: 8px; min-height: 44px; margin-bottom: 8px; }
.freeze-confirm input { width: 18px; height: 18px; }
.refined-nails { display: flex; flex-wrap: wrap; gap: 8px; }
.refined-nails p { flex-basis: 100%; }
.back-link { position: absolute; z-index: 5; top: 12px; left: 12px; padding: 12px; color: #ead7b7; background: rgb(20 22 26 / 82%); border-radius: 10px; }
.design-status { position: absolute; z-index: 4; top: 112px; left: 12px; max-width: min(360px, calc(100% - 24px)); padding: 10px 14px; border-radius: 10px; color: #fff; background: rgb(20 22 26 / 82%); font-size: 13px; }
.design-status p { margin: 0 0 6px; }
.design-status a { display: inline-block; color: #ead7b7; padding: 10px 0; margin-left: 12px; }

.stage {
  position: relative;
  height: 100vh;
  overflow: hidden;
  background: #000;
}
.slot {
  position: absolute;
  inset: 0;
}
.camera-slot :deep(video),
.camera-slot :deep(canvas.tracked-preview) {
  position: absolute;
  height: 100%;
  width: 100%;
  object-fit: cover;
  /* §11.7 E 过渡动画：取景画面淡入，避免黑屏突然切到摄像头 */
  animation: camera-in 0.4s ease both;
}
/* 叠加层画布的尺寸/位置由 fitOverlay() 按视频的 cover 换算写内联样式（见脚本注释） */
.overlay-slot :deep(canvas) {
  position: absolute;
  pointer-events: none;
}
/* 前置镜像：视频与画布一起翻，两者相对关系不变（只影响显示，追踪读的仍是原始帧） */
.stage.mirror .camera-slot :deep(video),
.stage.mirror .camera-slot :deep(canvas.tracked-preview),
.stage.mirror .overlay-slot :deep(canvas),
.stage.mirror .ar-slot :deep(canvas) {
  transform: scaleX(-1);
}
/* AR 测量图层：位置与尺寸由 fitOverlay 与叠加画布同步写内联样式 */
.ar-slot :deep(canvas) {
  position: absolute;
  pointer-events: none;
}
.ar-slot :deep(canvas.picking) {
  pointer-events: auto; /* 只在测量模式下接管点击，平时不挡 AR 试戴 */
  cursor: crosshair;
}
@keyframes camera-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}
.overlay {
  pointer-events: none;
}
.hud,
.failed {
  position: absolute;
  bottom: 16px;
  left: 16px;
  margin: 0;
  color: #fff;
  font-size: 13px;
}
.hud-second {
  bottom: 36px;
  color: #9aa0a6;
  font-size: 12px;
}
.hud-camera {
  bottom: 56px;
  color: #9aa0a6;
  font-size: 12px;
}
.failed {
  right: 16px;
  color: #ffb4a2;
}
/* 控制条（切前后摄 / 定格）：AR 页是全屏画面，控件用深色 chip 压住画面一角 */
.controls {
  position: absolute;
  top: 64px;
  right: 16px;
  left: 12px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.finish-options {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}
.compare-control, .capture-message {
  position: absolute;
  z-index: 3;
  right: 16px;
  bottom: 86px;
  max-width: min(320px, calc(100% - 32px));
  padding: 12px;
  color: #fff;
  background: rgba(20, 22, 26, 0.85);
  border-radius: 12px;
}
.compare-control label { display: block; font-size: 13px; }
.compare-control input { width: 100%; margin-top: 8px; accent-color: #d9c292; }
.capture-message { bottom: 16px; margin: 0; font-size: 13px; }
.chip {
  padding: 6px 14px;
  color: #e8e8e8;
  font-size: 13px;
  background: rgba(20, 22, 26, 0.72);
  border: 1px solid rgba(255, 255, 255, 0.16);
  border-radius: 999px;
  cursor: pointer;
}
.chip:disabled {
  cursor: default;
  opacity: 0.55;
}
.chip:active {
  background: rgba(20, 22, 26, 0.92);
}
.chip.on {
  color: #14161a;
  background: #d7c4a3;
  border-color: #d7c4a3;
}
/* AR 测量面板：压在画面下半部，参照物选择一行、读数一块 */
.ar-panel {
  position: absolute;
  right: 12px;
  bottom: 12px;
  left: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.ar-refs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.ar-hint,
.ar-note {
  margin: 0;
  color: #d6d9de;
  font-size: 12px;
  text-shadow: 0 1px 3px rgb(0 0 0 / 60%);
}
.ar-note {
  color: #9aa0a6;
  font-size: 11px;
  line-height: 1.5;
}
/* 五指读数：紧凑两列感，重读数右对齐便于纵向比较 */
.ar-fingers {
  margin: 0;
  padding: 6px 10px;
  list-style: none;
  background: rgba(20, 22, 26, 0.72);
  border: 1px solid rgb(255 255 255 / 10%);
  border-radius: 10px;
}
.ar-fingers li {
  display: flex;
  gap: 8px;
  align-items: baseline;
  padding: 2px 0;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
/* 高亮当前正在测的那一根（大号读数跟的是它） */
.ar-fingers li.active .fname {
  color: #d7c4a3;
}
.fname {
  width: 48px;
  color: #c8ccd2;
}
.fvalue {
  margin-left: auto;
  color: #f4f1ea;
  font-size: 14px;
}
.funit {
  color: #9aa0a6;
  font-size: 10px;
}
.flen {
  color: #9aa0a6;
  font-size: 11px;
}
.fspread {
  width: 42px;
  color: #ffd479;
  font-size: 11px;
  text-align: right;
}
.fspread.steady {
  color: #7fd4a8;
}
.fpending {
  margin-left: auto;
  color: #6b7075;
  font-size: 11px;
}
/* 摄像头打不开时的归因卡片：说清"哪一步坏了 + 怎么补救"，而不是只留一句失败 */
.failure {
  position: absolute;
  top: 50%;
  right: 16px;
  left: 16px;
  max-width: 460px;
  padding: 16px;
  margin: 0 auto;
  color: #f1f1f1;
  text-align: center;
  background: rgba(20, 22, 26, 0.92);
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 14px;
  transform: translateY(-50%);
}
.failure-title {
  margin: 0 0 8px;
  font-size: 15px;
}
.failure-advice {
  margin: 0 0 14px;
  color: #b9bdc4;
  font-size: 13px;
  line-height: 1.6;
  text-align: left;
}
.order {
  position: absolute;
  right: 16px;
  bottom: 16px;
  padding: 8px 16px;
  color: #14161a;
  font-size: 13px;
  background: #d7c4a3;
  border: none;
  border-radius: 999px;
  cursor: pointer;
}
.order:active {
  background: #c9b28c;
}
</style>
