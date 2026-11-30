// 指甲分割的端侧推理（方案 §2.3「实时模型」/ §9-5）：U-Net ONNX 走 ONNX Runtime Web（WASM）。
// 与 RF-DETR（后端、定格用）分工：这里只做「指尖裁剪图 → 指甲 mask」，供试戴贴合的 Alpha 与位姿。
import * as ort from 'onnxruntime-web';

/** 训练口径（F:\nail_project\scripts\unet\nail_crops.py）：256×256、RGB、ImageNet 归一化。 */
export const UNET_SIZE = 256;

const MEAN = [0.485, 0.456, 0.406];
const STD = [0.229, 0.224, 0.225];

// 自托管 ORT 运行时（锁版本、不走 CDN）：public/models/ort/ 由 scripts/copy-unet-model.mjs 拷贝。
//
// wasmPaths 的**对象形式**在 ORT 1.30 里是 { mjs, wasm } 两个键（不是文件名字典），分别指
// glue 与二进制。必须自己指：默认解析是相对 import.meta.url，Vite 预打包后变成
// /node_modules/.vite/deps/xxx.wasm，dev 下命中 SPA 回退返回 HTML（实测报
// "expected magic word 00 61 73 6d, found 3c 21 64 6f"），生产构建更会直接 404。
//
// 两种执行后端各有自己的一对文件，且 ORT 的 initWasm 会缓存结果（失败也缓存），
// 所以**必须先定后端再设路径**，不能建会话失败后再换一对路径重试。
const BASE = new URL(`${import.meta.env.BASE_URL}models/ort/`, window.location.origin).href;
const ORT_FILES: Record<SegmentProvider, { mjs: string; wasm: string }> = {
  webgpu: {
    mjs: `${BASE}ort-wasm-simd-threaded.jsep.mjs`,
    wasm: `${BASE}ort-wasm-simd-threaded.jsep.wasm`,
  },
  wasm: {
    mjs: `${BASE}ort-wasm-simd-threaded.mjs`,
    wasm: `${BASE}ort-wasm-simd-threaded.wasm`,
  },
};
/**
 * 线程数锁 1：多线程 WASM 需要跨源隔离（COOP+COEP）拿 SharedArrayBuffer，
 * 但实测隔离态下 emscripten 的 pthread worker 会去拉 glue `.mjs` 并被
 * ERR_BLOCKED_BY_RESPONSE 挡住（dev 与生产 nginx 均复现），端侧分割直接不可用。
 * 代价对比很清楚：隔离只换来 WASM 66ms（相对单线程 327ms），却让 WASM 路径整条挂掉；
 * 而 WebGPU 不需要隔离、直接 9ms。因此站点不下发隔离头，这里固定单线程。
 * 无 WebGPU 的环境（微信 web-view）即 327ms 档，量化/小输入是后续杠杆（方案 §2.3 风险 5）。
 */
ort.env.wasm.numThreads = 1;

/**
 * 探测执行后端：有可用的 WebGPU 适配器就走 WebGPU（桌面 Chromium 上比 WASM 快一个数量级），
 * 否则 WASM。探测只拿 adapter、不建 device，成本可忽略；纯能力探测也避免污染 initWasm 缓存。
 */
async function probeProvider(preferred?: SegmentProvider): Promise<SegmentProvider> {
  if (preferred) return preferred;
  const gpu = (navigator as Navigator & { gpu?: GPU }).gpu;
  if (!gpu?.requestAdapter) return 'wasm';
  try {
    return (await gpu.requestAdapter()) ? 'webgpu' : 'wasm';
  } catch {
    return 'wasm';
  }
}

export interface CropRect {
  height: number;
  width: number;
  x: number;
  y: number;
}

export interface SegmentResult {
  /** 256×256 的二值 mask（1 = 指甲），行优先。 */
  mask: Uint8Array;
  /** 纯推理耗时（不含取图与后处理），毫秒。 */
  milliseconds: number;
  /** 前景像素数，用于判断这次裁剪里到底有没有指甲。 */
  positives: number;
  size: number;
  /** 本次实际用的执行后端（webgpu / wasm），用于埋点与降级排查。 */
  provider: SegmentProvider;
}

/** 执行后端。桌面 Chromium 有 WebGPU 时最快；微信 web-view 只有 wasm。 */
export type SegmentProvider = 'webgpu' | 'wasm';

/** 以 anchor 为中心取正方形裁剪框，夹到图内。ratio = 边长 / 图像短边。 */
export function squareCrop(
  sourceWidth: number,
  sourceHeight: number,
  anchorX: number,
  anchorY: number,
  ratio = 0.4,
): CropRect {
  const side = Math.max(16, Math.round(Math.min(sourceWidth, sourceHeight) * ratio));
  const half = side / 2;
  const x = Math.min(Math.max(anchorX - half, 0), Math.max(0, sourceWidth - side));
  const y = Math.min(Math.max(anchorY - half, 0), Math.max(0, sourceHeight - side));
  return {
    height: Math.min(side, sourceHeight - y),
    width: Math.min(side, sourceWidth - x),
    x: Math.round(x),
    y: Math.round(y),
  };
}

