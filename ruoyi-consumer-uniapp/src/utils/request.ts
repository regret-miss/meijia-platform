// uni.request 统一封装：信封解包、消费者会话头、401 处理、X-Request-Id
import { ApiError, type Envelope } from '@/types/common'

export const TOKEN_KEY = 'consumer_token'
export const PROFILE_KEY = 'consumer_profile'

/**
 * 消费者会话请求头名。后端 ConsumerSessions.TOKEN_HEADER 固定为 `X-Nail-Token`，
 * 且消费者 StpLogic 关闭了 body/cookie 读取，sa-token 不会回退读取 `Authorization`，
 * 所以这里必须使用该名字，否则登录后所有鉴权接口都会 401。
 */
export const AUTH_HEADER = 'X-Nail-Token'

const BASE_URL: string = import.meta.env.VITE_API_BASE || ''

export function apiBaseUrl(): string {
  return BASE_URL
}

/** 将后端返回的相对媒体路径（如 /open/nail/media/xxx.png）解析为完整可访问 URL */
export function resolveMediaUrl(url?: string | null): string {
  if (!url) return ''
  if (/^https?:\/\//i.test(url) || url.startsWith('data:') || url.startsWith('/static/')) {
    return url
  }
  if (url.startsWith('/')) {
    return `${BASE_URL.replace(/\/+$/, '')}${url}`
  }
  return url
}

/** 站点键：H5 默认 h5，微信小程序默认 wechat-mini，可用 VITE_SITE_KEY 覆盖 */
export function getSiteKey(): string {
  const fromEnv = import.meta.env.VITE_SITE_KEY
  if (fromEnv && fromEnv.length > 0) return fromEnv
  // #ifdef MP-WEIXIN
  return 'wechat-mini'
  // #endif
  // #ifndef MP-WEIXIN
  return 'h5'
  // #endif
}

export function genRequestId(): string {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0
    const v = c === 'x' ? r : (r & 0x3) | 0x8
    return v.toString(16)
  })
}

export function getToken(): string {
  const token = uni.getStorageSync(TOKEN_KEY)
  return typeof token === 'string' ? token : ''
}

export function clearLoginState(): void {
  uni.removeStorageSync(TOKEN_KEY)
  uni.removeStorageSync(PROFILE_KEY)
}

let redirectingToLogin = false
function redirectToLogin(): void {
  clearLoginState()
  if (redirectingToLogin) return
  redirectingToLogin = true
  uni.showToast({ title: '登录已过期，请重新登录', icon: 'none' })
  setTimeout(() => {
    redirectingToLogin = false
  }, 1200)
  uni.reLaunch({ url: '/pages/login/index' })
}

function buildHeader(auth: boolean, extra?: Record<string, string>): Record<string, string> {
  const header: Record<string, string> = { 'X-Request-Id': genRequestId() }
  if (extra) Object.assign(header, extra)
  if (auth) {
    const token = getToken()
    if (token) header[AUTH_HEADER] = token
  }
  return header
}

export function showError(message: string): void {
  if (message) uni.showToast({ title: message, icon: 'none' })
}

function parseEnvelope<T>(statusCode: number, rawData: unknown): T {
  const envelope = rawData as Partial<Envelope<T>> | null
  if (statusCode === 401 || (!!envelope && envelope.code === 401)) {
    redirectToLogin()
    throw new ApiError(401, '登录已过期，请重新登录')
  }
  const message = (envelope && (envelope.message || envelope.msg)) || `请求失败（${statusCode}）`
  if (statusCode < 200 || statusCode >= 300) throw new ApiError(statusCode, message)
  if (!envelope || typeof envelope.code !== 'number') throw new ApiError(-1, '响应格式异常')
  if (envelope.code !== 200) throw new ApiError(envelope.code, envelope.message || envelope.msg || '请求失败')
  return envelope.data as T
}

export interface RequestOptions {
  auth?: boolean
  header?: Record<string, string>
  timeout?: number
}

function rawRequest(options: UniApp.RequestOptions): Promise<UniApp.RequestSuccessCallbackResult> {
  return new Promise((resolve, reject) => {
    uni.request({
      ...options,
      success: resolve,
      fail: (failure) => reject(new ApiError(-1, failure && failure.errMsg ? failure.errMsg : '网络异常'))
    })
  })
}

export async function request<T>(
  method: 'GET' | 'POST' | 'PUT' | 'DELETE',
  path: string,
  data?: unknown,
  options: RequestOptions = {}
): Promise<T> {
  const res = await rawRequest({
    url: `${BASE_URL}${path}`,
    method,
    data: data as Record<string, unknown> | undefined,
    header: buildHeader(options.auth !== false, options.header),
    timeout: options.timeout ?? 15000
  })
  return parseEnvelope<T>(res.statusCode, res.data)
}

/** multipart 文件上传，响应仍为统一信封 */
export function uploadFile<T>(
  path: string,
  filePath: string,
  name = 'file',
  formData?: Record<string, string>
): Promise<T> {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: `${BASE_URL}${path}`,
      filePath,
      name,
      header: buildHeader(true),
      formData,
      // 图片上传（最大 5MB）在移动网络下 15s 偏紧，单独放宽超时。
      timeout: 60000,
      success: (res) => {
        try {
          resolve(parseEnvelope<T>(res.statusCode, JSON.parse(res.data)))
        } catch {
          reject(new ApiError(-1, '上传响应解析失败'))
        }
      },
      fail: (failure) => reject(new ApiError(-1, failure && failure.errMsg ? failure.errMsg : '上传失败'))
    })
  })
}

/** 需要鉴权的图片资源：拉取二进制转 base64 data URL 展示 */
export function fetchImageBase64(path: string, mime = 'image/jpeg'): Promise<string> {
  return new Promise((resolve, reject) => {
    uni.request({
      url: `${BASE_URL}${path}`,
      method: 'GET',
      responseType: 'arraybuffer',
      header: buildHeader(true),
      success: (res) => {
        if (res.statusCode !== 200) {
          reject(new ApiError(res.statusCode, '图片加载失败'))
          return
        }
        const base64 = uni.arrayBufferToBase64(res.data as ArrayBuffer)
        resolve(`data:${mime};base64,${base64}`)
      },
      fail: (failure) => reject(new ApiError(-1, failure && failure.errMsg ? failure.errMsg : '图片加载失败'))
    })
  })
}

/** 带鉴权的文件下载（隐私数据导出等），返回本地临时路径 */
export function downloadAuthedFile(path: string): Promise<string> {
  return new Promise((resolve, reject) => {
    uni.downloadFile({
      url: `${BASE_URL}${path}`,
      header: buildHeader(true),
      success: (res) => {
        if (res.statusCode !== 200) {
          reject(new ApiError(res.statusCode, '下载失败'))
          return
        }
        resolve(res.tempFilePath)
      },
      fail: (failure) => reject(new ApiError(-1, failure && failure.errMsg ? failure.errMsg : '下载失败'))
    })
  })
}
