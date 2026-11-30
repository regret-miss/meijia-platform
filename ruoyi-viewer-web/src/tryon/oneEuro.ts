// One Euro 滤波（方案 §2.4 时序平滑 / §4 AR-2 Step 5，起步参数见 anchor.ts 的 ONE_EURO）。
// 自适应低通：慢速时强平滑去抖动、快速时弱平滑防延迟。纯函数式类，Node 可单测。
export interface OneEuroOptions {
  /** 一阶导的低通截止频率 */
  dCutoff?: number;
  /** 采样频率（Hz），用于把时间戳换算成 dt */
  freq?: number;
  /** 速度系数：越大越跟手、抖动越大 */
  beta?: number;
  /** 静止时的截止频率：越小越稳 */
  minCutoff?: number;
}

function smoothingFactor(cutoff: number, deltaSeconds: number): number {
  const tau = 1 / (2 * Math.PI * cutoff);
  return 1 / (1 + tau / deltaSeconds);
}

export class OneEuroFilter {
  private derivative = 0;
  private previous: null | number = null;
  private previousTime: null | number = null;
  private readonly beta: number;
  private readonly dCutoff: number;
  private readonly freq: number;
  private readonly minCutoff: number;

  constructor(options: OneEuroOptions = {}) {
    this.freq = options.freq ?? 30;
    this.minCutoff = options.minCutoff ?? 1;
    this.beta = options.beta ?? 0.007;
    this.dCutoff = options.dCutoff ?? 1;
  }

  /** timestamp 单位秒；不传则用 performance.now()。 */
  filter(value: number, timestamp?: number): number {
    const now = timestamp ?? performance.now() / 1000;
    if (this.previous === null || this.previousTime === null) {
      this.previous = value;
      this.previousTime = now;
      return value;
    }
    const delta = Math.max(now - this.previousTime, 1 / this.freq / 4);
    const rawDerivative = (value - this.previous) / delta;
    const derivativeAlpha = smoothingFactor(this.dCutoff, delta);
    this.derivative += derivativeAlpha * (rawDerivative - this.derivative);

    const cutoff = this.minCutoff + this.beta * Math.abs(this.derivative);
    const alpha = smoothingFactor(cutoff, delta);
    const filtered = this.previous + alpha * (value - this.previous);
    this.previous = filtered;
    this.previousTime = now;
    return filtered;
  }

  reset(): void {
    this.previous = null;
    this.previousTime = null;
    this.derivative = 0;
  }
}

/**
 * 角度专用：先解卷绕（把 ±π 跳变拉直）再过 One Euro，避免绕圈时滤波器被 2π 跳变带偏。
 * 返回的仍是角度（弧度）。
 */
export class OneEuroAngleFilter {
  private previous: null | number = null;
  private readonly smoother: OneEuroFilter;
  private unwrapped = 0;

  constructor(options: OneEuroOptions = {}) {
    this.smoother = new OneEuroFilter(options);
  }

  filter(angle: number, timestamp?: number): number {
    if (this.previous === null) {
      this.previous = angle;
      this.unwrapped = angle;
      return angle;
    }
    let delta = angle - this.previous;
    while (delta > Math.PI) delta -= 2 * Math.PI;
    while (delta < -Math.PI) delta += 2 * Math.PI;
    this.previous = angle;
    this.unwrapped += delta;
    return this.smoother.filter(this.unwrapped, timestamp);
  }

  reset(): void {
    this.previous = null;
    this.unwrapped = 0;
    this.smoother.reset();
  }
}