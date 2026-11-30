import assert from 'node:assert/strict';
import { test } from 'node:test';
import { closestFrozenTip, frozenSelection } from '../src/tryon/freezeResult.ts';

function result() {
  const bits = new Uint8Array(8192);
  for (let y = 32; y < 224; y++) for (let x = 64; x < 192; x++) {
    const i = y * 256 + x;
    bits[i >> 3] |= 1 << (i & 7);
  }
  return { imageWidth: 960, imageHeight: 540, qualityFlags: [], nails: [{ index: 0, score: .9, box: [100, 100, 300, 400], maskWidth: 256, maskHeight: 256, maskBits: Buffer.from(bits).toString('base64') }] };
}
test('缩小上传帧的box/mask精确映回原视频，镜像不参与数据换算', () => {
  const selected = frozenSelection(result(), 0, { width: 1920, height: 1080 });
  assert.deepEqual(selected.crop, { x: 200, y: 200, width: 400, height: 600 });
  assert.ok(Math.abs(selected.pose.x - 399.21875 / 1920) < 1e-6);
  assert.ok(Math.abs(selected.pose.y - 498.828125 / 1080) < 1e-6);
  assert.equal(selected.size, 256);
});
test('空mask或不存在的甲面不显示凭空贴合结果', () => {
  assert.throws(() => frozenSelection(result(), 1, { width: 1920, height: 1080 }), /没有找到/);
  const empty = result();empty.nails[0].maskBits = Buffer.alloc(8192).toString('base64');
  assert.throws(() => frozenSelection(empty, 0, { width: 1920, height: 1080 }), /边缘不完整/);
});

test('最近指尖按视频像素距离选，横竖屏不会被归一化空间误导', () => {
  const tips = [{ x: .1, y: 0 }, { x: 0, y: .15 }];
  assert.equal(closestFrozenTip(tips, { x: 0, y: 0 }, { width: 1920, height: 1080 }), tips[1]);
  assert.equal(tips[0].x, .1);
});
