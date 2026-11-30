import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  assertProfilesValid,
  halfWidthAt,
  NAIL_PROFILES,
  nailLengthMm,
  nailSurface,
  nailBacking,
  tipFactor,
  WIDEST_AT,
} from '../../packages/nail-viewer/src/nailShape.ts';
import { MODELS, MODEL_LABELS } from '../../packages/nail-viewer/src/types.ts';

test('原有 12 款兼容甲型及两款细长甲型参数齐全且合法', () => {
  assertProfilesValid();
  assert.equal(MODELS.length, 14);
  for (const model of MODELS) {
    assert.ok(NAIL_PROFILES[model], `${model} 缺参数`);
    assert.ok(MODEL_LABELS[model], `${model} 缺中文标签`);
  }
});

test('halfWidthAt：甲根最窄、中前段最宽、甲尖收口，全程单调不增段清晰', () => {
  const profile = NAIL_PROFILES.OVAL_MEDIUM;
  const base = halfWidthAt(profile, 0);
  const widest = halfWidthAt(profile, WIDEST_AT);
  assert.equal(base, profile.baseWidthRatio, '甲根半宽应等于 baseWidthRatio');
  assert.equal(widest, 1, '最宽处应归一化到 1');
  assert.ok(base < widest, '甲根应比最宽处窄');

  // 甲根→最宽处单调增
  let previous = 0;
  for (let i = 0; i <= 40; i += 1) {
    const u = (i / 40) * WIDEST_AT;
    const current = halfWidthAt(profile, u);
    assert.ok(current >= previous - 1e-9, `甲根段在 u=${u} 处变窄了`);
    previous = current;
  }
  // 最宽处→甲尖单调减
  previous = 1;
  for (let i = 0; i <= 40; i += 1) {
    const u = WIDEST_AT + ((1 - WIDEST_AT) * i) / 40;
    const current = halfWidthAt(profile, u);
    assert.ok(current <= previous + 1e-9, `甲尖段在 u=${u} 处变宽了`);
    previous = current;
  }
  assert.ok(Math.abs(halfWidthAt(profile, 1) - profile.tipEdgeRatio) < 1e-9, '甲尖收口应等于 tipEdgeRatio');
});

test('halfWidthAt：越界输入被夹住，不产生 NaN 或负宽度', () => {
  const profile = NAIL_PROFILES.ALMOND_LONG;
  assert.equal(halfWidthAt(profile, -5), halfWidthAt(profile, 0));
  assert.equal(halfWidthAt(profile, 5), halfWidthAt(profile, 1));
  for (const u of [-1, 0, 0.5, 1, 2]) {
    const value = halfWidthAt(profile, u);
    assert.ok(Number.isFinite(value) && value >= 0, `u=${u} 得到非法宽度 ${value}`);
  }
});

test('tipFactor：六种甲尖都单调不增、终值等于 tipEdgeRatio', () => {
  const tips = ['SQUARE', 'ROUND', 'OVAL', 'ALMOND', 'COFFIN', 'STILETTO'];
  for (const tip of tips) {
    const edge = 0.4;
    assert.equal(tipFactor(tip, 0, edge), 1, `${tip} 在最宽处应为 1`);
    assert.ok(Math.abs(tipFactor(tip, 1, edge) - edge) < 1e-9, `${tip} 终值应为 ${edge}`);
    let previous = 1;
    for (let i = 0; i <= 50; i += 1) {
      const current = tipFactor(tip, i / 50, edge);
      assert.ok(current <= previous + 1e-9, `${tip} 在 t=${i / 50} 处变宽了`);
      previous = current;
    }
  }
});

