import assert from 'node:assert/strict';
import { test } from 'node:test';

import { coverageHint, decodeMaskBits, sortedByFingerOrder, suggestSizes } from '../src/measure/nails.ts';

/** 造一枚检出：box 的 x 用于排序，毫米可给可不给。 */
function nail(x, widthMm = 12, score = 0.9) {
  return {
    index: 0,
    score,
    box: [x, 100, x + 40, 160],
    widthPx: 40,
    lengthPx: 60,
    angleDeg: 0,
    widthMm,
    lengthMm: widthMm === null ? null : 18,
    maskWidth: 64,
    maskHeight: 64,
    maskBits: '',
    maskAreaPx: 100,
  };
}

/** 任意位置的一枚检出：用来构造不同展开方向（横向/竖向/斜向）的照片。 */
function nailAt(x, y) {
  return { ...nail(x), box: [x, y, x + 40, y + 60] };
}

test('decodeMaskBits：位序为「每字节低位在前」', () => {
  // 0x01 → 第 0 位置位；0x80 → 第 7 位置位；0x02 → 第 9 位（第二字节第 1 位）
  const mask = decodeMaskBits(btoa(String.fromCharCode(0x01, 0x02, 0x80)), 8);
  assert.equal(mask[0], 1);
  assert.equal(mask[1], 0);
  assert.equal(mask[9], 1, '第二字节的第 1 位对应索引 8+1');
  assert.equal(mask[23], 1, '第三字节的第 7 位对应索引 16+7');
  assert.equal(mask.reduce((sum, value) => sum + value, 0), 3);
});

test('五指分配：右手按 x 升序（拇指在左），左手按 x 降序（拇指在右）', () => {
  const nails = [nail(300), nail(100), nail(500), nail(200), nail(400)];
  const right = suggestSizes(nails, 'RIGHT').map((item) => item.finger);
  assert.deepEqual(right, [
    'RIGHT_THUMB',
    'RIGHT_INDEX',
    'RIGHT_MIDDLE',
    'RIGHT_RING',
    'RIGHT_LITTLE',
  ]);
  // 左手把同一批检出反着读：x 最大的（画面最右）是拇指
  const left = suggestSizes(nails, 'LEFT').map((item) => item.finger);
  assert.deepEqual(left, ['LEFT_THUMB', 'LEFT_INDEX', 'LEFT_MIDDLE', 'LEFT_RING', 'LEFT_LITTLE']);
  assert.equal(suggestSizes(nails, 'LEFT')[0].nail.box[0], 500);
});

test('左右顺序反转开关能把分配整体翻过来', () => {
  const nails = [nail(100), nail(200), nail(300), nail(400), nail(500)];
  const normal = suggestSizes(nails, 'RIGHT').map((item) => item.nail.box[0]);
  const reversed = suggestSizes(nails, 'RIGHT', true).map((item) => item.nail.box[0]);
  assert.deepEqual(normal, [100, 200, 300, 400, 500]);
  assert.deepEqual(reversed, [500, 400, 300, 200, 100]);
});

test('手指展开方向按主轴判断：竖向摆手的照片改按 y 排序，不再被 x 带偏', () => {
  // 竖向展开：y 极差 400 远大于 x 极差 40（实测这类照片按 x 排会把小指那枚分给食指）
  const vertical = [nailAt(300, 500), nailAt(310, 100), nailAt(320, 400), nailAt(330, 200), nailAt(340, 300)];
  const right = sortedByFingerOrder(vertical, 'RIGHT').map((item) => item.box[1]);
  assert.deepEqual(right, [100, 200, 300, 400, 500], '右手沿 y 升序（拇指在上一侧）');
  const left = sortedByFingerOrder(vertical, 'LEFT').map((item) => item.box[1]);
  assert.deepEqual(left, [500, 400, 300, 200, 100], '左手取反向');
  // 同样 5 枚横向照片仍按 x，说明判据是"哪一轴更散"而不是写死 y
  const horizontal = [nailAt(100, 300), nailAt(200, 310), nailAt(300, 320), nailAt(400, 330), nailAt(500, 340)];
  assert.deepEqual(sortedByFingerOrder(horizontal, 'RIGHT').map((item) => item.box[0]), [100, 200, 300, 400, 500]);
});

test('主轴平手时取 x（行为可预期，不随抖动翻方向）；单枚/空数组不炸', () => {
  // 两轴极差都是 200，但两种排序读出来的 x 顺序互为反序——用 x 顺序就能验出选了哪一轴
  const tie = [nailAt(100, 300), nailAt(200, 200), nailAt(300, 100)];
  assert.deepEqual(sortedByFingerOrder(tie, 'RIGHT').map((item) => item.box[0]), [100, 200, 300]);
  assert.deepEqual(sortedByFingerOrder(tie, 'LEFT').map((item) => item.box[0]), [300, 200, 100]);
  assert.deepEqual(sortedByFingerOrder([nailAt(10, 10)], 'LEFT').length, 1);
  assert.deepEqual(sortedByFingerOrder([], 'RIGHT'), []);
});

test('超过五枚只取前五；不足五枚如实给出更少的行', () => {
  const many = suggestSizes([nail(100), nail(200), nail(300), nail(400), nail(500), nail(600)], 'RIGHT');
  assert.equal(many.length, 5);
  const few = suggestSizes([nail(100), nail(200)], 'RIGHT');
  assert.equal(few.length, 2);
  assert.deepEqual(few.map((item) => item.finger), ['RIGHT_THUMB', 'RIGHT_INDEX']);
});

test('未标定（毫米为 null）的检出不算越界，也不该被当成异常数据', () => {
  const [item] = suggestSizes([nail(100, null)], 'RIGHT');
  assert.equal(item.widthMm, null);
  assert.equal(item.plausible, true, '没有毫米值时不给"越界"警告');
});

test('甲宽越界会被标黄但保留原值', () => {
  const [wide] = suggestSizes([nail(100, 26)], 'RIGHT');
  assert.equal(wide.plausible, false);
  assert.equal(wide.widthMm, 26, '提示归提示，数值照原样给用户核对');
});

test('覆盖提示随检出数变化', () => {
  assert.match(coverageHint([nail(1), nail(2), nail(3), nail(4), nail(5)]), /5 枚/);
  assert.match(coverageHint([nail(1), nail(2), nail(3), nail(4), nail(5), nail(6)]), /多于五指/);
  assert.match(coverageHint([nail(1)]), /只检出 1 枚/);
});