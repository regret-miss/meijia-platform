import assert from 'node:assert/strict';
import { test } from 'node:test';

import { CameraError, cameraFailure } from '../src/tryon/camera.ts';

/** 造一个只有 name/message 的异常：真机上拿到的就是 DOMException 的这两个字段。 */
function domLike(name, message = '') {
  const error = new Error(message);
  error.name = name;
  return error;
}

test('权限被拒时给出"去哪开权限"的可执行建议，而不是原文', () => {
  const failure = cameraFailure(domLike('NotAllowedError', 'Permission denied'));
  assert.equal(failure.code, 'PERMISSION_DENIED');
  assert.match(failure.advice, /允许/);
  // 原文对用户没有信息量，不该出现在建议里
  assert.doesNotMatch(failure.advice, /Permission denied/);
});

test('SecurityError 也归到权限（部分内核用它表示被策略拦下）', () => {
  assert.equal(cameraFailure(domLike('SecurityError')).code, 'PERMISSION_DENIED');
});

test('没有设备 / 设备被占用 / 参数不支持分别归因', () => {
  assert.equal(cameraFailure(domLike('NotFoundError')).code, 'NO_DEVICE');
  assert.equal(cameraFailure(domLike('NotReadableError')).code, 'DEVICE_BUSY');
  assert.equal(cameraFailure(domLike('OverconstrainedError')).code, 'CONSTRAINTS');
  // AbortError 在移动端常表现为"设备刚被别的应用抢走"
  assert.equal(cameraFailure(domLike('AbortError')).code, 'DEVICE_BUSY');
});

test('NotSupportedError 归到"环境不支持"（无头 Chromium 与旧 WebView 实测抛的是它）', () => {
  const failure = cameraFailure(domLike('NotSupportedError', 'Not supported'));
  assert.equal(failure.code, 'UNSUPPORTED');
  // 归到已知类别后就不该再把裸原文丢给用户
  assert.doesNotMatch(failure.advice, /Not supported/);
});

test('预检抛出的 CameraError 直接用其归因（http 页不给 getUserMedia）', () => {
  const insecure = cameraFailure(new CameraError('INSECURE_CONTEXT', '需要 HTTPS'));
  assert.equal(insecure.code, 'INSECURE_CONTEXT');
  assert.match(insecure.advice, /https/);
  assert.equal(cameraFailure(new CameraError('UNSUPPORTED', 'x')).code, 'UNSUPPORTED');
});

test('未知异常兜底：保留原文，方便真机排查', () => {
  const failure = cameraFailure(new Error('boom'));
  assert.equal(failure.code, 'UNKNOWN');
  assert.match(failure.advice, /boom/);
  // 非 Error 输入也不能抛
  assert.equal(cameraFailure('weird').code, 'UNKNOWN');
  assert.equal(cameraFailure(undefined).code, 'UNKNOWN');
});