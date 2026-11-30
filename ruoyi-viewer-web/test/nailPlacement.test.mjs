import assert from 'node:assert/strict';
import { test } from 'node:test';

import { LANDMARK_NAMES } from '../src/tryon/contract.ts';
import {
  nailPlacement,
  nailRotationZ,
  NAIL_BED_CENTER_BIAS,
  pixelsPerOrthoUnit,
  placementFromLandmarks,
  placementFromMask,
} from '../src/tryon/nailPlacement.ts';

const FRAME = { width: 720, height: 1280 };

/** 造一只手的 21 点，只有食指三点有值（其余填原点）。 */
function handWith({ dip, tip, mcp }) {
  const keypoints = Object.fromEntries(LANDMARK_NAMES.map((name) => [name, { x: 0, y: 0, z: 0 }]));
  keypoints.index_mcp = { ...mcp, z: 0 };
  keypoints.index_dip = { ...dip, z: 0 };
  keypoints.index_tip = { ...tip, z: 0 };
  return keypoints;
}

/** 把"甲面局部 +y"按 rotation.z 旋转后，落到正交空间的方向。 */
function localUpAfter(rotationZ) {
  return { x: -Math.sin(rotationZ), y: Math.cos(rotationZ) };
}

test('nailRotationZ：局部 +y 对齐到图像方向，且正交空间 y 轴是翻的', () => {
  // 手指朝右（图像 +x）→ 正交空间也是 +x
  const right = localUpAfter(nailRotationZ(1, 0));
  assert.ok(Math.abs(right.x - 1) < 1e-9 && Math.abs(right.y) < 1e-9, `实得 ${JSON.stringify(right)}`);
  // 手指朝下（图像 +y）→ 正交空间 y 向上，所以是 -y
  const down = localUpAfter(nailRotationZ(0, 1));
  assert.ok(Math.abs(down.x) < 1e-9 && Math.abs(down.y + 1) < 1e-9, `实得 ${JSON.stringify(down)}`);
  // 手指朝上（图像 -y）→ 正交 +y
  const up = localUpAfter(nailRotationZ(0, -1));
  assert.ok(Math.abs(up.y - 1) < 1e-9);
  // 手指朝左 → 正交 -x
  const left = localUpAfter(nailRotationZ(-1, 0));
  assert.ok(Math.abs(left.x + 1) < 1e-9);
});

test('nailRotationZ：旧公式（-atan2）整整差 90°——这正是"甲面朝上不贴手指"的根因', () => {
  // 手指朝右时旧公式给 0 → 局部 +y 指向正交 +y（画面上方）
  const legacy = localUpAfter(-Math.atan2(0, 1));
  assert.ok(Math.abs(legacy.x) < 1e-9 && Math.abs(legacy.y - 1) < 1e-9, '旧公式应指向正上方');
  // 新公式给 -π/2 → 指向正交 +x（手指方向）
  assert.ok(Math.abs(nailRotationZ(1, 0) + Math.PI / 2) < 1e-9);
});

test('pixelsPerOrthoUnit：两轴分母不同，正交空间的"单位"不是正方形', () => {
  // 横向 1 个正交单位 = 帧宽像素，纵向 = 帧高像素
  assert.equal(pixelsPerOrthoUnit(1, 0, FRAME), 720);
  assert.equal(pixelsPerOrthoUnit(0, 1, FRAME), 1280);
  // 斜向介于两者之间
  const diagonal = pixelsPerOrthoUnit(1, 1, FRAME);
  assert.ok(diagonal > 720 && diagonal < 1280);
  // 退化输入不返回 0（否则调用方会算出 Infinity 缩放）
  assert.equal(pixelsPerOrthoUnit(0, 0, FRAME), 720);
});

