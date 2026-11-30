// LUMI NAIL 微信小程序集中环境配置（支持模拟器 / 真机局域网 / trial / release 自动识别与本地覆盖）

const DEV_LAN_API = 'http://10.150.2.157:6039'

const ENV_API_MAP = {
  develop: 'http://127.0.0.1:6039',
  trial: 'https://api.luminail.example.com',
  release: 'https://api.luminail.example.com'
}

const API_BASE_OVERRIDE_KEY = 'lumi_api_base_override'

function getPlatform() {
  try {
    if (typeof wx !== 'undefined') {
      const info = wx.getDeviceInfo ? wx.getDeviceInfo() : (wx.getSystemInfoSync ? wx.getSystemInfoSync() : null)
      if (info && info.platform) return String(info.platform).toLowerCase()
    }
  } catch (e) {}
  return 'devtools'
}

export function getEnvVersion() {
  try {
    if (typeof wx !== 'undefined' && wx.getAccountInfoSync) {
      const info = wx.getAccountInfoSync()
      const env = info && info.miniProgram && info.miniProgram.envVersion
      if (env && ENV_API_MAP[env]) return env
    }
  } catch (e) {}
  return 'develop'
}

export function getApiBase() {
  const env = getEnvVersion()
  if (env !== 'release') {
    try {
      const override = wx.getStorageSync(API_BASE_OVERRIDE_KEY)
      if (typeof override === 'string' && /^https?:\/\/[^/\s]+/i.test(override.trim())) {
        return override.trim().replace(/\/+$/, '')
      }
    } catch (e) {}
    if (env === 'develop') {
      const platform = getPlatform()
      // 真机（Android/iOS/鸿蒙）访问 127.0.0.1 会指向手机自身，自动切换为同局域网开发机地址
      if (platform && platform !== 'devtools') {
        return DEV_LAN_API
      }
    }
  }
  return ENV_API_MAP[env] || ENV_API_MAP.develop
}

export function isDevEnv() {
  return getEnvVersion() !== 'release'
}

export const APP_CONFIG = {
  tokenKey: 'lumi_nail_token',
  defaultTimeoutMs: 15000,
  aiTimeoutMs: 120000,
  devDemoPhone: '13800138000',
  allowDevFallback() {
    return isDevEnv()
  }
}
