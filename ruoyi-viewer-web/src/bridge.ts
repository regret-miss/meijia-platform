import { onMounted, ref } from 'vue';

/**
 * 小程序 web-view 桥（方案 §11.7 B/E）。一份代码同时服务浏览器直达与小程序 web-view：
 * 微信内走 WeChat JSSDK（`wx.miniProgram.*`），uni-app 宿主（App/uni H5）走 `uni.webView.*`，
 * 浏览器直达时两个都不在，页面按"没有桥"降级（不弹错、不给死链）。
 *
 * 主通道是带参跳原生页（navigateTo），postMessage 只做辅助埋点——它在
 * 后退/销毁/分享时才送达，不能承载业务动作。
 */

/** 微信 web-view 的 UA 带 miniProgram 标记（§11.7 D 的适配开关判据）。 */
export function isWechatUa(userAgent: string): boolean {
  return /miniProgram/i.test(userAgent);
}

export function isWechatWebview(): boolean {
  return isWechatUa(navigator.userAgent) || window.__wxjs_environment === 'miniprogram';
}

/**
 * 原生下单页路径（§11.7 E 的主通道）。壳页传 designVersionId 优先、designId 兜底；
 * 都没有时不带参——原生页会回落到自己的本地草稿与当前档案版本。
 * 注意只能跳非 tabBar 页，`/pages-sub/order/create` 满足。
 */
export function orderPath(search: string): string {
  const params = new URLSearchParams(search);
  const design = params.get('designVersionId') || params.get('designId') || '';
  return design
    ? `/pages-sub/order/create?designVersionId=${encodeURIComponent(design)}`
    : '/pages-sub/order/create';
}

export type BridgeVia = 'wechat' | 'uniapp';

export interface WebviewBridge {
  via: BridgeVia;
  /** 返回是否已派发（JSSDK 是单向调用，失败只走 fail 回调，这里不做重试）。 */
  navigateTo(path: string): boolean;
  navigateBack(): boolean;
  postMessage(data: Record<string, unknown>): boolean;
}

interface MiniProgramHost {
  navigateTo?(options: { url: string }): void;
  navigateBack?(options?: { delta?: number }): void;
  postMessage?(options: { data: Record<string, unknown> }): void;
}

declare global {
  interface Window {
    wx?: { miniProgram?: MiniProgramHost };
    uni?: MiniProgramHost & { webView?: MiniProgramHost };
    __wxjs_environment?: string;
  }
}

/** 官方 JSSDK（HTTPS）。只在微信 web-view 里按需注入，普通浏览器不多下一个脚本。 */
const WECHAT_JSSDK = 'https://res.wx.qq.com/open/js/jweixin-1.6.0.js';
/** 微信内 CDN 不通时不要让首屏一直挂着等它。 */
const JSSDK_TIMEOUT_MS = 5000;

let wechatLoading: Promise<boolean> | undefined;

function loadWechatJssdk(): Promise<boolean> {
  if (window.wx?.miniProgram) return Promise.resolve(true);
  if (wechatLoading) return wechatLoading;
  wechatLoading = new Promise<boolean>((resolve) => {
    const script = document.createElement('script');
    script.src = WECHAT_JSSDK;
    script.async = true;
    const settle = (ready: boolean) => {
      window.clearTimeout(timer);
      resolve(ready);
    };
    const timer = window.setTimeout(() => settle(false), JSSDK_TIMEOUT_MS);
    script.onload = () => settle(!!window.wx?.miniProgram);
    script.onerror = () => settle(false);
    document.head.append(script);
  });
  return wechatLoading;
}

function wechatBridge(host: MiniProgramHost): WebviewBridge {
  return {
    via: 'wechat',
    navigateTo: (path) => {
      if (!host.navigateTo) return false;
      host.navigateTo({ url: path });
      return true;
    },
    navigateBack: () => {
      if (!host.navigateBack) return false;
      host.navigateBack({ delta: 1 });
      return true;
    },
    postMessage: (data) => {
      if (!host.postMessage) return false;
      host.postMessage({ data });
      return true;
    },
  };
}

let cached: WebviewBridge | null | undefined;

/** 解析当前环境的桥；结果缓存（同一个 H5 会话里宿主环境不会变）。 */
export async function getBridge(): Promise<WebviewBridge | null> {
  if (cached !== undefined) return cached;
  if (isWechatWebview() && (await loadWechatJssdk())) {
    const miniProgram = window.wx?.miniProgram;
    if (miniProgram) {
      cached = wechatBridge(miniProgram);
      return cached;
    }
  }
  const host = window.uni?.webView ?? window.uni;
  cached = host ? { ...wechatBridge(host), via: 'uniapp' as const } : null;
  return cached;
}

/** 关键事件埋点（§11.7 E：只报关键节点，送达时机固定在后退/销毁/分享）。 */
export async function track(event: string, data: Record<string, unknown> = {}): Promise<void> {
  const bridge = await getBridge();
  bridge?.postMessage({ event, ...data });
}

/** 页面里统一的桥状态：挂载后解析一次，模板据此决定是否展示"去下单"。 */
export function useWebviewBridge() {
  const bridge = ref<WebviewBridge | null>(null);

  onMounted(async () => {
    bridge.value = await getBridge();
  });

  /** 跳原生下单页；没有桥（浏览器直达）时返回 false，由页面给出提示而不是死链。 */
  async function goOrder(): Promise<boolean> {
    const active = bridge.value ?? (await getBridge());
    bridge.value = active;
    if (!active) return false;
    return active.navigateTo(orderPath(window.location.search));
  }

  return { bridge, goOrder };
}