test('placementFromMask：位置取 mask 质心、朝向随长轴、分轴缩放让显示尺寸等于实测像素', () => {
  // 质心在画面正中；PCA 长轴水平；沿轴跨度 = 帧宽的 10%（72px）、垂直跨度 = 帧高的 5%（64px）
  const placement = placementFromMask(
    { x: 0.5, y: 0.5, angle: 0, length: 0.1, width: 0.05, coverage: 0.1, pixels: 500 },
    { x: 0.55, y: 0.5 },
    FRAME,
    1.35,
  );
  assert.ok(placement);
  assert.equal(placement.source, 'mask');
  assert.equal(placement.x, 0.5);
  assert.equal(placement.y, 0.5);
  assert.equal(placement.axisAngle, 0);
  // 甲长轴水平：沿轴用帧宽换算、垂直方向用帧高换算
  // 甲宽方向缩放 = widthPx / perUnitAcross = 64 / 1280
  assert.ok(Math.abs(placement.scaleX - 64 / 1280) < 1e-9, `scaleX=${placement.scaleX}`);
  // 甲长方向缩放 = lengthPx / (aspect * perUnitAlong) = 72 / (1.35 * 720)
  assert.ok(
    Math.abs(placement.scaleY - 72 / (1.35 * 720)) < 1e-9,
    `scaleY=${placement.scaleY}`,
  );
  // 关键性质：甲面显示出来的宽/长（视频像素）必须等于实测值
  const shownWidthPx = placement.scaleX * pixelsPerOrthoUnit(0, 1, FRAME);
  const shownLengthPx = placement.scaleY * 1.35 * pixelsPerOrthoUnit(1, 0, FRAME);
  assert.ok(Math.abs(shownWidthPx - 64) < 1e-6, `显示宽 ${shownWidthPx}`);
  assert.ok(Math.abs(shownLengthPx - 72) < 1e-6, `显示长 ${shownLengthPx}`);
});

test('placementFromMask：手指横放与竖放得到同样的物理尺寸（归一化各向异性被消除）', () => {
  // 同一枚指甲（同为 72px 长、64px 宽），一次长轴水平、一次长轴竖直
  const horizontal = placementFromMask(
    { x: 0.5, y: 0.5, angle: 0, length: 72 / 720, width: 64 / 1280, coverage: 0.1, pixels: 500 },
    null,
    FRAME,
    1.35,
  );
  const vertical = placementFromMask(
    { x: 0.5, y: 0.5, angle: Math.PI / 2, length: 72 / 720, width: 64 / 1280, coverage: 0.1, pixels: 500 },
    null,
    FRAME,
    1.35,
  );
  const shownWidth = (p) => p.scaleX * pixelsPerOrthoUnit(-Math.sin(p.axisAngle), Math.cos(p.axisAngle), FRAME);
  const shownLength = (p) => p.scaleY * 1.35 * pixelsPerOrthoUnit(Math.cos(p.axisAngle), Math.sin(p.axisAngle), FRAME);
  // 注意：maskPose 的 length 恒按帧宽归一、width 恒按帧高归一，所以"竖放"那一组喂进来的
  // 数值本身代表不同的像素量——这里比较的是"换算出来的显示像素"是否忠于各自输入
  assert.ok(Math.abs(shownWidth(horizontal) - 64) < 1e-6);
  assert.ok(Math.abs(shownWidth(vertical) - 64) < 1e-6);
  assert.ok(Math.abs(shownLength(horizontal) - 72) < 1e-6);
  assert.ok(Math.abs(shownLength(vertical) - 72) < 1e-6);
});

test('placementFromMask：PCA 长轴没有方向，用指尖消歧（否则甲尖甲根会倒过来）', () => {
  const pose = { x: 0.5, y: 0.5, angle: 0, length: 0.1, width: 0.05, coverage: 0.1, pixels: 500 };
  // 指尖在右侧 → 保持 angle=0
  const towardRight = placementFromMask(pose, { x: 0.6, y: 0.5 }, FRAME, 1.35);
  assert.equal(towardRight.axisAngle, 0);
  // 指尖在左侧 → 翻转 180°
  const towardLeft = placementFromMask(pose, { x: 0.4, y: 0.5 }, FRAME, 1.35);
  assert.ok(Math.abs(Math.abs(towardLeft.axisAngle) - Math.PI) < 1e-9, `实得 ${towardLeft.axisAngle}`);
});

