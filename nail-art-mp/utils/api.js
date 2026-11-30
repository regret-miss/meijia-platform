// LUMI NAIL 微信小程序真实后端对接层（统一配置、分级错误、401自动续签、全链路追踪）
import { APP_CONFIG, getApiBase } from './config.js'

const FALLBACK_IMAGES = [
  '/static/images/nail-1.jpg',
  '/static/images/nail-2.jpg',
  '/static/images/nail-3.jpg',
  '/static/images/nail-4.jpg',
  '/static/images/nail-5.jpg',
  '/static/images/nail-6.jpg'
]

const LOCAL_AVATARS = [
  '/static/images/avatar-1.jpg',
  '/static/images/avatar-2.jpg',
  '/static/images/avatar-3.jpg',
  '/static/images/avatar-4.jpg'
]

export class ApiError extends Error {
  constructor(message, { code = 'API_ERROR', statusCode = 0, requestId = '', isNetwork = false } = {}) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.statusCode = statusCode
    this.requestId = requestId
    this.isNetwork = isNetwork
  }
}

export function getFriendlyErrorMessage(err, fallback = '服务暂时繁忙，请稍后重试') {
  if (!err) return fallback
  if (err instanceof ApiError) {
    if (err.isNetwork) return '网络连接异常，请检查网络或本地服务状态'
    if (err.statusCode === 401 || err.code === 401) return '登录态已失效，请重新进入页面'
    if (err.statusCode === 403) return '暂无权限执行此操作'
    if (err.statusCode === 404) return '请求的内容不存在或已下架'
    if (err.statusCode === 429) return '操作过于频繁，请稍后再试'
    if (err.statusCode >= 500) return '服务暂时不可用，请稍后重试'
    return err.message || fallback
  }
  const msg = String(err.message || err.errMsg || '')
  if (/timeout/i.test(msg)) return '请求超时，请检查网络后重试'
  if (/fail|network|ERR_CONNECTION/i.test(msg)) return '网络连接异常，请稍后重试'
  return msg || fallback
}

function hashStr(str) {
  let h = 0
  for (let i = 0; i < str.length; i += 1) {
    h = ((h << 5) - h + str.charCodeAt(i)) | 0
  }
  return Math.abs(h)
}

function genReqId() {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0
    const v = c === 'x' ? r : (r & 0x3) | 0x8
    return v.toString(16)
  })
}

const AUTH_META_KEY = 'lumi_wechat_auth_meta'

export function getToken() {
  try {
    return wx.getStorageSync(APP_CONFIG.tokenKey) || ''
  } catch (e) {
    return ''
  }
}

export function setToken(token) {
  try {
    wx.setStorageSync(APP_CONFIG.tokenKey, token || '')
  } catch (e) {}
}

export function getAuthMeta() {
  try {
    const raw = wx.getStorageSync(AUTH_META_KEY)
    return raw && typeof raw === 'object' ? raw : null
  } catch (e) {
    return null
  }
}

export function setAuthMeta(meta) {
  try {
    if (!meta) {
      wx.removeStorageSync(AUTH_META_KEY)
    } else {
      wx.setStorageSync(AUTH_META_KEY, meta)
    }
  } catch (e) {}
}

export function isWechatAuthorized() {
  const meta = getAuthMeta()
  return Boolean(getToken() && meta && meta.wechatAuthorized)
}

export function clearAuthSession() {
  setToken('')
  setAuthMeta(null)
}

export function getClientDeviceInfo() {
  try {
    const dev = wx.getDeviceInfo ? wx.getDeviceInfo() : wx.getSystemInfoSync()
    const model = (dev && (dev.model || dev.brand)) || ''
    const sys = (dev && dev.system) || ''
    const merged = [model, sys].filter(Boolean).join(' · ')
    return merged.slice(0, 120)
  } catch (e) {
    return ''
  }
}

