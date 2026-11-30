/// <reference lib="webworker" />
// 安装的1.30.0 /webgpu入口使用asyncify；本项目已自托管jsep运行时，沿用既有入口。
import * as ort from 'onnxruntime-web';
import { decodeRfNails, rfInput, RF_INPUT_SIZE } from './rfNailDecode';

const scope = self as unknown as DedicatedWorkerGlobalScope;
let session: ort.InferenceSession | undefined;
const canvas = new OffscreenCanvas(RF_INPUT_SIZE, RF_INPUT_SIZE);
const context = canvas.getContext('2d', { willReadFrequently: true })!;
let tail = Promise.resolve();

async function run(input: Float32Array) {
  const tensor = new ort.Tensor('float32', input, [1, 3, RF_INPUT_SIZE, RF_INPUT_SIZE]);
  try { return await session!.run({ input: tensor }); }
  finally { tensor.dispose(); }
}

scope.onmessage = event => {
  const message = event.data;
  tail = tail.then(async () => {
    let outputs: ort.InferenceSession.OnnxValueMapType | undefined;
    try {
      if (message.type === 'init') {
        if (!(await navigator.gpu?.requestAdapter())) throw new Error('高精度模式需要WebGPU，可使用普通模式或定格试戴');
        ort.env.wasm.numThreads = 1;
        ort.env.wasm.wasmPaths = { mjs: `${message.runtimeUrl}ort-wasm-simd-threaded.jsep.mjs`, wasm: `${message.runtimeUrl}ort-wasm-simd-threaded.jsep.wasm` };
        session = await ort.InferenceSession.create(message.modelUrl, { executionProviders: ['webgpu'], graphOptimizationLevel: 'all' });
        // 模型编译与冷推理在实时会话开始前完成。
        outputs = await run(new Float32Array(3 * RF_INPUT_SIZE ** 2));
        scope.postMessage({ id: message.id, result: null });
      } else if (message.type === 'detect') {
        if (!session || !context) throw new Error('甲面定位尚未就绪');
        const started = performance.now();
        context.drawImage(message.frame, 0, 0, RF_INPUT_SIZE, RF_INPUT_SIZE);
        const input = rfInput(context.getImageData(0, 0, RF_INPUT_SIZE, RF_INPUT_SIZE).data);
        outputs = await run(input);
        const boxes = outputs.dets, labels = outputs.labels, masks = outputs.masks;
        if (!boxes || !labels || !masks) throw new Error('RF输出名称不符');
        const nails = decodeRfNails(boxes.data as Float32Array, labels.data as Float32Array, masks.data as Float32Array, message.size);
        scope.postMessage({ id: message.id, result: { nails, milliseconds: performance.now() - started } }, nails.map(n => n.mask.buffer));
      }
    } catch (error) { scope.postMessage({ id: message.id, error: error instanceof Error ? error.message : String(error) }); }
    finally {
      message.frame?.close();
      if (outputs) for (const output of Object.values(outputs)) output.dispose();
    }
  });
};
