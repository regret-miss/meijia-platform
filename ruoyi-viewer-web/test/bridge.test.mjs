import assert from 'node:assert/strict';
import { test } from 'node:test';

import { isWechatUa, orderPath } from '../src/bridge.ts';

test('isWechatUa：只认微信 web-view 的 miniProgram 标记', () => {
  assert.equal(
    isWechatUa('Mozilla/5.0 (iPhone) AppleWebKit/605.1.15 MicroMessenger/8.0.49 miniProgram'),
    true,
  );
  assert.equal(isWechatUa('Mozilla/5.0 (iPhone) MicroMessenger/8.0.49'), false, '微信内普通网页没有该标记');
  assert.equal(isWechatUa('Mozilla/5.0 (Windows NT 10.0) Chrome/126.0 Safari/537.36'), false);
});

test('orderPath：designVersionId 优先、designId 兜底、都没有就不带参', () => {
  assert.equal(orderPath('?assetId=1&designVersionId=99'), '/pages-sub/order/create?designVersionId=99');
  assert.equal(orderPath('?designId=42'), '/pages-sub/order/create?designVersionId=42');
  assert.equal(orderPath('?designVersionId=7&designId=42'), '/pages-sub/order/create?designVersionId=7');
  assert.equal(orderPath(''), '/pages-sub/order/create');
  assert.equal(orderPath('?assetId=1'), '/pages-sub/order/create', '与下单无关的参数不往原生页带');
});