export function request(
  method,
  path,
  data,
  { auth = true, retryOn401 = true, timeout = APP_CONFIG.defaultTimeoutMs } = {}
) {
  const apiBase = getApiBase()
  const requestId = genReqId()
  return new Promise((resolve, reject) => {
    const header = {
      'Content-Type': 'application/json',
      'X-Request-Id': requestId
    }
    const token = getToken()
    if (auth && token) {
      header['X-Nail-Token'] = token
    }
    wx.request({
      url: apiBase + path,
      method,
      data,
      header,
      timeout,
      success: (res) => {
        const body = res.data && typeof res.data === 'object' ? res.data : {}
        const statusCode = Number(res.statusCode || 0)
        const bizCode = body.code
        if ((statusCode === 401 || bizCode === 401) && retryOn401 && auth) {
          setToken('')
          ensureLogin(true)
            .then(() => request(method, path, data, { auth, retryOn401: false, timeout }))
            .then(resolve)
            .catch(reject)
          return
        }
        if (statusCode >= 200 && statusCode < 300 && bizCode === 200) {
          resolve(body.data)
        } else {
          reject(
            new ApiError(
              body.msg || body.message || `请求失败 (${statusCode || 'ERR'})`,
              {
                code: (body.data && body.data.errorCode) || bizCode || 'HTTP_ERROR',
                statusCode,
                requestId: body.requestId || requestId
              }
            )
          )
        }
      },
      fail: (err) => {
        const errMsg = (err && err.errMsg) || '网络异常'
        reject(
          new ApiError(/timeout/i.test(errMsg) ? '请求超时，请稍后重试' : '网络连接失败', {
            code: /timeout/i.test(errMsg) ? 'TIMEOUT' : 'NETWORK_ERROR',
            statusCode: 0,
            requestId,
            isNetwork: true
          })
        )
      }
    })
  })
}

let loginPromise = null

/**
 * 自动建立消费者会话：
 * 1. 已有 token 直接复用；
 * 2. 优先走微信 wx.login -> /open/nail/auth/wechat-mini/login；
 * 3. 非正式版环境（develop/trial）若尚未配置 AppSecret，自动降级为 dev 短信回显登录。
 */
export function ensureLogin(force = false) {
  if (!force && getToken()) return Promise.resolve(getToken())
  if (loginPromise) return loginPromise

  loginPromise = new Promise((resolve, reject) => {
    const devFallback = (originErr) => {
      if (!APP_CONFIG.allowDevFallback()) {
        reject(originErr || new ApiError('请重新授权微信登录', { code: 'AUTH_REQUIRED', statusCode: 401 }))
        return
      }
      request(
        'POST',
        '/open/nail/auth/sms/send',
        { siteKey: 'h5', phone: APP_CONFIG.devDemoPhone },
        { auth: false }
      )
        .then((smsRes) => {
          const code = smsRes && smsRes.devCode
          if (!code) throw new ApiError('请先配置小程序 AppSecret 或短信通道', { code: 'DEV_SMS_UNAVAILABLE', statusCode: 401 })
          return request(
            'POST',
            '/open/nail/auth/sms/login',
            { siteKey: 'h5', phone: APP_CONFIG.devDemoPhone, code },
            { auth: false }
          )
        })
        .then((loginRes) => {
          setToken(loginRes.token)
          resolve(loginRes.token)
        })
        .catch(reject)
    }

    wx.login({
      success: (res) => {
        if (res && res.code) {
          request('POST', '/open/nail/auth/wechat-mini/login', { siteKey: 'wechat-mini', code: res.code }, { auth: false })
            .then((loginRes) => {
              setToken(loginRes.token)
              resolve(loginRes.token)
            })
            .catch((err) => devFallback(err))
        } else {
          devFallback()
        }
      },
      fail: (err) => devFallback(err)
    })
  }).finally(() => {
    loginPromise = null
  })

  return loginPromise
}

