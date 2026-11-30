/** §2.7：EXIF 校正后整图的归一化轮廓，两端共享同一校验。 */
export type RegionPoint = [number, number];
export interface SourceRegion { confirmed: true; points: RegionPoint[] }

export function regionBounds(
  points: RegionPoint[],
  width: number,
  height: number,
) {
  if (points.length === 0) return undefined;
  const left = Math.floor(Math.min(...points.map(([x]) => x)) * width);
  const top = Math.floor(Math.min(...points.map(([, y]) => y)) * height);
  const right = Math.ceil(Math.max(...points.map(([x]) => x)) * width);
  const bottom = Math.ceil(Math.max(...points.map(([, y]) => y)) * height);
  return { left, top, width: right - left, height: bottom - top };
}

export function regionError(
  points: RegionPoint[],
  width: number,
  height: number,
) {
  if (points.length < 3) return '沿甲面边缘依次点选，至少需要 3 个轮廓点。';
  if (points.length > 128) return '轮廓最多 128 个点，请撤销多余的点。';
  if (
    points.some(
      (p) =>
        p.length !== 2 || p.some((v) => !Number.isFinite(v) || v < 0 || v > 1),
    )
  )
    return '轮廓超出图片，请重新圈选。';
  const cross = (a: RegionPoint, b: RegionPoint, c: RegionPoint) =>
    (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
  const on = (a: RegionPoint, b: RegionPoint, p: RegionPoint) =>
    Math.abs(cross(a, b, p)) < 1e-12 &&
    p[0] >= Math.min(a[0], b[0]) &&
    p[0] <= Math.max(a[0], b[0]) &&
    p[1] >= Math.min(a[1], b[1]) &&
    p[1] <= Math.max(a[1], b[1]);
  let area = 0;
  for (let i = 0; i < points.length; i++) {
    const a = points[i];
    const b = points[(i + 1) % points.length];
    if (!a || !b) return '轮廓数据缺失，请重新圈选。';
    if (Math.hypot(a[0] - b[0], a[1] - b[1]) < 1e-8)
      return '轮廓点重合，请移动或删除重合点。';
    area += a[0] * b[1] - b[0] * a[1];
    for (let j = i + 1; j < points.length; j++) {
      if (j === i + 1 || (i === 0 && j === points.length - 1)) continue;
      const c = points[j];
      const d = points[(j + 1) % points.length];
      if (!c || !d) return '轮廓数据缺失，请重新圈选。';
      if (
        (cross(a, b, c) * cross(a, b, d) < 0 &&
          cross(c, d, a) * cross(c, d, b) < 0) ||
        on(a, b, c) ||
        on(a, b, d) ||
        on(c, d, a) ||
        on(c, d, b)
      )
        return '轮廓线发生交叉，请按甲面边缘顺序重新圈选。';
    }
  }
  if (Math.abs(area) < 1e-8) return '轮廓没有形成甲面，请重新圈选。';
  const bounds = regionBounds(points, width, height);
  if (!bounds) return '请重新圈选。';
  if (bounds.width < 256 || bounds.height < 256)
    return `选区只有 ${bounds.width} × ${bounds.height} 像素。请换用更清晰的原图，宽高均需至少 256 像素。`;
  return '';
}

export function normalizedPoint(
  clientX: number,
  clientY: number,
  rect: { height: number; left: number; top: number; width: number },
): RegionPoint | undefined {
  if (rect.width <= 0 || rect.height <= 0) return undefined;
  const x = (clientX - rect.left) / rect.width;
  const y = (clientY - rect.top) / rect.height;
  if (x < 0 || x > 1 || y < 0 || y > 1) return undefined;
  return [x, y];
}
