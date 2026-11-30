import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { test } from 'node:test';
import vm from 'node:vm';
import ts from 'typescript';
import { parse } from 'vue/compiler-sfc';
import * as THREE from 'three';
import * as types from '../../packages/nail-viewer/src/types.ts';
import { maskPose, maskRenderSpans } from '../src/tryon/maskPose.ts';
import { placementFromMask, nailScreenMatrix } from '../src/tryon/nailPlacement.ts';
import { nailMesh } from '../../packages/nail-viewer/src/nailGeometry.ts';

const require = createRequire(import.meta.url);
function sourceModule(path, extra = {}) {
  const source = readFileSync(new URL(path, import.meta.url), 'utf8');
  const exports = {};
  vm.runInNewContext(ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 } }).outputText, {
    exports, require: (id) => id === '@nail/experience-viewer' ? types : id === 'three' ? THREE : id === './maskPose.ts' ? { maskRenderSpans } : require(id),
    fetch: (...args) => fetch(...args), crypto, Uint8Array, Float32Array, DataView, TextDecoder, Error, ...extra,
  });
  return exports;
}
const { prepareTryonModel, alignNailMask } = sourceModule('../src/tryon/designAsset.ts');
const { readAssetResource, AssetLoader, disposeTree } = sourceModule('../../packages/nail-viewer/src/assetLoader.ts');

function model() {
  const root = new THREE.Group();
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(2, 6), new THREE.MeshStandardMaterial());
  mesh.name = 'NailSurface';
  mesh.position.set(8, 12, 0);
  mesh.scale.setScalar(2);
  mesh.material.map = new THREE.Texture();
  root.add(mesh);
  return { root, mesh };
}

test('GLB 实际尺寸归一化：保留原纹样与 UV，独立生成 mask UV', () => {
  const { root, mesh } = model();
  const uv = [...mesh.geometry.getAttribute('uv').array];
  const texture = mesh.material.map;
  const { object, aspect } = prepareTryonModel(root);
  assert.equal(aspect, 3);
  const bounds = new THREE.Box3().setFromObject(object);
  assert.deepEqual(bounds.getSize(new THREE.Vector3()).toArray(), [1, 3, 0]);
  assert.deepEqual(bounds.getCenter(new THREE.Vector3()).toArray(), [0, 0, 0]);
  assert.equal(mesh.material.map, texture);
  assert.deepEqual([...mesh.geometry.getAttribute('uv').array], uv);
  const maskUv = mesh.geometry.getAttribute('uv1');
  assert.equal(maskUv.getX(0), 0);
  assert.equal(maskUv.getY(0), 1);
  assert.equal(maskUv.getX(3), 1);
  assert.equal(maskUv.getY(3), 0);
});

test('单网格基础甲片可适配；没有甲面或 UV 通道冲突时拒绝猜测', () => {
  const { mesh } = model();
  assert.equal(prepareTryonModel(mesh).object.children[0], mesh);
  assert.throws(() => prepareTryonModel(new THREE.Group()), /缺少可识别甲面/);
  const another = model();
  another.mesh.material.map.channel = 1;
  assert.throws(() => prepareTryonModel(another.root), /通道已占用/);
});

test('12 款前端薄壳进入 AR 后保留正反面和独立遮罩坐标，释放不遗漏内侧', () => {
  for (const model of types.MODELS) {
    const mesh = nailMesh(model, new THREE.MeshStandardMaterial());
    assert.equal(mesh.children[0].name, 'NailBack');
    assert.notEqual(mesh.material, mesh.children[0].material);
    const { object, aspect } = prepareTryonModel(mesh);
    assert.deepEqual(object.children.map(child => child.name), ['NailSurface', 'NailBack']);
    assert.ok(Number.isFinite(aspect) && aspect > 0);
    const bounds = new THREE.Box3().setFromObject(object);
    assert.ok(Math.abs(bounds.getSize(new THREE.Vector3()).x - 1) < 1e-6);
    let disposed = 0;
    for (const child of object.children) {
      const uv = child.geometry.getAttribute('uv1');
      assert.equal(uv.count, child.geometry.getAttribute('position').count);
      assert.ok([...uv.array].every(Number.isFinite));
      child.geometry.addEventListener('dispose', () => disposed++);
      child.material.addEventListener('dispose', () => disposed++);
    }
    disposeTree(object);
    assert.equal(disposed, 4);
  }
});