test('placementFromLandmarks：甲床取 dip→tip，中心在中点附近而不是指尖', () => {
  const keypoints = handWith({
    mcp: { x: 0.4, y: 0.7 },
    dip: { x: 0.4, y: 0.5 },
    tip: { x: 0.4, y: 0.4 },
  });
  const placement = placementFromLandmarks(keypoints, FRAME, 1.35);
  assert.ok(placement);
  assert.equal(placement.source, 'landmarks');
  // dip→tip 在像素上是 128px；中心 = 中点再沿**指尖方向**偏 5%。
  // 指尖在 y 更小的一侧（图像 y 向下），所以偏置是往 −y 走
  const midpointPx = ((0.5 + 0.4) / 2) * 1280;
  const expectedY = (midpointPx - 128 * NAIL_BED_CENTER_BIAS) / 1280;
  assert.ok(Math.abs(placement.y - expectedY) < 1e-9, `y=${placement.y} 期望 ${expectedY}`);
  // 关键：中心必须落在甲床上（指尖与指根之间），旧代码把它摆在 index_tip 上，
  // 于是甲面整片伸到指尖外面——这正是"贴合不紧密"最直观的那一半
  assert.ok(placement.y > 0.4, `中心不该越过指尖：${placement.y}`);
  assert.ok(placement.y < 0.5, `中心不该退到指根以外：${placement.y}`);
  // 甲长 = dip→tip 的像素长度
  const shownLength = placement.scaleY * 1.35 * pixelsPerOrthoUnit(0, 1, FRAME);
  assert.ok(Math.abs(shownLength - 128) < 1e-6, `显示甲长 ${shownLength}`);
});

test('placementFromLandmarks：甲长轴竖放时朝向沿手指、不随横竖改变物理尺寸', () => {
  const vertical = placementFromLandmarks(
    handWith({ mcp: { x: 0.5, y: 0.8 }, dip: { x: 0.5, y: 0.5 }, tip: { x: 0.5, y: 0.4 } }),
    FRAME,
    1.35,
  );
  const horizontal = placementFromLandmarks(
    handWith({ mcp: { x: 0.2, y: 0.5 }, dip: { x: 0.4, y: 0.5 }, tip: { x: 0.45, y: 0.5 } }),
    FRAME,
    1.35,
  );
  // 竖放：dip→tip = 0.1*1280 = 128px
  assert.ok(Math.abs(vertical.scaleY * 1.35 * pixelsPerOrthoUnit(0, 1, FRAME) - 128) < 1e-6);
  // 横放：dip→tip = 0.05*720 = 36px
  assert.ok(Math.abs(horizontal.scaleY * 1.35 * pixelsPerOrthoUnit(1, 0, FRAME) - 36) < 1e-6);
  // 朝向分别是"朝上"和"朝右"
  assert.ok(Math.abs(vertical.axisAngle + Math.PI / 2) < 1e-9);
  assert.equal(horizontal.axisAngle, 0);
});

test('placementFromLandmarks：退化输入返回 null（不产生 NaN 位姿）', () => {
  const degenerate = handWith({
    mcp: { x: 0.5, y: 0.5 },
    dip: { x: 0.5, y: 0.5 },
    tip: { x: 0.5, y: 0.5 },
  });
  assert.equal(placementFromLandmarks(degenerate, FRAME, 1.35), null);
  assert.equal(placementFromLandmarks(degenerate, { width: 0, height: 0 }, 1.35), null);
});

test('nailPlacement：有 mask 用 mask，没 mask 退关键点，都没有返回 null', () => {
  const keypoints = handWith({
    mcp: { x: 0.4, y: 0.7 },
    dip: { x: 0.4, y: 0.5 },
    tip: { x: 0.4, y: 0.4 },
  });
  const pose = { x: 0.5, y: 0.5, angle: 0, length: 0.1, width: 0.05, coverage: 0.1, pixels: 500 };

  assert.equal(nailPlacement({ pose, keypoints, frame: FRAME, aspect: 1.35 }).source, 'mask');
  assert.equal(nailPlacement({ pose: null, keypoints, frame: FRAME, aspect: 1.35 }).source, 'landmarks');
  assert.equal(nailPlacement({ pose: null, keypoints: null, frame: FRAME, aspect: 1.35 }), null);
  // mask 存在但退化（跨度为 0）时应退到关键点，而不是整帧不出甲面
  const degeneratePose = { ...pose, length: 0 };
  assert.equal(
    nailPlacement({ pose: degeneratePose, keypoints, frame: FRAME, aspect: 1.35 }).source,
    'landmarks',
  );
});