export function resolveMediaUrl(url) {
  if (!url) return ''
  // 拦截不可达的 Unsplash 外网图床，稳定映射到本地静态图片
  if (/images\.unsplash\.com/i.test(url)) {
    const idx = hashStr(url)
    if (/[?&]w=(1\d\d|2\d\d)\b/.test(url) || /1534528741775|1507003211169|1494790108377|1517841905240|1539571696357|1524504388940|1544005313|1500648767791/.test(url)) {
      return LOCAL_AVATARS[idx % LOCAL_AVATARS.length]
    }
    return FALLBACK_IMAGES[idx % FALLBACK_IMAGES.length]
  }
  if (/^https?:\/\//i.test(url)) return url
  if (url.startsWith('/static/')) return url
  if (url.startsWith('/')) return getApiBase() + url
  return url
}

// ===== 商品目录映射（基于数据库 productType + 名称/描述智能归类） =====
function inferProductCategory(p, idx = 0) {
  const rawType = String(p.productType || '').toLowerCase()
  const text = `${p.name || ''} ${p.description || ''}`.toLowerCase()
  const known = {
    'cat-eye': { key: 'cat-eye', label: '晶石猫眼' },
    'aurora': { key: 'aurora', label: '冰透极光' },
    'wedding': { key: 'wedding', label: '轻奢婚甲' },
    'french': { key: 'french', label: '法式腮红' },
    'y2k': { key: 'y2k', label: '千禧辣妹' }
  }
  if (known[rawType]) return known[rawType]
  if (/猫眼|晶石|玻璃珠|青提|抹茶/.test(text)) return known['cat-eye']
  if (/极光|冰透|海盐|月光|果冻/.test(text)) return known['aurora']
  if (/婚甲|山茶|蕾丝|湘绣|非遗|缠枝|刺绣/.test(text)) return known['wedding']
  if (/苗银|银|辣妹|y2k|蝴蝶|星轨|金属|液态/.test(text)) return known['y2k']
  if (/法式|腮红|琥珀|玳瑁|金箔|复古/.test(text)) return known['french']
  const list = Object.values(known)
  return list[idx % list.length]
}

export function mapBackendProduct(p, idx = 0) {
  const priceYuan = Math.round(((p.minPriceCent || 12800) / 100) * 100) / 100
  const cat = inferProductCategory(p, idx)
  const cover = resolveMediaUrl(p.coverUrl) || FALLBACK_IMAGES[idx % FALLBACK_IMAGES.length]
  return {
    id: String(p.productId),
    productId: String(p.productId),
    name: p.name,
    productType: p.productType || '',
    subtitle: p.description || '纯手工高定穿戴甲 · 赠果冻胶工具包',
    price: priceYuan,
    priceCent: p.minPriceCent || 12800,
    originalPrice: Math.round(priceYuan * 1.35),
    sales: `${(p.skuCount || 1) * 320}+ 人已入手`,
    rating: 4.9,
    category: cat.key,
    categoryLabel: cat.label,
    tag: idx === 0 ? '非遗高定' : '新品推荐',
    showSeasonTag: idx < 2,
    unitLabel: '10片盒装',
    shape: idx % 2 === 0 ? '杏仁甲' : '短方圆',
    lengthLabel: idx % 2 === 0 ? '中长款 (16mm)' : '日常短款 (13mm)',
    duration: '可反复佩戴 · 赠果冻胶工具包',
    swatchColors: ['#A9E38B', '#E5F7DC', '#57B832'],
    image: cover,
    wantCount: 680 + idx * 120,
    commentCount: 32 + idx * 9,
    skuCount: p.skuCount || 1
  }
}

function uploadFileWithRetry(filePath, retryOn401 = true) {
  const apiBase = getApiBase()
  const requestId = genReqId()
  return new Promise((resolve, reject) => {
    wx.uploadFile({
      url: apiBase + '/open/nail/media/upload',
      filePath,
      name: 'file',
      header: {
        'X-Request-Id': requestId,
        'X-Nail-Token': getToken()
      },
      success: (res) => {
        try {
          const body = typeof res.data === 'string' ? JSON.parse(res.data) : (res.data || {})
          const statusCode = Number(res.statusCode || 0)
          if ((statusCode === 401 || body.code === 401) && retryOn401) {
            setToken('')
            ensureLogin(true)
              .then(() => uploadFileWithRetry(filePath, false))
              .then(resolve)
              .catch(reject)
            return
          }
          if (statusCode >= 200 && statusCode < 300 && body.code === 200 && body.data) {
            resolve(resolveMediaUrl(body.data.url))
          } else {
            reject(
              new ApiError(body.msg || body.message || '图片上传失败', {
                code: body.code || 'UPLOAD_ERROR',
                statusCode,
                requestId
              })
            )
          }
        } catch (e) {
          reject(new ApiError('上传响应解析失败', { code: 'PARSE_ERROR', requestId }))
        }
      },
      fail: (err) => {
        reject(
          new ApiError((err && err.errMsg) || '图片上传网络失败', {
            code: 'UPLOAD_NETWORK_ERROR',
            requestId,
            isNetwork: true
          })
        )
      }
    })
  })
}

export const nailApi = {
  // 商品（支持未登录直连读取数据库真实商品）
  async listProducts() {
    const page = await request('GET', '/open/nail/products?afterId=0', undefined, { auth: false })
    return ((page && page.items) || []).map((p, i) => mapBackendProduct(p, i))
  },
  async getProductDetail(productId) {
    return request('GET', `/open/nail/products/${encodeURIComponent(productId)}`, undefined, { auth: false })
  },

  // 购物车
  async getCart() {
    await ensureLogin()
    return request('GET', '/open/nail/cart')
  },
  async addCartItem(productId, skuId, qty = 1, imageUrl = '') {
    await ensureLogin()
    return request('POST', '/open/nail/cart/items', {
      productId: String(productId),
      skuId: skuId ? String(skuId) : undefined,
      qty,
      imageUrl
    })
  },
  async updateCartItem(id, qty, checked) {
    await ensureLogin()
    return request('PUT', `/open/nail/cart/items/${encodeURIComponent(id)}`, { qty, checked })
  },
  async checkAllCart(checked) {
    await ensureLogin()
    return request('PUT', '/open/nail/cart/check-all', { checked })
  },
  async removeCartItem(id) {
    await ensureLogin()
    return request('DELETE', `/open/nail/cart/items/${encodeURIComponent(id)}`)
  },
  async clearCart() {
    await ensureLogin()
    return request('DELETE', '/open/nail/cart')
  },
  async checkoutCart(payload = {}) {
    await ensureLogin()
    return request('POST', '/open/nail/cart/checkout', payload)
  },

  // 售后凭证图片上传（返回 { fileKey, mediaType, sizeBytes, sha256 }）
  async uploadAfterSaleEvidence(filePath) {
    await ensureLogin()
    const apiBase = getApiBase()
    const requestId = genReqId()
    return new Promise((resolve, reject) => {
      wx.uploadFile({
        url: apiBase + '/open/nail/aftersales/evidence-files',
        filePath,
        name: 'file',
        header: {
          'X-Request-Id': requestId,
          'X-Nail-Token': getToken()
        },
        success: (res) => {
          try {
            const body = typeof res.data === 'string' ? JSON.parse(res.data) : (res.data || {})
            if (res.statusCode >= 200 && res.statusCode < 300 && body.code === 200 && body.data) {
              resolve(body.data)
            } else {
              reject(new ApiError(body.msg || body.message || '售后凭证上传失败', { statusCode: res.statusCode, requestId }))
            }
          } catch (e) {
            reject(new ApiError('售后凭证响应解析失败', { requestId }))
          }
        },
        fail: (err) => reject(new ApiError((err && err.errMsg) || '售后凭证上传网络失败', { requestId, isNetwork: true }))
      })
    })
  },

  // 真实图片上传（支持 401 自动续签重试，返回持久化 URL）
  async uploadImage(filePath) {
    await ensureLogin()
    return uploadFileWithRetry(filePath, true)
  },

  // 收藏
  async listFavorites() {
    await ensureLogin()
    return request('GET', '/open/nail/favorites?targetType=PRODUCT')
  },
  async checkFavorite(targetId) {
    await ensureLogin()
    return request('GET', `/open/nail/favorites/check?targetType=PRODUCT&targetId=${encodeURIComponent(targetId)}`)
  },
  async toggleFavorite(payload) {
    await ensureLogin()
    return request('POST', '/open/nail/favorites/toggle', {
      targetType: 'PRODUCT',
      ...payload,
      targetId: String(payload.targetId)
    })
  },

  // 试戴与浏览历史
  async listHistory(historyType = '') {
    await ensureLogin()
    const q = historyType ? `?historyType=${encodeURIComponent(historyType)}` : ''
    return request('GET', `/open/nail/history${q}`)
  },
  async recordHistory(payload) {
    await ensureLogin()
    return request('POST', '/open/nail/history', {
      historyType: 'VIEW',
      ...payload,
      productId: String(payload.productId)
    })
  },
  async clearHistory() {
    await ensureLogin()
    return request('DELETE', '/open/nail/history')
  },

  // 美甲墙社区
  async listPosts(category = 'all', limit = 30) {
    return request(
      'GET',
      `/open/nail/community/posts?category=${encodeURIComponent(category)}&limit=${Number(limit) || 30}`,
      undefined,
      { auth: true }
    )
  },
  async getPostDetail(postId) {
    return request('GET', `/open/nail/community/posts/${encodeURIComponent(postId)}`, undefined, { auth: true })
  },
  async createPost(payload) {
    await ensureLogin()
    return request('POST', '/open/nail/community/posts', payload)
  },
  async reactPost(postId, reactionType) {
    await ensureLogin()
    return request('POST', `/open/nail/community/posts/${encodeURIComponent(postId)}/react`, { reactionType })
  },
  async toggleFollowPostAuthor(postId) {
    await ensureLogin()
    return request('POST', `/open/nail/community/posts/${encodeURIComponent(postId)}/follow`)
  },
  async addComment(postId, payload) {
    await ensureLogin()
    return request('POST', `/open/nail/community/posts/${encodeURIComponent(postId)}/comments`, payload)
  },
  async likeComment(commentId) {
    await ensureLogin()
    return request('POST', `/open/nail/community/comments/${encodeURIComponent(commentId)}/like`)
  },
  async listHotTopics() {
    return request('GET', '/open/nail/community/topics', undefined, { auth: false })
  },

  // 微信一键授权登录、授权状态查询、手机号绑定与退出登录
  async authorizeWechat(payload = {}) {
    const res = await request(
      'POST',
      '/open/nail/auth/wechat-mini/authorize',
      {
        siteKey: 'wechat-mini',
        code: payload.code,
        nickname: payload.nickname || '',
        avatarUrl: payload.avatarUrl || '',
        phoneCode: payload.phoneCode || '',
        agreedTerms: Boolean(payload.agreedTerms),
        termsVersion: payload.termsVersion || 'v1.0',
        deviceInfo: payload.deviceInfo || getClientDeviceInfo()
      },
      { auth: false, retryOn401: false }
    )
    if (res && res.token) {
      setToken(res.token)
      setAuthMeta({
        consumerId: res.consumerId,
        wechatAuthorized: Boolean(res.wechatAuthorized),
        authStatus: res.authStatus || 'WECHAT_AUTHORIZED',
        authChannel: res.authChannel || 'WECHAT_MINI',
        openidMasked: res.openidMasked || '',
        authorizedAt: res.authorizedAt || '',
        lastLoginAt: res.lastLoginAt || '',
        loginCount: Number(res.loginCount || 1),
        agreedTermsVersion: res.agreedTermsVersion || 'v1.0'
      })
    }
    return res
  },
  async getAuthStatus() {
    await ensureLogin()
    const status = await request('GET', '/open/nail/auth/status')
    if (status) {
      setAuthMeta({
        consumerId: status.consumerId,
        wechatAuthorized: Boolean(status.wechatAuthorized),
        authStatus: status.authStatus || 'GUEST',
        authChannel: status.authChannel || '',
        openidMasked: status.openidMasked || '',
        authorizedAt: status.authorizedAt || '',
        lastLoginAt: status.lastLoginAt || '',
        loginCount: Number(status.loginCount || 0),
        agreedTermsVersion: status.agreedTermsVersion || ''
      })
    }
    return status
  },
  async bindWechatPhone(phoneCode) {
    await ensureLogin()
    return request('POST', '/open/nail/auth/wechat-mini/phone', { phoneCode })
  },
  async logout() {
    try {
      if (getToken()) {
        await request('POST', '/open/nail/auth/logout', {}, { auth: true, retryOn401: false })
      }
    } catch (e) {}
    clearAuthSession()
  },

  // 个人资料与收件地址簿
  async getProfile() {
    await ensureLogin()
    return request('GET', '/open/nail/me/profile')
  },
  async updateProfile(payload) {
    await ensureLogin()
    return request('PUT', '/open/nail/me/profile', payload)
  },
  async listAddresses() {
    await ensureLogin()
    return request('GET', '/open/nail/addresses')
  },
  async getAddressDetail(id) {
    await ensureLogin()
    return request('GET', `/open/nail/addresses/${encodeURIComponent(id)}`)
  },
  async createAddress(details, isDefault = false) {
    await ensureLogin()
    return request('POST', '/open/nail/addresses', { details, isDefault: !!isDefault })
  },
  async updateAddress(id, details, isDefault, version) {
    await ensureLogin()
    return request('PUT', `/open/nail/addresses/${encodeURIComponent(id)}`, {
      details,
      isDefault: !!isDefault,
      version: Number(version || 0)
    })
  },
  async deleteAddress(id, version) {
    await ensureLogin()
    return request('DELETE', `/open/nail/addresses/${encodeURIComponent(id)}?version=${Number(version || 0)}`)
  },

  // 订单 & 售后 & 通知 & AI 作品 & 装修 Banner
  async listOrders() {
    await ensureLogin()
    return request('GET', '/open/nail/orders?limit=20')
  },
  async getOrderDetail(orderId) {
    await ensureLogin()
    return request('GET', `/open/nail/orders/${encodeURIComponent(orderId)}`)
  },
  async getOrderShipment(orderId) {
    await ensureLogin()
    return request('GET', `/open/nail/orders/${encodeURIComponent(orderId)}/shipment`)
  },
  async getOrderProduction(orderId) {
    await ensureLogin()
    return request('GET', `/open/nail/orders/${encodeURIComponent(orderId)}/production`)
  },
  async getOrderTimeline(orderId) {
    await ensureLogin()
    return request('GET', `/open/nail/orders/${encodeURIComponent(orderId)}/timeline`)
  },
  async cancelOrder(orderId, reason = '买家主动取消') {
    await ensureLogin()
    return request('POST', `/open/nail/orders/${encodeURIComponent(orderId)}/cancel`, { reason })
  },
  async confirmReceiveOrder(orderId) {
    await ensureLogin()
    return request('POST', `/open/nail/orders/${encodeURIComponent(orderId)}/confirm-receive`)
  },
  async mockPayOrder(orderId) {
    await ensureLogin()
    await request('POST', `/open/nail/payments/orders/${encodeURIComponent(orderId)}/cashier`)
    return request('POST', `/open/nail/payments/orders/${encodeURIComponent(orderId)}/mock-success`)
  },
  async applyAfterSale(payload) {
    await ensureLogin()
    return request('POST', '/open/nail/aftersales', payload)
  },
  async addAfterSaleEvidence(afterSaleId, fileKey, mediaType) {
    await ensureLogin()
    return request('POST', `/open/nail/aftersales/${encodeURIComponent(afterSaleId)}/evidence`, { fileKey, mediaType })
  },
  async getAfterSaleDetail(afterSaleId) {
    await ensureLogin()
    return request('GET', `/open/nail/aftersales/${encodeURIComponent(afterSaleId)}`)
  },
  async listMyAfterSales() {
    await ensureLogin()
    return request('GET', '/open/nail/aftersales?limit=20')
  },
  async listNotifications() {
    await ensureLogin()
    return request('GET', '/open/nail/notifications?limit=30')
  },
  async getUnreadNotificationCount() {
    await ensureLogin()
    return request('GET', '/open/nail/notifications/unread-count')
  },
  async markNotificationsRead(notificationIds) {
    await ensureLogin()
    return request('POST', '/open/nail/notifications/read', { notificationIds })
  },
  async listBanners(slot = 'SHOP_BANNER') {
    const q = slot ? `?slot=${encodeURIComponent(slot)}` : ''
    return request('GET', `/open/nail/banners${q}`, undefined, { auth: false })
  },
  async listAiArtworks() {
    await ensureLogin()
    return request('GET', '/open/nail/ai/artworks')
  },
  async deleteAiArtwork(artworkId) {
    await ensureLogin()
    return request('DELETE', `/open/nail/ai/artworks/${encodeURIComponent(artworkId)}`)
  },
  async getAiQuota() {
    await ensureLogin()
    return request('GET', '/open/nail/ai/quota')
  },
  async generateAiNail(payload) {
    await ensureLogin()
    return request('POST', '/open/nail/ai/generate', payload, {
      auth: true,
      retryOn401: true,
      timeout: APP_CONFIG.aiTimeoutMs
    })
  },
  async listDesignSessions() {
    await ensureLogin()
    return request('GET', '/open/nail/design-sessions?limit=20')
  },

  // 美甲报告实时聚合数据（严格由数据库行为驱动，按 日/周/月/年 动态变化）
  async getReportSummary(period = 'month') {
    await ensureLogin()
    return request('GET', `/open/nail/report/summary?period=${encodeURIComponent(period)}`)
  },

  // 美甲报告真实分享快照（后端持久化，好友打开免登可见）
  async createReportShare(period, snapshot) {
    await ensureLogin()
    return request('POST', '/open/nail/report/share', { period, snapshot })
  },
  async getReportShare(shareCode) {
    return request('GET', `/open/nail/report/share/${encodeURIComponent(shareCode)}`, undefined, { auth: false })
  },

  // 24 小时 AI 私人礼宾 & 人工客服协同（对应 ConsumerReceptionController）
  async getSupportSession() {
    await ensureLogin()
    return request('GET', '/open/nail/support/session')
  },
  async pollSupportMessages(afterMessageId = '0', limit = 50) {
    await ensureLogin()
    const afterStr = /^\d+$/.test(String(afterMessageId || '').trim())
      ? String(afterMessageId).trim()
      : '0'
    return request(
      'GET',
      `/open/nail/support/messages?afterMessageId=${encodeURIComponent(afterStr)}&limit=${encodeURIComponent(Number(limit || 50))}`
    )
  },
  async sendSupportMessage(content, orderId, clientMessageId) {
    await ensureLogin()
    const payload = {
      clientMessageId: clientMessageId || genReqId(),
      content: String(content || '').trim()
    }
    if (orderId && /^\d+$/.test(String(orderId).trim())) {
      // 保持字符串透传 19 位雪花订单 ID，避免 JS Number 浮点精度截断
      payload.orderId = String(orderId).trim()
    }
    return request('POST', '/open/nail/support/messages', payload, {
      auth: true,
      retryOn401: true,
      timeout: 35000
    })
  },
  async requestSupportHandoff(reason = '消费者在小程序礼宾页主动申请人工服务') {
    await ensureLogin()
    return request('POST', '/open/nail/support/handoff', { reason })
  },
  async resumeSupportAi() {
    await ensureLogin()
    return request('POST', '/open/nail/support/resume-ai')
  },
  async submitSupportFeedback(messageId, helpful, note = '') {
    await ensureLogin()
    return request('POST', `/open/nail/support/messages/${encodeURIComponent(messageId)}/feedback`, {
      helpful: Boolean(helpful),
      note: String(note || '')
    })
  }
}
