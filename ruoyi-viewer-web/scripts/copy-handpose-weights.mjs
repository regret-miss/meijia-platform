// micro-handpose 的权重自托管（方案 §2.2：锁版本 + 自托管权重）。
// 只拷贝运行时真正请求的 4 个文件（约 10MB），不把二进制提交进仓库。
import { cp, mkdir, readdir, readFile, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const REQUIRED = [
  'palm_detection_weights.bin',
  'palm_detection_weights.json',
  'weights_f16_full.bin',
  'weights_f16_full.json',
];

const root = dirname(fileURLToPath(new URL('.', import.meta.url)));

// 1) micro-handpose 权重
const weightSource = join(
  root,
  'node_modules',
  '@svenflow',
  'micro-handpose',
  'weights',
);
const weightTarget = join(root, 'public', 'models', 'handpose');
await mkdir(weightTarget, { recursive: true });
for (const name of REQUIRED) {
  await cp(join(weightSource, name), join(weightTarget, name));
}

// 2) MediaPipe 稳妥轨的 wasm 文件集（回退轨用，模型 .task 由 VITE_HAND_LANDMARKER_MODEL 指定）
const wasmSource = join(root, 'node_modules', '@mediapipe', 'tasks-vision', 'wasm');
const wasmTarget = join(root, 'public', 'models', 'mediapipe-wasm');
await cp(wasmSource, wasmTarget, { recursive: true });

// MediaPipe 官方 float16/v1 模型；校验固定摘要，运行时不依赖海外模型 CDN。
const handModel = join(root, 'public', 'models', 'mediapipe', 'hand_landmarker.task');
const handSha256 = 'fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1';
const modelUrl = 'https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task';
let model;
try { model = await readFile(handModel); }
catch (error) {
  if (error.code !== 'ENOENT') throw error;
  const response = await fetch(modelUrl, { signal: AbortSignal.timeout(60_000) });
  if (!response.ok) throw new Error(`MediaPipe 模型下载失败：${response.status}`);
  model = Buffer.from(await response.arrayBuffer());
  if (createHash('sha256').update(model).digest('hex') !== handSha256) throw new Error('MediaPipe 模型摘要不匹配');
  await mkdir(dirname(handModel), { recursive: true });
  await writeFile(handModel, model);
}
if (createHash('sha256').update(model).digest('hex') !== handSha256) throw new Error('自托管 MediaPipe 模型摘要不匹配');

console.log(
  `[handpose-weights] 权重 ${(await readdir(weightTarget)).length} 个文件 → public/models/handpose；wasm ${(await readdir(wasmTarget)).length} 个文件 → public/models/mediapipe-wasm`,
);