/**
 * mask → 画布，供 three 当 `alphaMap` 用（白 = 显示、黑 = 裁掉）。
 * 方案 §4 AR-2 Step 3①：用 mask 裁甲片边缘，告别「贴纸感」。
 */
export function maskToAlphaCanvas(mask: Uint8Array, size: number): HTMLCanvasElement {
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const context = canvas.getContext('2d');
  if (!context) throw new Error('无法创建 2D 画布上下文');
  const pixels = context.createImageData(size, size);
  for (let index = 0; index < mask.length; index += 1) {
    const value = mask[index] ? 255 : 0;
    pixels.data[index * 4] = value;
    pixels.data[index * 4 + 1] = value;
    pixels.data[index * 4 + 2] = value;
    pixels.data[index * 4 + 3] = 255;
  }
  context.putImageData(pixels, 0, 0);
  return canvas;
}

export class NailSegmenter {
  private pending: Promise<ort.InferenceSession.OnnxValueMapType> | undefined;
  private releasing: Promise<void> | undefined;
  private constructor(
    private readonly session: ort.InferenceSession,
    readonly provider: SegmentProvider,
  ) {}

  /**
   * 建会话。后端在**建会话前**定死（WebGPU 优先，不可用则 WASM）：
   * ORT 的 initWasm 会把结果连同失败一起缓存，建会话失败后再换一对 wasmPaths 重试是无效的
   * （实测报 "previous call to initWasm() failed"）。因此宁可先花一次 adaptor 探测，也不试错重试。
   */
  static async create(
    modelUrl = `${import.meta.env.BASE_URL}models/unet/nail_unet.onnx`,
    options: { provider?: SegmentProvider } = {},
  ): Promise<NailSegmenter> {
    const provider = await probeProvider(options.provider);
    ort.env.wasm.wasmPaths = ORT_FILES[provider];
    const session = await ort.InferenceSession.create(modelUrl, {
      executionProviders: [provider],
      graphOptimizationLevel: 'all',
    });
    return new NailSegmenter(session, provider);
  }

  /** 对 source 的矩形区域出 mask。裁剪 → 缩放 → 归一化 → 推理 → sigmoid>0.5。 */
  async segment(
    source: HTMLCanvasElement | HTMLImageElement | HTMLVideoElement,
    crop: CropRect,
  ): Promise<SegmentResult> {
    if (this.releasing) throw new Error('分割会话已关闭');
    if (this.pending) throw new Error('分割推理尚未完成');
    const canvas = document.createElement('canvas');
    canvas.width = UNET_SIZE;
    canvas.height = UNET_SIZE;
    const context = canvas.getContext('2d', { willReadFrequently: true });
    if (!context) throw new Error('无法创建 2D 画布上下文');
    context.drawImage(
      source,
      crop.x,
      crop.y,
      crop.width,
      crop.height,
      0,
      0,
      UNET_SIZE,
      UNET_SIZE,
    );

    const { data } = context.getImageData(0, 0, UNET_SIZE, UNET_SIZE);
    const plane = UNET_SIZE * UNET_SIZE;
    const input = new Float32Array(3 * plane);
    for (let index = 0; index < plane; index += 1) {
      input[index] = (data[index * 4]! / 255 - MEAN[0]!) / STD[0]!;
      input[plane + index] = (data[index * 4 + 1]! / 255 - MEAN[1]!) / STD[1]!;
      input[2 * plane + index] = (data[index * 4 + 2]! / 255 - MEAN[2]!) / STD[2]!;
    }

    const started = performance.now();
    const inference = this.session.run({
      input: new ort.Tensor('float32', input, [1, 3, UNET_SIZE, UNET_SIZE]),
    });
    this.pending = inference;
    let outputs: ort.InferenceSession.OnnxValueMapType;
    try {
      outputs = await inference;
    } finally {
      this.pending = undefined;
    }
    const milliseconds = performance.now() - started;

    const logits = outputs.mask_logits?.data as Float32Array | undefined;
    if (!logits) throw new Error('模型未输出 mask_logits，请确认 ONNX 的 IO 契约');
    const mask = new Uint8Array(plane);
    let positives = 0;
    for (let index = 0; index < plane; index += 1) {
      const on = logits[index]! > 0 ? 1 : 0;
      mask[index] = on;
      positives += on;
    }
    return { mask, milliseconds, positives, size: UNET_SIZE, provider: this.provider };
  }

  /** 先等待本次推理退场再释放 ORT；重试与卸载可重复调用，不与 run 争用会话。 */
  dispose(): Promise<void> {
    if (!this.releasing) {
      this.releasing = (this.pending ?? Promise.resolve()).catch(() => undefined)
        .then(() => this.session.release());
    }
    return this.releasing;
  }
}
