// 端侧分割资产的自托管拷贝（与 handpose 权重同一策略：锁版本、不走 CDN、二进制不入库）。
// 1) ORT Web 的两套运行时（glue + 二进制），文件名必须原样保留：ORT 按硬编码名字取。
//    - ort-wasm-simd-threaded.{mjs,wasm}       → wasm 执行后端
//    - ort-wasm-simd-threaded.jsep.{mjs,wasm}  → webgpu 执行后端（仅 WebGPU 可用时才取）
//    两套都要：后端在建会话前由 probeProvider 定死，运行期不切换。
// 2) U-Net 指甲分割模型（训练产物在模型仓库 F:\nail_project，不提交进前端仓库）。
import { cp, mkdir, stat } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { createReadStream } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = dirname(fileURLToPath(new URL('.', import.meta.url)));

const distDir = join(root, 'node_modules', 'onnxruntime-web', 'dist');
const ortTarget = join(root, 'public', 'models', 'ort');
await mkdir(ortTarget, { recursive: true });
for (const name of [
  'ort-wasm-simd-threaded.mjs',
  'ort-wasm-simd-threaded.wasm',
  'ort-wasm-simd-threaded.jsep.mjs',
  'ort-wasm-simd-threaded.jsep.wasm',
]) {
  await cp(join(distDir, name), join(ortTarget, name));
}

// 高精度试戴由用户显式开启才加载；资产仍按既有自托管方式准备。
const rfSource = process.env.VITE_RF_NAIL_MODEL_PATH || 'F:/nail_project/output/onnx_nail_seg_ep79/rfdetr-seg-nano.onnx';
const rfTarget = join(root, 'public', 'models', 'rf-nail', 'ep79.onnx');
try {
  await stat(rfSource);
  const hash = createHash('sha256');
  for await (const chunk of createReadStream(rfSource)) hash.update(chunk);
  if (hash.digest('hex') !== '0a67eaf114f71cfaf492d4146954d78094558ff6c4831f4d3d435c1094c7f6ea') throw new Error('RF模型摘要不符，拒绝拷贝');
  await mkdir(dirname(rfTarget), { recursive: true });
  await cp(rfSource, rfTarget);
} catch (error) {
  if (error.code !== 'ENOENT') throw error;
  console.warn('[rf-nail] 未找到已验证ep79模型，高精度模式不可用');
}

const source =
  process.env.VITE_UNET_MODEL_PATH || 'F:\\nail_project\\output\\unet_nail\\nail_unet.onnx';
const modelTarget = join(root, 'public', 'models', 'unet', 'nail_unet.onnx');
await mkdir(dirname(modelTarget), { recursive: true });
try {
  await stat(source);
  await cp(source, modelTarget);
  console.log(`[unet] 模型 ${source} → public/models/unet`);
} catch {
  console.warn(
    `[unet] 未找到分割模型 ${source}——/segment 页会报错。训练完成后重跑本脚本，或用 VITE_UNET_MODEL_PATH 指定路径。`,
  );
}