test('tipFactor：甲尖形状确实互相不同（否则 12 甲型只是换个标签）', () => {
  const edge = 0.3;
  const mid = (tip) => tipFactor(tip, 0.5, edge);
  // 半程处的宽度排序应当与观感一致：方 > 圆 > 椭圆 > 棺 > 杏仁 > 尖
  assert.ok(mid('SQUARE') > mid('ROUND'), '方形应比圆形更钝');
  assert.ok(mid('ROUND') > mid('OVAL'), '圆形应比椭圆更钝');
  assert.ok(mid('OVAL') > mid('COFFIN'), '椭圆应比棺形更宽');
  assert.ok(mid('COFFIN') > mid('ALMOND'), '棺形应比杏仁更宽');
  assert.ok(mid('ALMOND') > mid('STILETTO'), '杏仁应比尖形更宽');
  // 六种互不相同——这才是"12 甲型不是换个标签"的实质
  const values = ['SQUARE', 'ROUND', 'OVAL', 'ALMOND', 'COFFIN', 'STILETTO'].map(mid);
  assert.equal(new Set(values.map((v) => v.toFixed(6))).size, values.length, `甲尖形状有重复：${values}`);
});

test('tipFactor：圆头是"先慢后快"，方头几乎满宽到末端（几何口径别搞反）', () => {
  // 圆头（末端半圆）在 1/4 处应当还很宽，到 3/4 处才明显收
  const quarter = tipFactor('ROUND', 0.25, 0.3);
  const threeQuarters = tipFactor('ROUND', 0.75, 0.3);
  assert.ok(quarter > 0.9, `圆头在 1/4 处应仍接近满宽，实得 ${quarter}`);
  assert.ok(threeQuarters < 0.75, `圆头在 3/4 处应已明显收，实得 ${threeQuarters}`);
  // 反过来：尖形（stiletto）早期就掉得快
  assert.ok(tipFactor('STILETTO', 0.25, 0.3) < quarter, '尖形应比圆形更早收');
});

test('nailSurface：网格尺寸、顶点数与索引数自洽', () => {
  const surface = nailSurface(NAIL_PROFILES.SQUARE_MEDIUM, { lengthSegments: 4, widthSegments: 6 });
  const rows = 5;
  const columns = 7;
  assert.equal(surface.positions.length, rows * columns * 3);
  assert.equal(surface.uvs.length, rows * columns * 2);
  assert.equal(surface.indices.length, 4 * 6 * 6);
  // 索引不越界（越界会让渲染整片消失，且很难看出原因）
  const maxIndex = rows * columns - 1;
  for (const index of surface.indices) {
    assert.ok(index >= 0 && index <= maxIndex, `索引越界：${index}`);
  }
});

test('nailSurface：宽度分段为奇数时补成偶数（保证左右对称）', () => {
  const surface = nailSurface(NAIL_PROFILES.ROUND_SHORT, { lengthSegments: 2, widthSegments: 5 });
  const rows = 3;
  const columns = surface.positions.length / (rows * 3);
  assert.equal(columns, 7, '5 段应补成 6 段（7 列）');
  assert.equal((columns - 1) % 2, 0, '分段数应为偶数，否则采样点落不到中线上');
});

test('nailSurface：几何左右对称、中线在 x=0、宽度不超半个甲宽', () => {
  const profile = NAIL_PROFILES.OVAL_LONG;
  const surface = nailSurface(profile, { lengthSegments: 8, widthSegments: 8 });
  const columns = 9;
  for (let row = 0; row <= 8; row += 1) {
    const left = surface.positions[(row * columns + 0) * 3];
    const right = surface.positions[(row * columns + 8) * 3];
    assert.ok(Math.abs(left + right) < 1e-9, `第 ${row} 行左右不对称：${left} / ${right}`);
    const middle = surface.positions[(row * columns + 4) * 3];
    assert.ok(Math.abs(middle) < 1e-9, `第 ${row} 行中线不在 0：${middle}`);
    assert.ok(Math.abs(left) <= 0.5 + 1e-9, `第 ${row} 行超出半个甲宽：${left}`);
  }
});

test('nailSurface：长宽比体现在网格上（长甲 y 跨度更大）', () => {
  const short = nailSurface(NAIL_PROFILES.SQUARE_SHORT, { lengthSegments: 2, widthSegments: 2 });
  const long = nailSurface(NAIL_PROFILES.SQUARE_LONG, { lengthSegments: 2, widthSegments: 2 });
  const ys = (surface) => surface.positions.filter((_, i) => i % 3 === 1);
  const span = (surface) => Math.max(...ys(surface)) - Math.min(...ys(surface));
  assert.ok(span(long) > span(short), '长甲型的 y 跨度应更大');
  assert.ok(Math.abs(span(long) - NAIL_PROFILES.SQUARE_LONG.aspect) < 1e-6);
  assert.ok(Math.abs(span(short) - NAIL_PROFILES.SQUARE_SHORT.aspect) < 1e-6);
});

