// 本地浏览器验收夹具：node test/fixtures/viewer-server.mjs
// manifest?scenario=retry：首轮两档失败，重试后 STANDARD 失败、LITE 成功。
// 请求哪些档位由现有 deviceQuality 决定，低配环境只请求 LITE；/stats 可查看请求顺序。
// manifest?scenario=denied / broken-poster / slow：业务拒绝、坏原图、延迟清单。
// 仅提供合成数据，不连接业务后端；Ctrl+C 退出。
import { createServer } from 'node:http';
import { createHash } from 'node:crypto';
import { deflateSync } from 'node:zlib';

// 纯合成双色贴图，左红右蓝，用于检查原设计纹样未被遮罩 UV 改写。
function pngChunk(type, data) {
  const bytes = Buffer.concat([Buffer.from(type), data]);
  let crc = 0xffffffff;
  for (const byte of bytes) {
    crc ^= byte;
    for (let bit = 0; bit < 8; bit++) crc = (crc >>> 1) ^ ((crc & 1) ? 0xedb88320 : 0);
  }
  const length = Buffer.alloc(4), sum = Buffer.alloc(4);
  length.writeUInt32BE(data.length); sum.writeUInt32BE((crc ^ 0xffffffff) >>> 0);
  return Buffer.concat([length, bytes, sum]);
}
const pngHeader = Buffer.alloc(13);
pngHeader.writeUInt32BE(8, 0); pngHeader.writeUInt32BE(8, 4); pngHeader[8] = 8; pngHeader[9] = 6;
const pixels = Buffer.alloc(8 * 33);
for (let y = 0; y < 8; y++) for (let x = 0; x < 8; x++) {
  Buffer.from(x < 4 ? [210, 35, 60, 255] : [25, 80, 220, 255]).copy(pixels, y * 33 + 1 + x * 4);
}
const png = Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]), pngChunk('IHDR', pngHeader), pngChunk('IDAT', deflateSync(pixels)), pngChunk('IEND', Buffer.alloc(0))]);

const positions = [0, 0, .1];
for (let i = 0; i < 32; i++) {
  const angle = i / 32 * Math.PI * 2;
  positions.push(Math.cos(angle) * .5, Math.sin(angle) * .8, 0);
}
const indices = [];
for (let i = 0; i < 32; i++) indices.push(0, i + 1, (i + 1) % 32 + 1);
const vertices = Buffer.from(new Float32Array(positions).buffer);
const faces = Buffer.from(new Uint16Array(indices).buffer);
const coords = Buffer.from(new Float32Array(positions.flatMap((_value, i) => i % 3 === 0 ? [positions[i] + .5, .5 - positions[i + 1] / 1.6] : [])).buffer);
const imageOffset = vertices.length + faces.length + coords.length;
const binary = Buffer.concat([vertices, faces, coords, png, Buffer.alloc((4 - png.length % 4) % 4)]);
const metadata = {
  asset: { version: '2.0' }, scene: 0, scenes: [{ nodes: [0] }],
  nodes: [{ name: 'NailSurface', mesh: 0 }],
  meshes: [{ primitives: [{ attributes: { POSITION: 0, TEXCOORD_0: 2 }, indices: 1, material: 0 }] }],
  materials: [{ name: 'NailSurface', pbrMetallicRoughness: { baseColorTexture: { index: 0 }, roughnessFactor: .32 } }],
  images: [{ bufferView: 3, mimeType: 'image/png' }], textures: [{ source: 0 }],
  buffers: [{ byteLength: binary.length }],
  bufferViews: [{ buffer: 0, byteOffset: 0, byteLength: vertices.length }, { buffer: 0, byteOffset: vertices.length, byteLength: faces.length },
    { buffer: 0, byteOffset: vertices.length + faces.length, byteLength: coords.length }, { buffer: 0, byteOffset: imageOffset, byteLength: png.length }],
  accessors: [
    { bufferView: 0, componentType: 5126, count: positions.length / 3, type: 'VEC3', min: [-.5, -.8, 0], max: [.5, .8, .1] },
    { bufferView: 1, componentType: 5123, count: indices.length, type: 'SCALAR' },
    { bufferView: 2, componentType: 5126, count: positions.length / 3, type: 'VEC2' },
  ],
};
const json = Buffer.from(JSON.stringify(metadata));
const padded = Buffer.concat([json, Buffer.alloc((4 - json.length % 4) % 4, 32)]);
const header = Buffer.alloc(20), chunk = Buffer.alloc(8);
header.writeUInt32LE(0x46546c67, 0); header.writeUInt32LE(2, 4);
header.writeUInt32LE(28 + padded.length + binary.length, 8);
header.writeUInt32LE(padded.length, 12); header.writeUInt32LE(0x4e4f534a, 16);
chunk.writeUInt32LE(binary.length, 0); chunk.writeUInt32LE(0x004e4942, 4);
const glb = Buffer.concat([header, padded, chunk, binary]);
const hash = createHash('sha256').update(glb).digest('hex');
const base = 'http://127.0.0.1:5689';
const counts = new Map(), requests = [];

createServer((req, res) => {
  const url = new URL(req.url, base);
  requests.push(req.url);
  if (['http://127.0.0.1:5678', 'http://127.0.0.1:5680'].includes(req.headers.origin)) res.setHeader('Access-Control-Allow-Origin', req.headers.origin);
  res.setHeader('Cache-Control', 'no-store');
  if (url.pathname === '/stats') {
    res.setHeader('Content-Type', 'application/json'); res.end(JSON.stringify(requests)); return;
  }
  if (url.pathname === '/poster.svg') {
    res.setHeader('Content-Type', 'image/svg+xml');
    res.end('<svg xmlns="http://www.w3.org/2000/svg" width="500" height="600"><rect width="500" height="600" fill="#eee8dd"/><rect x="170" y="110" width="160" height="280" rx="80" fill="#aa6174"/><text x="250" y="470" text-anchor="middle" fill="#302d28" font-size="22">TEST POSTER</text></svg>'); return;
  }
  if (url.pathname === '/lite.glb' && Number(url.searchParams.get('attempt')) > 1) {
    res.setHeader('Content-Type', 'model/gltf-binary'); res.end(glb); return;
  }
  if (url.pathname === '/manifest') {
    const scenario = url.searchParams.get('scenario') || 'retry';
    const attempt = (counts.get(scenario) || 0) + 1; counts.set(scenario, attempt);
    res.setHeader('Content-Type', 'application/json');
    if (scenario === 'denied') { res.end(JSON.stringify({ code: 500, msg: '资产尚未通过审核' })); return; }
    const resource = (tier) => ({ url: `${base}/${tier}.glb?attempt=${scenario === 'success' ? 2 : attempt}`, bytes: glb.length, sha256: hash });
    const data = { schemaVersion: '1.0', assetId: 'test', assetType: 'QUICK_TEXTURED',
      standard: resource('standard'), lite: resource('lite'),
      posterUrl: `${base}/${scenario === 'broken-poster' ? 'missing.png' : 'poster.svg'}?attempt=${attempt}`,
      disclaimer: '合成验收夹具，不是用户设计', modes: { orbit: true, gyro: false, webxr: false } };
    setTimeout(() => res.end(JSON.stringify({ code: 200, msg: '操作成功', data })), scenario === 'slow' ? 8000 : 0);
    return;
  }
  res.writeHead(404); res.end();
}).listen(5689, '127.0.0.1');
