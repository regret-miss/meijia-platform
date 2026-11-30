import type { HandKeypoints } from './contract';
import { ONE_EURO } from './anchor.ts';
import { DEFAULT_FINGER, fingerPoints } from './fingers.ts';
import { propagateRfPose, type RfAnchor } from './nailAssociation.ts';
import { OneEuroFilter } from './oneEuro.ts';

type Frame = { width: number; height: number };

/** §4 AR-2：只滤甲面相对手指的偏移，当前帧的整手运动不能被绝对位置低通拖后。 */
export class RfPositionSmoother {
  private readonly along = new OneEuroFilter(ONE_EURO);
  private readonly across = new OneEuroFilter(ONE_EURO);
  private referencePalm: number | null = null;
  private frame: Frame | null = null;
  private timestamp: number | null = null;
  private filtered: { along: number; across: number } | null = null;

  position(anchor: RfAnchor, points: HandKeypoints, frame: Frame, timestampMs: number): { x: number; y: number } | null {
    if (!Number.isFinite(timestampMs) || timestampMs < anchor.capturedAt
      || (this.timestamp !== null && timestampMs < this.timestamp) || !propagateRfPose(anchor, points, frame)) {
      this.reset();
      return null;
    }
    if (this.frame && (this.frame.width !== frame.width || this.frame.height !== frame.height)) this.reset();
    const palm = (p: HandKeypoints) => Math.hypot((p.middle_mcp.x-p.wrist.x)*frame.width, (p.middle_mcp.y-p.wrist.y)*frame.height);
    const oldPalm = palm(anchor.points), currentPalm = palm(points);
    this.referencePalm ??= oldPalm;
    this.frame ??= { ...frame };
    const before = fingerPoints(anchor.points, DEFAULT_FINGER), current = fingerPoints(points, DEFAULT_FINGER);
    const basis = (p: typeof before) => {
      const x = (p.tip.x-p.dip.x)*frame.width, y = (p.tip.y-p.dip.y)*frame.height;
      const length = Math.hypot(x, y);
      return { x: x/length, y: y/length };
    };
    const old = basis(before), next = basis(current);
    const ox = (anchor.pose.x-before.tip.x)*frame.width, oy = (anchor.pose.y-before.tip.y)*frame.height;
    // 固定在首次有效物距的像素单位，保持既有beta的像素/秒口径；不滤当前指尖运动。
    const referenceScale = this.referencePalm/oldPalm;
    if (this.timestamp !== timestampMs) {
      this.filtered = {
        along: this.along.filter((ox*old.x+oy*old.y)*referenceScale, timestampMs/1000),
        across: this.across.filter((-ox*old.y+oy*old.x)*referenceScale, timestampMs/1000),
      };
      this.timestamp = timestampMs;
    }
    const local = this.filtered!;
    const scale = currentPalm/this.referencePalm;
    const x = current.tip.x + scale*(next.x*local.along-next.y*local.across)/frame.width;
    const y = current.tip.y + scale*(next.y*local.along+next.x*local.across)/frame.height;
    if (!Number.isFinite(x) || !Number.isFinite(y)) { this.reset(); return null; }
    return { x, y };
  }

  reset(): void {
    this.along.reset();
    this.across.reset();
    this.referencePalm = null;
    this.frame = null;
    this.timestamp = null;
    this.filtered = null;
  }
}