test('nailSurface：原点在甲面中心（AR 拿到的位置是可见指甲质心，原点在甲根会把甲面推出去半张）', () => {
  const surface = nailSurface(NAIL_PROFILES.OVAL_MEDIUM, { lengthSegments: 8, widthSegments: 4 });
  const ys = surface.positions.filter((_, i) => i % 3 === 1);
  const min = Math.min(...ys);
  const max = Math.max(...ys);
  const aspect = NAIL_PROFILES.OVAL_MEDIUM.aspect;
  // 顶点存在 Float32Array 里，比较要给容差（-0.675 会存成 -0.67500001192…）
  const tolerance = 1e-5;
  assert.ok(Math.abs(min + max) < tolerance, `长轴不对称：min=${min} max=${max}`);
  assert.ok(Math.abs(min + aspect / 2) < tolerance, `甲根应落在 -aspect/2，实得 ${min}`);
  assert.ok(Math.abs(max - aspect / 2) < tolerance, `甲尖应落在 +aspect/2，实得 ${max}`);
});

test('nailSurface：UV 让 u 沿甲宽、v 沿甲长（AR 贴 mask 的方向契约）', () => {
  const surface = nailSurface(NAIL_PROFILES.ALMOND_MEDIUM, { lengthSegments: 2, widthSegments: 2 });
  const columns = 3;
  // 同一行内 u 递增、v 不变
  assert.equal(surface.uvs[(0 * columns + 0) * 2 + 1], 0);
  assert.equal(surface.uvs[(0 * columns + 2) * 2 + 1], 0);
  assert.ok(surface.uvs[(0 * columns + 2) * 2] > surface.uvs[(0 * columns + 0) * 2]);
  // 同一列内 v 递增、u 不变
  assert.equal(surface.uvs[(0 * columns + 0) * 2], surface.uvs[(2 * columns + 0) * 2]);
  assert.ok(surface.uvs[(2 * columns + 0) * 2 + 1] > surface.uvs[(0 * columns + 0) * 2 + 1]);
});

test('nailSurface：拱度中央高于两侧，甲尖高于甲根', () => {
  const profile = NAIL_PROFILES.COFFIN_MEDIUM;
  const surface = nailSurface(profile, { lengthSegments: 8, widthSegments: 8 });
  const columns = 9;
  const z = (row, column) => surface.positions[(row * columns + column) * 3 + 2];
  assert.ok(z(4, 4) > z(4, 0), '中央应比边缘高（横向拱度）');
  assert.ok(z(4, 4) > z(4, 8), '中央应比另一侧边缘高');
  assert.ok(z(8, 4) > z(0, 4), '甲尖应比甲根高（纵向翘度）');
});

test('nailLengthMm：按甲宽与长宽比换算', () => {
  assert.equal(nailLengthMm(NAIL_PROFILES.SQUARE_MEDIUM, 12), 12 * 1.35);
  assert.equal(nailLengthMm(NAIL_PROFILES.STILETTO_LONG, 10), 10 * 1.95);
});

test('nailSurface：12 甲型全部三角面朝向 +Z，默认正视角不被背面剔除', () => {
  for (const model of MODELS) {
    const { positions, indices } = nailSurface(NAIL_PROFILES[model]);
    for (let offset = 0; offset < indices.length; offset += 3) {
      const a = indices[offset] * 3;
      const b = indices[offset + 1] * 3;
      const c = indices[offset + 2] * 3;
      // (B−A) × (C−A) 的 z 分量须为正，与甲面拱起方向和默认相机同侧。
      const normalZ =
        (positions[b] - positions[a]) * (positions[c + 1] - positions[a + 1]) -
        (positions[b + 1] - positions[a + 1]) * (positions[c] - positions[a]);
      assert.ok(normalZ > 0, `${model} 第 ${offset / 3} 个三角面背向相机或退化`);
    }
  }
});

