export type Facing = 'user' | 'environment';

export interface CameraSession {
  video: HTMLVideoElement;
  /** 实际生效的朝向；文件视频源（dev）为 'file'，此时不提供切换。 */
  facing: Facing | 'file';
  stop: () => void;
}

/**
 * 摄像头失败归因的取值。归因是为了给用户"能照做"的下一步，而不是把 DOMException 原文丢给用户看
 * （真机实测：iOS 不给权限时原文只有 "Permission denied"，用户不知道去哪开）。
 */
export type CameraFailureCode =
  | 'INSECURE_CONTEXT'
  | 'UNSUPPORTED'
  | 'PERMISSION_DENIED'
  | 'NO_DEVICE'
  | 'DEVICE_BUSY'
  | 'CONSTRAINTS'
  | 'UNKNOWN';

export interface CameraFailure {
  code: CameraFailureCode;
  message: string;
  advice: string;
}

/** 预检阶段（还没调 getUserMedia）就能确定的失败，带归因码抛出。 */
export class CameraError extends Error {
  readonly code: CameraFailureCode;

  constructor(code: CameraFailureCode, message: string) {
    super(message);
    this.code = code;
  }
}

function nameOf(error: unknown): string {
  if (typeof error === 'object' && error !== null && 'name' in error) {
    return String((error as { name: unknown }).name);
  }
  return '';
}

function detailOf(error: unknown): string {
  if (typeof error === 'object' && error !== null && 'message' in error) {
    return String((error as { message: unknown }).message);
  }
  return String(error);
}

const FAILURES: Record<CameraFailureCode, CameraFailure> = {
  INSECURE_CONTEXT: {
    code: 'INSECURE_CONTEXT',
    message: '摄像头需要 HTTPS（或 localhost）才能打开',
    advice: '当前页是 http，浏览器会直接屏蔽摄像头。请用 https:// 打开；微信里需先把域名配成业务域名。',
  },
  UNSUPPORTED: {
    code: 'UNSUPPORTED',
    message: '当前环境不支持摄像头接口',
    advice: '请升级到较新的 Safari / Chrome 内核；微信内置浏览器需 8.0 以上。',
  },
  PERMISSION_DENIED: {
    code: 'PERMISSION_DENIED',
    message: '摄像头权限被拒绝',
    advice: '点地址栏左侧的相机/锁形图标把摄像头改为"允许"再点重试；iOS 还需在 设置 → Safari → 相机 里允许，安卓在 设置 → 应用 → 权限 里允许。',
  },
  NO_DEVICE: {
    code: 'NO_DEVICE',
    message: '没有找到可用的摄像头',
    advice: '确认设备有摄像头（模拟器与部分桌面浏览器没有），或换一台设备。',
  },
  DEVICE_BUSY: {
    code: 'DEVICE_BUSY',
    message: '摄像头被其它应用占用',
    advice: '关掉正在用摄像头的应用（相机、视频会议）后点重试。',
  },
  CONSTRAINTS: {
    code: 'CONSTRAINTS',
    message: '设备不支持请求的取景参数',
    advice: '点重试会按设备实际能力重开；仍失败就换一台设备/浏览器。',
  },
  UNKNOWN: { code: 'UNKNOWN', message: '摄像头打开失败', advice: '可点重试，或换一台设备/浏览器' },
};

/**
 * 把任意异常翻译成"归因 + 用户可执行的建议"。
 * 纯函数：不读 window/navigator，方便单测与在闸门页复用同一套文案。
 */
export function cameraFailure(error: unknown): CameraFailure {
  if (error instanceof CameraError) {
    const known = FAILURES[error.code];
    if (known) return known;
  }
  // DOMException 的 name 是稳定契约（NotAllowedError 等），message 才是各浏览器自由发挥的部分
  switch (nameOf(error)) {
    case 'NotAllowedError':
    case 'SecurityError':
      return FAILURES.PERMISSION_DENIED;
    // NotSupportedError 在"内核支持接口但没有可用设备/被策略裁掉"时抛出（无头 Chromium 实测就是它，
    // 真机上的旧 WebView 也可能），与"注入的 API 缺失"是同一类：环境不支持
    case 'NotSupportedError':
      return FAILURES.UNSUPPORTED;
    case 'NotFoundError':
      return FAILURES.NO_DEVICE;
    case 'OverconstrainedError':
      return FAILURES.CONSTRAINTS;
    case 'NotReadableError':
    case 'AbortError':
      return FAILURES.DEVICE_BUSY;
    default:
      return {
        code: 'UNKNOWN',
        message: '摄像头打开失败',
        advice: `${detailOf(error)}；可点重试，或换一台设备/浏览器`,
      };
  }
}

/** 非安全上下文拿不到 getUserMedia：http 站点在真机上只会得到一个 undefined。 */
export function insecureContext(): boolean {
  if (typeof window === 'undefined') return false;
  if (window.isSecureContext) return false;
  const host = window.location?.hostname ?? '';
  return host !== 'localhost' && host !== '127.0.0.1' && host !== '[::1]';
}

/**
 * 打开摄像头。竖屏理想分辨率 720×1280。
 * 方案 §11.7 H1：微信 web-view 内 getUserMedia 的真机可用性由 S0 闸门验证，这里只做失败兜底。
 *
 * 传 `source`（视频 URL）时改用文件视频源：dev/对拍用——没有摄像头也能把整条实时循环跑起来，
 * 验证"分割降频/时间复用"这类只与帧率有关的改动。元素仍是 `<video>`，下游（追踪、分割）无感。
 *
 * `options.facing` 选前后摄（默认前置，与 AR 试戴"照镜子"的手感一致）。
 */
export async function startCamera(
  source?: string,
  options: { facing?: Facing } = {},
): Promise<CameraSession> {
  if (source) {
    const file = document.createElement('video');
    file.autoplay = true;
    file.muted = true;
    file.playsInline = true;
    file.loop = true;
    file.src = source;
    await file.play();
    if (file.videoWidth === 0) {
      await new Promise<void>((resolve) => {
        file.addEventListener('loadedmetadata', () => resolve(), { once: true });
      });
    }
    return {
      facing: 'file',
      stop: () => {
        file.pause();
        file.removeAttribute('src');
        file.load();
      },
      video: file,
    };
  }
  // 先把"注定失败"的两种环境判出来：这样用户看到的是"要 HTTPS"而不是裸的 API 报错
  if (insecureContext()) {
    throw new CameraError('INSECURE_CONTEXT', '摄像头需要 HTTPS（或 localhost）才能打开');
  }
  if (!navigator.mediaDevices?.getUserMedia) {
    throw new CameraError('UNSUPPORTED', '当前环境不支持摄像头接口');
  }
  const facing = options.facing ?? 'user';
  const stream = await navigator.mediaDevices.getUserMedia({
    audio: false,
    video: {
      facingMode: facing,
      height: { ideal: 1280 },
      width: { ideal: 720 },
    },
  });
  const video = document.createElement('video');
  video.autoplay = true;
  video.muted = true;
  video.playsInline = true;
  video.srcObject = stream;
  try {
    await video.play();
    if (video.videoWidth === 0) {
      await new Promise<void>((resolve) => {
        video.addEventListener('loadedmetadata', () => resolve(), { once: true });
      });
    }
  } catch (error) {
    for (const track of stream.getTracks()) track.stop();
    video.srcObject = null;
    throw error;
  }
  return {
    facing,
    stop: () => {
      for (const track of stream.getTracks()) track.stop();
      video.srcObject = null;
    },
    video,
  };
}
