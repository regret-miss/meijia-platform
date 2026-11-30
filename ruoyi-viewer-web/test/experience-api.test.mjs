import assert from 'node:assert/strict';
import { test } from 'node:test';

import { fetchManifest } from '../src/api/experience.ts';

const manifest = {
  schemaVersion: '1.0', assetId: 'asset-1', assetType: 'QUICK_TEXTURED',
  standard: { url: '/standard.glb' }, lite: { url: '/lite.glb' },
  posterUrl: '/poster.webp', disclaimer: '仅用于视觉体验',
  modes: { orbit: true, gyro: true, webxr: false },
};

function mockRequest(t, responder, search = '?token=test-session') {
  const originalWindow = Object.getOwnPropertyDescriptor(globalThis, 'window');
  Object.defineProperty(globalThis, 'window', { configurable: true, value: { location: { search } } });
  t.after(() => {
    if (originalWindow) Object.defineProperty(globalThis, 'window', originalWindow);
    else delete globalThis.window;
  });
  t.mock.method(globalThis, 'fetch', responder);
}

test('现取清单：复用消费者会话、URL 和取消信号，每次重试都发请求', async (t) => {
  const calls = [];
  const controller = new AbortController();
  mockRequest(t, async (url, options) => {
    calls.push({ url, options });
    return Response.json({ code: 200, msg: '操作成功', data: manifest });
  });
  assert.deepEqual(await fetchManifest('asset /1', controller.signal), manifest);
  await fetchManifest('asset /1', controller.signal);
  assert.equal(calls.length, 2);
  for (const { url, options } of calls) {
    assert.equal(url, '/api/open/nail/experience-3d-assets/asset%20%2F1/viewer-manifest');
    assert.equal(options.cache, 'no-store');
    assert.equal(options.headers['X-Nail-Token'], 'test-session');
    assert.equal(options.signal, controller.signal);
  }
});

test('壳页提供的 manifest 地址优先，不改后端契约', async (t) => {
  mockRequest(t, async (url, options) => {
    assert.equal(url, '/explicit-manifest');
    assert.deepEqual(options.headers, {});
    return Response.json({ code: 200, data: manifest });
  }, '?manifest=%2Fexplicit-manifest');
  await fetchManifest('asset-1');
});

test('HTTP 200 内业务失败与非 200 响应均保留后端 msg', async (t) => {
  let status = 200;
  mockRequest(t, async () => Response.json({ code: 500, msg: '资产尚未通过审核' }, { status }));
  await assert.rejects(fetchManifest('asset-1'), /资产尚未通过审核/);
  status = 403;
  await assert.rejects(fetchManifest('asset-1'), /资产尚未通过审核/);
});

test('代理 HTML 错误和未登录响应给出可读原因，不泄漏 JSON 解析错误', async (t) => {
  let status = 502;
  mockRequest(t, async () => new Response('<html>upstream unavailable</html>', { status }));
  await assert.rejects(fetchManifest('asset-1'), /设计接口暂不可用（502）/);
  status = 401;
  await assert.rejects(fetchManifest('asset-1'), /登录状态已失效/);
  status = 200;
  await assert.rejects(fetchManifest('asset-1'), /响应格式异常/);
});

test('缺失 data、资源或 modes 的成功响应不进入渲染器', async (t) => {
  let data;
  mockRequest(t, async () => Response.json({ code: 200, data }));
  for (const invalid of [null, {}, { ...manifest, lite: {} }, { ...manifest, modes: null }, { ...manifest, modes: { orbit: true } }]) {
    data = invalid;
    await assert.rejects(fetchManifest('asset-1'), /资产清单不完整/);
  }
});

test('取消请求保留 AbortError，交由页面的请求代次丢弃', async (t) => {
  const controller = new AbortController();
  mockRequest(t, async (_url, { signal }) => {
    controller.abort();
    signal.throwIfAborted();
  });
  await assert.rejects(fetchManifest('asset-1', controller.signal), { name: 'AbortError' });
});