test('ROI 遮罩转甲面坐标：横向/竖向及 PCA 反号得到同一甲尖方向', () => {
  const size = 32, frame = { width: 320, height: 320 }, crop = { x: 0, y: 0, width: 320, height: 320 };
  const upright = new Uint8Array(size * size);
  // 不对称 T 形，用窄甲根/宽甲尖区分上下，不能靠圆形掩盖翻转错误。
  for (let y = 5; y < 27; y++) for (let x = y < 12 ? 9 : 13; x < (y < 12 ? 23 : 19); x++) upright[y * size + x] = 1;
  const sideways = new Uint8Array(upright.length);
  for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) sideways[x * size + size - 1 - y] = upright[y * size + x];
  const poseA = maskPose(upright, size, crop, frame.width, frame.height);
  const poseB = maskPose(sideways, size, crop, frame.width, frame.height);
  const a = alignNailMask(upright, size, poseA, crop, frame, { x: .5, y: 0 });
  const b = alignNailMask(sideways, size, poseB, crop, frame, { x: 1, y: .5 });
  const flipped = alignNailMask(upright, size, { ...poseA, angle: poseA.angle + Math.PI }, crop, frame, { x: .5, y: 0 });
  assert.deepEqual([...a], [...b]);
  assert.deepEqual([...a], [...flipped]);
  assert.ok(a.slice(0, size * 12).reduce((sum, v) => sum + v, 0) > a.slice(size * 20).reduce((sum, v) => sum + v, 0));
});

test('Alpha与模型缩放共用完整视觉范围；旧采样遗漏的长边端点现在保留', () => {
  const size = 256, frame = { width: 720, height: 960 }, crop = { x: 100, y: 200, width: 256, height: 256 };
  const mask = new Uint8Array(size * size);
  for (let y = 48; y <= 208; y++) {
    const half = 8 + (y - 48) / 160 * 44;
    for (let x = 0; x < size; x++) if (Math.abs(x - 128) <= half) mask[y * size + x] = 1;
  }
  const pose = maskPose(mask, size, crop, frame.width, frame.height);
  const tip = { x: pose.x, y: 200 / 960 };
  const alpha = alignNailMask(mask, size, pose, crop, frame, tip);
  const original = { ...pose, renderLength: undefined, renderWidth: undefined };
  const oldAlpha = alignNailMask(mask, size, original, crop, frame, tip);
  // 最远端y=48距质心~99.8px，旧±80显示范围和Alpha采样无法到达该行。
  assert.equal(alpha[128], 1);
  const endpoint = p => new THREE.Vector3(0, 1.7 / 2, 0).applyMatrix4(
    new THREE.Matrix4().fromArray(nailScreenMatrix(placementFromMask(p, tip, frame, 1.7), frame)),
  );
  const shownTipY = (1 - endpoint(pose).y) * frame.height;
  assert.ok(Math.abs(shownTipY - (crop.y + 48)) < 1e-8);
  assert.ok((1 - endpoint(original).y) * frame.height > shownTipY + 19, '旧渲染遗漏窄端约20px');
  assert.notDeepEqual(alpha, oldAlpha);
  assert.deepEqual(alpha, alignNailMask(mask, size, { ...pose, angle: pose.angle + Math.PI }, crop, frame, tip));
  assert.equal(pose.length * frame.width, 160, '测量长度没有被视觉范围覆盖');
});

function glb(json) {
  const raw = Buffer.from(JSON.stringify(json));
  const chunk = Buffer.concat([raw, Buffer.alloc((4 - raw.length % 4) % 4, 32)]);
  const header = Buffer.alloc(20);
  header.writeUInt32LE(0x46546c67); header.writeUInt32LE(2, 4);
  header.writeUInt32LE(20 + chunk.length, 8); header.writeUInt32LE(chunk.length, 12); header.writeUInt32LE(0x4e4f534a, 16);
  return Buffer.concat([header, chunk]);
}

