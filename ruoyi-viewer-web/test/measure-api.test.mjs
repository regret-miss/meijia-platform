import assert from 'node:assert/strict';
import { test } from 'node:test';

import { requireNumericId } from '../src/measure/ids.ts';

test('19 位雪花 ID 原样透传，绝不经过 Number（精度会丢）', () => {
  const snowflake = '2101967856067846145';
  // 先钉住"为什么不能转数字"：Number 会把它取整成另一个 id
  assert.notEqual(String(Number(snowflake)), snowflake);
  assert.equal(requireNumericId(snowflake, '照片'), snowflake);
});

test('两端空白被裁掉，1 位到 19 位都接受', () => {
  assert.equal(requireNumericId('  123  ', '照片'), '123');
  assert.equal(requireNumericId('8', '照片'), '8');
  assert.equal(requireNumericId('9'.repeat(19), '照片'), '9'.repeat(19));
});

test('非数字、0 开头、空值一律拒绝并带上业务名', () => {
  for (const bad of ['', '   ', '12a', '2101967856067846145.0', '-1', '0', '0123', '1e18']) {
    assert.throws(() => requireNumericId(bad, '照片'), /照片标识异常/, `应拒绝 ${JSON.stringify(bad)}`);
  }
});