test('真实轮廓：甲根呈弧线，圆/椭圆/杏仁/尖形没有平截口，方圆/棺形保留平口', () => {
  for (const model of MODELS) {
    const profile = NAIL_PROFILES[model];
    const surface = nailSurface(profile, { lengthSegments: 32, widthSegments: 24 });
    const y = (row, col) => surface.positions[(row * 25 + col) * 3 + 1];
    assert.ok(y(0, 12) < y(0, 0) && y(0, 12) < y(0, 24), `${model} 甲根仍是平边`);
    if (['SQUARE', 'COFFIN'].includes(profile.tip)) {
      assert.equal(y(32, 6), y(32, 12), `${model} 中央平口丢失`);
      assert.ok(y(32, 0) < y(32, 6), `${model} 角部未柔化`);
    } else {
      for (let col = 0; col < 12; col++) {
        assert.ok(y(32, col + 1) > y(32, col), `${model} 甲尖有平截口`);
      }
    }
  }
});

test('12 款薄壳无开口或退化面，内侧与正面分离，默认面数符合 LITE 上限', () => {
  for (const model of MODELS) {
    const front = nailSurface(NAIL_PROFILES[model]);
    const backing = nailBacking(front);
    const vertexCount = front.positions.length / 3;
    for (let i = 0; i < vertexCount; i++) {
      assert.equal(front.positions[i * 3], backing.positions[i * 3]);
      assert.equal(front.positions[i * 3 + 1], backing.positions[i * 3 + 1]);
      const thickness = front.positions[i * 3 + 2] - backing.positions[i * 3 + 2];
      assert.ok(thickness > .011 && thickness < .023, `${model} 内侧穿透或异常增厚`);
    }
    assert.ok((front.indices.length + backing.indices.length) / 3 <= 5000);
    // 按位置焊接重复的法线边界顶点，每条边必须被两个方向相反的三角形共享。
    const edges = new Map();
    let volume = 0;
    for (const data of [front, backing]) {
      const point = (i) => [...data.positions.slice(i * 3, i * 3 + 3)];
      const key = (p) => p.map(v => Math.round(v * 1e6)).join(',');
      for (let i = 0; i < data.indices.length; i += 3) {
        const [a, b, c] = [...data.indices.slice(i, i + 3)].map(point);
        const u = b.map((v, j) => v - a[j]), v = c.map((v, j) => v - a[j]);
        const cross = [u[1]*v[2]-u[2]*v[1], u[2]*v[0]-u[0]*v[2], u[0]*v[1]-u[1]*v[0]];
        assert.ok(Math.hypot(...cross) > 1e-10, `${model} 退化面`);
        volume += a.reduce((sum, value, j) => sum + value * cross[j], 0) / 6;
        const keys = [a, b, c].map(key);
        for (let j = 0; j < 3; j++) {
          const from = keys[j], to = keys[(j + 1) % 3];
          const id = [from, to].sort().join('|');
          const edge = edges.get(id) || { count: 0, winding: 0 };
          edge.count++; edge.winding += from < to ? 1 : -1; edges.set(id, edge);
        }
      }
    }
    assert.ok(volume > 0, `${model} 外表面方向错误`);
    for (const edge of edges.values()) {
      assert.equal(edge.count, 2, `${model} 薄壳有开口或重叠`);
      assert.equal(edge.winding, 0, `${model} 边缘绕序错误`);
    }
  }
});