test('共享校验：大小、SHA256、外部资源及无效 GLB 均拒绝', async (t) => {
  let bytes = glb({ asset: { version: '2.0' } });
  t.mock.method(globalThis, 'fetch', async () => new Response(bytes));
  const signal = new AbortController().signal;
  const sha = Buffer.from(await crypto.subtle.digest('SHA-256', bytes)).toString('hex');
  assert.equal((await readAssetResource({ url: '/a', bytes: bytes.length, sha256: sha }, signal)).byteLength, bytes.length);
  await assert.rejects(readAssetResource({ url: '/a', bytes: 1 }, signal), /大小校验/);
  await assert.rejects(readAssetResource({ url: '/a', sha256: 'bad' }, signal), /完整性校验/);
  bytes = glb({ images: [{ uri: 'https://example.invalid/image.png' }] });
  await assert.rejects(readAssetResource({ url: '/a' }, signal), /外部资源/);
  bytes = Buffer.from('<html>error</html>');
  await assert.rejects(readAssetResource({ url: '/a' }, signal), /格式无效/);
});

test('解码途中取消，释放迟到模型并拒绝返回已取消资产', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response(glb({ asset: { version: '2.0' } })));
  const { root, mesh } = model();
  let disposed = 0;
  mesh.geometry.addEventListener('dispose', () => disposed++);
  const controller = new AbortController();
  const loader = { loader: { parseAsync: async () => { controller.abort(); return { scene: root }; } } };
  await assert.rejects(AssetLoader.prototype.load.call(loader, { url: '/a' }, controller.signal), { name: 'AbortError' });
  assert.equal(disposed, 1);
});

const page = parse(readFileSync(new URL('../src/pages/TryonPage.vue', import.meta.url), 'utf8')).descriptor.scriptSetup.content;
const ast = ts.createSourceFile('page.ts', page, ts.ScriptTarget.Latest, true);
const build = ast.statements.find((node) => ts.isFunctionDeclaration(node) && node.name.text === 'buildNail').getText(ast);
function designPage(options = {}) {
  const requests = [], loads = [];
  const context = vm.createContext({
    THREE, ...types, NAIL_PROFILES: { OVAL_MEDIUM: { aspect: 3 } },
    query: (key) => ({ assetId: 'selected-asset', modelUrl: '/stale-raw.glb' })[key] || '',
    fetchManifest: async (id) => { requests.push(id); return { standard: { url: '/standard' }, lite: { url: '/lite' }, assetType: 'QUICK_TEXTURED' }; },
    assetLoader: { load: async (r) => { loads.push(r.url); if (r.url === '/standard') throw new Error('标准档失败'); return model().root; } },
    deviceQuality: () => 'STANDARD', prepareTryonModel, disposeTree,
    nailMesh: () => model().mesh, nailAspect: 0, errorText: (e) => e.message,
    designState: { value: '' }, designError: { value: '' }, designLoading: { value: false },
    ...options,
  });
  vm.runInContext(ts.transpileModule(build, { compilerOptions: { target: ts.ScriptTarget.ES2022 } }).outputText, context);
  return { context, requests, loads };
}

test('AR 优先选中资产，现取 manifest，STANDARD 失败改用 LITE 并保留纹样', async () => {
  const { context: c, requests, loads } = designPage();
  const object = await c.buildNail(new AbortController().signal);
  assert.deepEqual(requests, ['selected-asset']);
  assert.deepEqual(loads, ['/standard', '/lite']);
  assert.ok(object.children[0].material.map);
  assert.equal(c.nailAspect, 3);
  assert.equal(c.designState.value, '当前设计试戴');
  assert.equal(c.designLoading.value, false);
  await c.buildNail(new AbortController().signal);
  assert.equal(requests.length, 2, '重试必须现取清单');
});

test('AR 两档失败回基础甲型并明确说明，取消时不回退也不启动下一档', async () => {
  const { context: c } = designPage({ assetLoader: { load: async () => { throw new Error('下载失败'); } } });
  assert.ok(await c.buildNail(new AbortController().signal));
  assert.match(c.designError.value, /不含所选纹样/);
  const controller = new AbortController();
  let count = 0;
  const { context: pending } = designPage({ assetLoader: { load: async () => { count++; controller.abort(); throw new Error('取消'); } } });
  await assert.rejects(pending.buildNail(controller.signal), { name: 'AbortError' });
  assert.equal(count, 1);
  assert.equal(pending.designError.value, '');
});
