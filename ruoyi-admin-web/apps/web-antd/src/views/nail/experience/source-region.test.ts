import { describe, expect, it } from 'vitest';

import { normalizedPoint, regionBounds, regionError } from './source-region';

describe('人工单甲选区坐标', () => {
  it('放大和页面偏移后仍返回原图归一化坐标，不接收图片外点击', () => {
    expect(
      normalizedPoint(600, 450, {
        left: 100,
        top: 50,
        width: 1000,
        height: 800,
      }),
    ).toEqual([0.5, 0.5]);
    expect(
      normalizedPoint(1100, 850, {
        left: 100,
        top: 50,
        width: 2000,
        height: 1600,
      }),
    ).toEqual([0.5, 0.5]);
    expect(
      normalizedPoint(99, 50, { left: 100, top: 50, width: 1000, height: 800 }),
    ).toBeUndefined();
  });
  it('边界取整与 Worker 一致，按原始选区校验 256px', () => {
    const points: [number, number][] = [
      [0.1001, 0.2],
      [0.4001, 0.2],
      [0.4001, 0.8],
      [0.1001, 0.8],
    ];
    expect(regionBounds(points, 1000, 800)).toEqual({
      left: 100,
      top: 160,
      width: 301,
      height: 480,
    });
    expect(regionError(points, 1000, 800)).toBe('');
    expect(regionError(points, 500, 400)).toContain('至少 256');
  });
  it('拒绝交叉、退化和重复顶点，允许顺时针或逆时针轮廓', () => {
    expect(
      regionError(
        [
          [0.1, 0.1],
          [0.9, 0.9],
          [0.1, 0.9],
          [0.9, 0.1],
        ],
        1000,
        1000,
      ),
    ).toContain('交叉');
    expect(
      regionError(
        [
          [0.1, 0.1],
          [0.5, 0.5],
          [0.9, 0.9],
        ],
        1000,
        1000,
      ),
    ).toContain('没有形成');
    expect(
      regionError(
        [
          [0.1, 0.1],
          [0.1, 0.1],
          [0.9, 0.9],
        ],
        1000,
        1000,
      ),
    ).toContain('重合');
    const outline: [number, number][] = [
      [0.1, 0.1],
      [0.9, 0.1],
      [0.9, 0.9],
      [0.1, 0.9],
    ];
    expect(regionError(outline, 1000, 1000)).toBe('');
    expect(regionError([...outline].reverse(), 1000, 1000)).toBe('');
  });
});