test('12 款外轮廓保持凸形，侧缘与甲尖之间不出现内凹腰线', () => {
  for (const model of MODELS) {
    const { positions, perimeter } = nailSurface(NAIL_PROFILES[model]);
    for (let i = 0; i < perimeter.length; i++) {
      const a = perimeter[i] * 3;
      const b = perimeter[(i + 1) % perimeter.length] * 3;
      const c = perimeter[(i + 2) % perimeter.length] * 3;
      const turn = (positions[b] - positions[a]) * (positions[c + 1] - positions[b + 1])
        - (positions[b + 1] - positions[a + 1]) * (positions[c] - positions[b]);
      assert.ok(turn >= -1e-8, `${model} 边界 ${i} 出现内凹，不能只凭宽度单调判定轮廓正确`);
    }
  }
});
test('短方圆：主要侧壁近直，平口明显宽于圆角，避免退化成椭圆甲', () => {
  const profile = NAIL_PROFILES.SQUARE_SHORT;
  // §2.7 外形验收的宽容边界，不把当前参数值硬编码成测试答案。
  for (const v of [.25, .4, .55, .7, .85]) {
    assert.ok(halfWidthAt(profile, v) >= .94, `侧壁在 ${v} 处过早收窄`);
  }
  const { positions, uvs } = nailSurface(profile);
  const front = [];
  for (let i = 0; i < uvs.length / 2; i++) {
    if (uvs[i * 2 + 1] === 1) front.push([positions[i * 3], positions[i * 3 + 1]]);
  }
  const top = Math.max(...front.map(point => point[1]));
  const flat = front.filter(point => Math.abs(point[1] - top) < 1e-6);
  const span = Math.max(...flat.map(point => point[0])) - Math.min(...flat.map(point => point[0]));
  assert.ok(span >= .5, '加大圆角后中央仍保留至少半宽的平口');
  assert.ok(front[0][1] < top && front.at(-1)[1] < top, '两端仍需小圆角');
});

test('首批短中长甲型：甲根不过度收尖，长甲有独立比例，杏仁肩部不收成直线', () => {
  const selected = ['ROUND_SHORT', 'SQUARE_SHORT', 'OVAL_MEDIUM', 'ALMOND_MEDIUM', 'SQUARE_LONG', 'OVAL_LONG', 'ALMOND_LONG'];
  for (const model of selected) {
    const profile = NAIL_PROFILES[model];
    assert.ok(profile.baseWidthRatio >= .8, `${model} 甲根过窄`);
    const surface = nailSurface(profile);
    const y = (col) => surface.positions[col * 3 + 1];
    assert.ok(y(0) - y(12) <= .14 + 1e-6, `${model} 甲根弧线过尖`);
  }
  assert.ok(NAIL_PROFILES.OVAL_LONG.aspect > NAIL_PROFILES.OVAL_MEDIUM.aspect);
  assert.ok(NAIL_PROFILES.ALMOND_LONG.aspect > NAIL_PROFILES.ALMOND_MEDIUM.aspect);
  for (const model of ['ALMOND_MEDIUM', 'ALMOND_LONG']) {
    const profile = NAIL_PROFILES[model];
    const mid = halfWidthAt(profile, .65);
    assert.ok(mid > (1 + profile.tipEdgeRatio) / 2, `${model} 肩部直线收窄，容易成为菱形`);
  }
});

test('细长甲的实际网格明显窄长，短方圆的前缘圆角可辨', () => {
  for (const model of ['SQUARE_SLENDER_LONG', 'OVAL_SLENDER_LONG']) {
    const { positions } = nailSurface(NAIL_PROFILES[model]);
    const xs = positions.filter((_, i) => i % 3 === 0);
    const ys = positions.filter((_, i) => i % 3 === 1);
    assert.ok((Math.max(...ys) - Math.min(...ys)) / (Math.max(...xs) - Math.min(...xs)) > 2.5, `${model} 仍像普通中长甲`);
  }
  const { positions } = nailSurface(NAIL_PROFILES.SQUARE_SHORT);
  const tipY = (col) => positions[(32 * 25 + col) * 3 + 1];
  assert.ok(tipY(12) - tipY(0) > .07, '前缘圆角仍过小');
});

test('新增细长款不替换普通长甲，长宽比有明显区别', () => {
  for (const [regular, slender] of [['SQUARE_LONG', 'SQUARE_SLENDER_LONG'], ['OVAL_LONG', 'OVAL_SLENDER_LONG']]) {
    assert.ok(NAIL_PROFILES[regular].aspect < 2, `${regular} 普通长甲被覆盖`);
    assert.ok(NAIL_PROFILES[slender].aspect > NAIL_PROFILES[regular].aspect * 1.5, `${slender} 与普通长甲无明显区别`);
  }
});
