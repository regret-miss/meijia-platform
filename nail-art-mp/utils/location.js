// 微信小程序模糊地理位置授权（兼容精准定位兜底）+ 隐私协议前置 + 频控保护 + 全国主要地级市离线逆地理编码
const LOCATION_CACHE_KEY = 'lumi_user_location_v1'
const RECENT_CITIES_KEY = 'lumi_recent_cities_v1'

const LOCATION_TIMEOUT_MS = 10000
const RATE_LIMIT_CACHE_TTL_MS = 5 * 60 * 1000

// 覆盖全国直辖市、省会、计划单列市、湖南全地级市及主要二三线地级市（160+ 城，GCJ-02 坐标系）
export const CHINA_CITIES = [
  // 湖南全境
  { city: '长沙', province: '湖南', initial: 'C', lat: 28.2282, lng: 112.9388 },
  { city: '湘潭', province: '湖南', initial: 'X', lat: 27.8297, lng: 112.9440 },
  { city: '株洲', province: '湖南', initial: 'Z', lat: 27.8274, lng: 113.1338 },
  { city: '衡阳', province: '湖南', initial: 'H', lat: 26.8932, lng: 112.5720 },
  { city: '岳阳', province: '湖南', initial: 'Y', lat: 29.3571, lng: 113.1289 },
  { city: '常德', province: '湖南', initial: 'C', lat: 29.0316, lng: 111.6985 },
  { city: '张家界', province: '湖南', initial: 'Z', lat: 29.1171, lng: 110.4792 },
  { city: '益阳', province: '湖南', initial: 'Y', lat: 28.5539, lng: 112.3552 },
  { city: '郴州', province: '湖南', initial: 'C', lat: 25.7705, lng: 113.0147 },
  { city: '永州', province: '湖南', initial: 'Y', lat: 26.4203, lng: 111.6134 },
  { city: '怀化', province: '湖南', initial: 'H', lat: 27.5697, lng: 110.0016 },
  { city: '娄底', province: '湖南', initial: 'L', lat: 27.7017, lng: 111.9945 },
  { city: '邵阳', province: '湖南', initial: 'S', lat: 27.2389, lng: 111.4677 },
  { city: '湘西', province: '湖南', initial: 'X', lat: 28.3119, lng: 109.7392 },
  // 直辖市
  { city: '北京', province: '北京', initial: 'B', lat: 39.9042, lng: 116.4074 },
  { city: '上海', province: '上海', initial: 'S', lat: 31.2304, lng: 121.4737 },
  { city: '天津', province: '天津', initial: 'T', lat: 39.0842, lng: 117.2009 },
  { city: '重庆', province: '重庆', initial: 'C', lat: 29.5630, lng: 106.5516 },
  // 广东
  { city: '广州', province: '广东', initial: 'G', lat: 23.1291, lng: 113.2644 },
  { city: '深圳', province: '广东', initial: 'S', lat: 22.5431, lng: 114.0579 },
  { city: '东莞', province: '广东', initial: 'D', lat: 23.0207, lng: 113.7518 },
  { city: '佛山', province: '广东', initial: 'F', lat: 23.0215, lng: 113.1214 },
  { city: '珠海', province: '广东', initial: 'Z', lat: 22.2710, lng: 113.5767 },
  { city: '中山', province: '广东', initial: 'Z', lat: 22.5176, lng: 113.3926 },
  { city: '惠州', province: '广东', initial: 'H', lat: 23.1115, lng: 114.4162 },
  { city: '江门', province: '广东', initial: 'J', lat: 22.5787, lng: 113.0816 },
  { city: '汕头', province: '广东', initial: 'S', lat: 23.3541, lng: 116.6820 },
  { city: '湛江', province: '广东', initial: 'Z', lat: 21.2707, lng: 110.3594 },
  { city: '肇庆', province: '广东', initial: 'Z', lat: 23.0472, lng: 112.4651 },
  { city: '清远', province: '广东', initial: 'Q', lat: 23.6820, lng: 113.0560 },
  { city: '韶关', province: '广东', initial: 'S', lat: 24.8104, lng: 113.5975 },
  { city: '茂名', province: '广东', initial: 'M', lat: 21.6630, lng: 110.9254 },
  { city: '梅州', province: '广东', initial: 'M', lat: 24.2886, lng: 116.1225 },
  { city: '潮州', province: '广东', initial: 'C', lat: 23.6570, lng: 116.6226 },
  { city: '揭阳', province: '广东', initial: 'J', lat: 23.5499, lng: 116.3728 },
  // 浙江
  { city: '杭州', province: '浙江', initial: 'H', lat: 30.2741, lng: 120.1551 },
  { city: '宁波', province: '浙江', initial: 'N', lat: 29.8683, lng: 121.5440 },
  { city: '温州', province: '浙江', initial: 'W', lat: 27.9943, lng: 120.6994 },
  { city: '嘉兴', province: '浙江', initial: 'J', lat: 30.7461, lng: 120.7555 },
  { city: '湖州', province: '浙江', initial: 'H', lat: 30.8943, lng: 120.0868 },
  { city: '绍兴', province: '浙江', initial: 'S', lat: 30.0303, lng: 120.5802 },
  { city: '金华', province: '浙江', initial: 'J', lat: 29.0791, lng: 119.6474 },
  { city: '台州', province: '浙江', initial: 'T', lat: 28.6564, lng: 121.4208 },
  { city: '衢州', province: '浙江', initial: 'Q', lat: 28.9359, lng: 118.8744 },
  { city: '丽水', province: '浙江', initial: 'L', lat: 28.4676, lng: 119.9228 },
  { city: '舟山', province: '浙江', initial: 'Z', lat: 29.9855, lng: 122.2072 },
  // 江苏
  { city: '南京', province: '江苏', initial: 'N', lat: 32.0603, lng: 118.7969 },
  { city: '苏州', province: '江苏', initial: 'S', lat: 31.2989, lng: 120.5853 },
  { city: '无锡', province: '江苏', initial: 'W', lat: 31.4912, lng: 120.3119 },
  { city: '常州', province: '江苏', initial: 'C', lat: 31.8112, lng: 119.9741 },
  { city: '南通', province: '江苏', initial: 'N', lat: 31.9802, lng: 120.8943 },
  { city: '徐州', province: '江苏', initial: 'X', lat: 34.2058, lng: 117.2841 },
  { city: '扬州', province: '江苏', initial: 'Y', lat: 32.3942, lng: 119.4129 },
  { city: '镇江', province: '江苏', initial: 'Z', lat: 32.1878, lng: 119.4258 },
  { city: '泰州', province: '江苏', initial: 'T', lat: 32.4558, lng: 119.9231 },
  { city: '盐城', province: '江苏', initial: 'Y', lat: 33.3474, lng: 120.1636 },
  { city: '淮安', province: '江苏', initial: 'H', lat: 33.6104, lng: 119.0153 },
  { city: '连云港', province: '江苏', initial: 'L', lat: 34.5967, lng: 119.2216 },
  { city: '宿迁', province: '江苏', initial: 'S', lat: 33.9632, lng: 118.2752 },
  // 江西
  { city: '南昌', province: '江西', initial: 'N', lat: 28.6829, lng: 115.8582 },
  { city: '赣州', province: '江西', initial: 'G', lat: 25.8318, lng: 114.9350 },
  { city: '九江', province: '江西', initial: 'J', lat: 29.7051, lng: 116.0019 },
  { city: '上饶', province: '江西', initial: 'S', lat: 28.4549, lng: 117.9434 },
  { city: '宜春', province: '江西', initial: 'Y', lat: 27.8156, lng: 114.4168 },
  { city: '吉安', province: '江西', initial: 'J', lat: 27.1130, lng: 114.9929 },
  { city: '景德镇', province: '江西', initial: 'J', lat: 29.2688, lng: 117.1784 },
  { city: '萍乡', province: '江西', initial: 'P', lat: 27.6229, lng: 113.8547 },
  // 湖北
  { city: '武汉', province: '湖北', initial: 'W', lat: 30.5928, lng: 114.3055 },
  { city: '襄阳', province: '湖北', initial: 'X', lat: 32.0090, lng: 112.1224 },
  { city: '宜昌', province: '湖北', initial: 'Y', lat: 30.6919, lng: 111.2865 },
  { city: '荆州', province: '湖北', initial: 'J', lat: 30.3352, lng: 112.2397 },
  { city: '黄冈', province: '湖北', initial: 'H', lat: 30.4539, lng: 114.8723 },
  { city: '十堰', province: '湖北', initial: 'S', lat: 32.6294, lng: 110.7980 },
  { city: '孝感', province: '湖北', initial: 'X', lat: 30.9246, lng: 113.9169 },
  { city: '黄石', province: '湖北', initial: 'H', lat: 30.1997, lng: 115.0385 },
  { city: '荆门', province: '湖北', initial: 'J', lat: 31.0354, lng: 112.1993 },
  { city: '咸宁', province: '湖北', initial: 'X', lat: 29.8414, lng: 114.3225 },
  { city: '恩施', province: '湖北', initial: 'E', lat: 30.2722, lng: 109.4869 },
  // 四川
  { city: '成都', province: '四川', initial: 'C', lat: 30.5728, lng: 104.0668 },
  { city: '绵阳', province: '四川', initial: 'M', lat: 31.4675, lng: 104.6791 },
  { city: '德阳', province: '四川', initial: 'D', lat: 31.1269, lng: 104.3980 },
  { city: '宜宾', province: '四川', initial: 'Y', lat: 28.7518, lng: 104.6434 },
  { city: '南充', province: '四川', initial: 'N', lat: 30.8378, lng: 106.1107 },
  { city: '泸州', province: '四川', initial: 'L', lat: 28.8718, lng: 105.4423 },
  { city: '乐山', province: '四川', initial: 'L', lat: 29.5521, lng: 103.7656 },
  { city: '达州', province: '四川', initial: 'D', lat: 31.2096, lng: 107.4680 },
  // 福建
  { city: '福州', province: '福建', initial: 'F', lat: 26.0745, lng: 119.2965 },
  { city: '厦门', province: '福建', initial: 'X', lat: 24.4798, lng: 118.0894 },
  { city: '泉州', province: '福建', initial: 'Q', lat: 24.8741, lng: 118.6757 },
  { city: '漳州', province: '福建', initial: 'Z', lat: 24.5130, lng: 117.6471 },
  { city: '莆田', province: '福建', initial: 'P', lat: 25.4541, lng: 119.0078 },
  { city: '龙岩', province: '福建', initial: 'L', lat: 25.0751, lng: 117.0177 },
  { city: '宁德', province: '福建', initial: 'N', lat: 26.6657, lng: 119.5479 },
  { city: '三明', province: '福建', initial: 'S', lat: 26.2634, lng: 117.6387 },
  // 安徽
  { city: '合肥', province: '安徽', initial: 'H', lat: 31.8206, lng: 117.2272 },
  { city: '芜湖', province: '安徽', initial: 'W', lat: 31.3529, lng: 118.4329 },
  { city: '蚌埠', province: '安徽', initial: 'B', lat: 32.9163, lng: 117.3897 },
  { city: '阜阳', province: '安徽', initial: 'F', lat: 32.8897, lng: 115.8142 },
  { city: '安庆', province: '安徽', initial: 'A', lat: 30.5429, lng: 117.0635 },
  { city: '马鞍山', province: '安徽', initial: 'M', lat: 31.6705, lng: 118.5067 },
  { city: '黄山', province: '安徽', initial: 'H', lat: 29.7147, lng: 118.3375 },
  // 山东
  { city: '青岛', province: '山东', initial: 'Q', lat: 36.0671, lng: 120.3826 },
  { city: '济南', province: '山东', initial: 'J', lat: 36.6512, lng: 117.1201 },
  { city: '烟台', province: '山东', initial: 'Y', lat: 37.4638, lng: 121.4479 },
  { city: '潍坊', province: '山东', initial: 'W', lat: 36.7069, lng: 119.1618 },
  { city: '临沂', province: '山东', initial: 'L', lat: 35.1047, lng: 118.3564 },
  { city: '淄博', province: '山东', initial: 'Z', lat: 36.8135, lng: 118.0550 },
  { city: '济宁', province: '山东', initial: 'J', lat: 35.4149, lng: 116.5871 },
  { city: '威海', province: '山东', initial: 'W', lat: 37.5131, lng: 122.1204 },
  { city: '泰安', province: '山东', initial: 'T', lat: 36.2003, lng: 117.0876 },
  { city: '德州', province: '山东', initial: 'D', lat: 37.4341, lng: 116.3575 },
  { city: '日照', province: '山东', initial: 'R', lat: 35.4167, lng: 119.5269 },
  // 河南
  { city: '郑州', province: '河南', initial: 'Z', lat: 34.7466, lng: 113.6253 },
  { city: '洛阳', province: '河南', initial: 'L', lat: 34.6197, lng: 112.4540 },
  { city: '开封', province: '河南', initial: 'K', lat: 34.7971, lng: 114.3076 },
  { city: '南阳', province: '河南', initial: 'N', lat: 32.9906, lng: 112.5283 },
  { city: '新乡', province: '河南', initial: 'X', lat: 35.3030, lng: 113.9268 },
  { city: '商丘', province: '河南', initial: 'S', lat: 34.4142, lng: 115.6564 },
  { city: '信阳', province: '河南', initial: 'X', lat: 32.1470, lng: 114.0913 },
  { city: '许昌', province: '河南', initial: 'X', lat: 34.0355, lng: 113.8526 },
  { city: '安阳', province: '河南', initial: 'A', lat: 36.0976, lng: 114.3928 },
  // 河北 & 山西 & 内蒙古
  { city: '石家庄', province: '河北', initial: 'S', lat: 38.0428, lng: 114.5149 },
  { city: '唐山', province: '河北', initial: 'T', lat: 39.6309, lng: 118.1802 },
  { city: '保定', province: '河北', initial: 'B', lat: 38.8740, lng: 115.4646 },
  { city: '廊坊', province: '河北', initial: 'L', lat: 39.5380, lng: 116.6838 },
  { city: '邯郸', province: '河北', initial: 'H', lat: 36.6256, lng: 114.5390 },
  { city: '秦皇岛', province: '河北', initial: 'Q', lat: 39.9354, lng: 119.6005 },
  { city: '沧州', province: '河北', initial: 'C', lat: 38.3045, lng: 116.8388 },
  { city: '太原', province: '山西', initial: 'T', lat: 37.8706, lng: 112.5489 },
  { city: '大同', province: '山西', initial: 'D', lat: 40.0768, lng: 113.3001 },
  { city: '呼和浩特', province: '内蒙古', initial: 'H', lat: 40.8426, lng: 111.7492 },
  { city: '包头', province: '内蒙古', initial: 'B', lat: 40.6574, lng: 109.8404 },
  // 陕西 & 西北
  { city: '西安', province: '陕西', initial: 'X', lat: 34.3416, lng: 108.9398 },
  { city: '咸阳', province: '陕西', initial: 'X', lat: 34.3296, lng: 108.7090 },
  { city: '宝鸡', province: '陕西', initial: 'B', lat: 34.3619, lng: 107.2375 },
  { city: '汉中', province: '陕西', initial: 'H', lat: 33.0675, lng: 107.0233 },
  { city: '兰州', province: '甘肃', initial: 'L', lat: 36.0611, lng: 103.8343 },
  { city: '乌鲁木齐', province: '新疆', initial: 'W', lat: 43.8256, lng: 87.6168 },
  { city: '银川', province: '宁夏', initial: 'Y', lat: 38.4872, lng: 106.2309 },
  { city: '西宁', province: '青海', initial: 'X', lat: 36.6171, lng: 101.7782 },
  { city: '拉萨', province: '西藏', initial: 'L', lat: 29.6525, lng: 91.1721 },
  // 西南 & 华南
  { city: '昆明', province: '云南', initial: 'K', lat: 24.8801, lng: 102.8329 },
  { city: '大理', province: '云南', initial: 'D', lat: 25.6065, lng: 100.2676 },
  { city: '丽江', province: '云南', initial: 'L', lat: 26.8550, lng: 100.2277 },
  { city: '贵阳', province: '贵州', initial: 'G', lat: 26.6470, lng: 106.6302 },
  { city: '遵义', province: '贵州', initial: 'Z', lat: 27.7257, lng: 106.9274 },
  { city: '南宁', province: '广西', initial: 'N', lat: 22.8170, lng: 108.3665 },
  { city: '桂林', province: '广西', initial: 'G', lat: 25.2736, lng: 110.2902 },
  { city: '柳州', province: '广西', initial: 'L', lat: 24.3255, lng: 109.4159 },
  { city: '北海', province: '广西', initial: 'B', lat: 21.4813, lng: 109.1199 },
  { city: '海口', province: '海南', initial: 'H', lat: 20.0440, lng: 110.1999 },
  { city: '三亚', province: '海南', initial: 'S', lat: 18.2528, lng: 109.5120 },
  // 东北
  { city: '沈阳', province: '辽宁', initial: 'S', lat: 41.8057, lng: 123.4315 },
  { city: '大连', province: '辽宁', initial: 'D', lat: 38.9140, lng: 121.6147 },
  { city: '鞍山', province: '辽宁', initial: 'A', lat: 41.1085, lng: 122.9946 },
  { city: '长春', province: '吉林', initial: 'C', lat: 43.8171, lng: 125.3235 },
  { city: '吉林', province: '吉林', initial: 'J', lat: 43.8378, lng: 126.5496 },
  { city: '哈尔滨', province: '黑龙江', initial: 'H', lat: 45.8038, lng: 126.5350 },
  { city: '大庆', province: '黑龙江', initial: 'D', lat: 46.5893, lng: 125.1046 },
  // 港澳台
  { city: '香港', province: '香港', initial: 'X', lat: 22.3193, lng: 114.1694 },
  { city: '澳门', province: '澳门', initial: 'A', lat: 22.1987, lng: 113.5439 },
  { city: '台北', province: '台湾', initial: 'T', lat: 25.0330, lng: 121.5654 }
]

export const HOT_CITIES = [
  '长沙', '湘潭', '株洲', '北京', '上海', '广州',
  '深圳', '杭州', '成都', '武汉', '南京', '重庆'
]

export function getGroupedCities() {
  const map = new Map()
  CHINA_CITIES.forEach((item) => {
    const letter = item.initial || '#'
    if (!map.has(letter)) map.set(letter, [])
    map.get(letter).push(item)
  })
  return Array.from(map.keys())
    .sort()
    .map((letter) => ({
      letter,
      cities: map.get(letter)
    }))
}

export function getRecentCities() {
  try {
    const list = wx.getStorageSync(RECENT_CITIES_KEY)
    return Array.isArray(list) ? list.filter((c) => typeof c === 'string' && c.trim()) : []
  } catch (e) {
    return []
  }
}

export function recordRecentCity(cityName) {
  const clean = String(cityName || '').replace(/市$/, '').trim()
  if (!clean) return []
  const next = [clean, ...getRecentCities().filter((c) => c !== clean)].slice(0, 4)
  try {
    wx.setStorageSync(RECENT_CITIES_KEY, next)
  } catch (e) {}
  return next
}

function toRad(deg) {
  return (deg * Math.PI) / 180
}

export function calcDistanceKm(lat1, lng1, lat2, lng2) {
  const R = 6371
  const dLat = toRad(lat2 - lat1)
  const dLng = toRad(lng2 - lng1)
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2)
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
  return R * c
}

export function isValidChinaCoords(latitude, longitude) {
  const lat = Number(latitude)
  const lng = Number(longitude)
  if (!Number.isFinite(lat) || !Number.isFinite(lng)) return false
  if (Math.abs(lat) < 0.0001 && Math.abs(lng) < 0.0001) return false
  // 覆盖中国大陆及港澳台大致经纬度范围
  return lat >= 3 && lat <= 55 && lng >= 72 && lng <= 137
}

export function resolveCityByCoords(latitude, longitude) {
  const lat = Number(latitude)
  const lng = Number(longitude)
  if (Number.isNaN(lat) || Number.isNaN(lng)) {
    return { city: '长沙', province: '湖南', lat: 28.2282, lng: 112.9388 }
  }
  let best = CHINA_CITIES[0]
  let minDist = Infinity
  for (let i = 0; i < CHINA_CITIES.length; i += 1) {
    const item = CHINA_CITIES[i]
    const d = calcDistanceKm(lat, lng, item.lat, item.lng)
    if (d < minDist) {
      minDist = d
      best = item
    }
  }
  return best
}

export function findCityInfo(cityName) {
  const clean = String(cityName || '').replace(/市$/, '').trim()
  return CHINA_CITIES.find((c) => c.city === clean) || { city: clean || '长沙', province: '', lat: 28.2282, lng: 112.9388 }
}

export function getCachedLocation() {
  try {
    const data = wx.getStorageSync(LOCATION_CACHE_KEY)
    if (data && data.city) return data
  } catch (e) {}
  return null
}

export function saveCachedLocation(loc) {
  try {
    wx.setStorageSync(LOCATION_CACHE_KEY, loc)
    if (loc && loc.city) recordRecentCity(loc.city)
  } catch (e) {}
}

export function formatDistanceLabel(km) {
  const n = Number(km)
  if (Number.isNaN(n) || n < 0) return '同城'
  if (n < 0.1) return '100m内'
  if (n < 1) return `${Math.round(n * 1000)}m`
  if (n < 10) return `${n.toFixed(1)}km`
  return `${Math.round(n)}km`
}

export function computePostDistanceKm(post, userLoc) {
  if (!userLoc) return 999
  if (post && post.latitude != null && post.longitude != null && userLoc.latitude != null && userLoc.longitude != null) {
    return calcDistanceKm(userLoc.latitude, userLoc.longitude, Number(post.latitude), Number(post.longitude))
  }
  return 999
}

function makeLocationError(code, rawMsg = '') {
  const err = new Error(code)
  err.code = code
  err.rawMsg = String(rawMsg || '')
  return err
}

function classifyWxLocationError(err) {
  const raw = String((err && (err.errMsg || err.message)) || '')
  const errno = err && err.errno

  if (errno === 104 || /privacy/i.test(raw)) {
    return makeLocationError('PRIVACY_DENIED', raw)
  }
  if (/频繁调用|frequency|too frequent|30\s*s/i.test(raw)) {
    return makeLocationError('RATE_LIMITED', raw)
  }
  if (/LOCATIONSWITCHOFF|system permission|system.*denied|gps.*off|service.*disabled|network.*unavailable/i.test(raw)) {
    return makeLocationError('SYSTEM_GPS_OFF', raw)
  }
  if (/requiredPrivateInfos|no permission|not declared|invalid scope|api.*not.*support|fail:not supported/i.test(raw)) {
    return makeLocationError('MP_NO_PERMISSION', raw)
  }
  if (/auth deny|auth denied|authorize.*fail|cancel|user deny/i.test(raw)) {
    return makeLocationError('LOCATION_DENIED', raw)
  }
  if (/timeout/i.test(raw)) {
    return makeLocationError('TIMEOUT', raw)
  }
  return makeLocationError('LOCATION_FAILED', raw)
}

export function getLocationErrorMessage(err) {
  const code = (err && err.code) || ''
  switch (code) {
    case 'PRIVACY_DENIED':
      return '请先同意《微信用户隐私保护指引》后再重新定位，或先手动选择城市'
    case 'LOCATION_DENIED':
      return '你暂未开启小程序地理位置权限，点击下方按钮可前往开启，或手动选择城市'
    case 'SYSTEM_GPS_OFF':
      return '手机系统定位服务未开启或微信未获系统定位权限，请在手机设置中开启或手动选城'
    case 'MP_NO_PERMISSION':
      return '当前环境未开通微信定位接口（开发阶段可在真机预览测试，或先手动选择城市）'
    case 'RATE_LIMITED':
      return '定位请求过于频繁，请 30 秒后再试，或直接手动选择城市'
    case 'TIMEOUT':
      return '获取定位超时，请检查定位信号后重试，或直接手动选择城市'
    case 'INVALID_COORDS':
      return '未获取到有效坐标（模拟器未设置经纬度），请直接手动选择所在城市'
    default:
      return '暂时无法获取微信实时定位，请稍后重试或手动选择所在城市'
  }
}

function withTimeout(promise, ms = LOCATION_TIMEOUT_MS) {
  let timer = null
  return new Promise((resolve, reject) => {
    timer = setTimeout(() => {
      reject(makeLocationError('TIMEOUT', 'location timeout'))
    }, ms)
    Promise.resolve(promise)
      .then((v) => {
        if (timer) clearTimeout(timer)
        resolve(v)
      })
      .catch((e) => {
        if (timer) clearTimeout(timer)
        reject(e)
      })
  })
}

function ensurePrivacyAuthorized() {
  if (typeof wx.requirePrivacyAuthorize !== 'function') {
    return Promise.resolve(true)
  }
  return new Promise((resolve, reject) => {
    wx.requirePrivacyAuthorize({
      success: () => resolve(true),
      fail: (err) => {
        const classified = classifyWxLocationError(err)
        if (classified.code === 'PRIVACY_DENIED') {
          reject(classified)
        } else {
          // 开发者工具旧配置或无需隐私弹窗时继续往下走真实定位调用
          resolve(true)
        }
      }
    })
  })
}

function getWechatLocationSetting() {
  return new Promise((resolve) => {
    wx.getSetting({
      success: (res) => resolve((res && res.authSetting) || {}),
      fail: () => resolve({})
    })
  })
}

function promptOpenLocationSetting(scopeKey) {
  return new Promise((resolve, reject) => {
    wx.showModal({
      title: '开启地理位置权限',
      content: '授权所在城市位置后，即可实时发现同城美甲实拍与附近灵感',
      confirmText: '去设置',
      confirmColor: '#FF2442',
      cancelText: '手动选城',
      success: (modalRes) => {
        if (!modalRes.confirm) {
          reject(makeLocationError('LOCATION_DENIED', 'modal cancel'))
          return
        }
        wx.openSetting({
          success: (setRes) => {
            const setting = (setRes && setRes.authSetting) || {}
            if (setting[scopeKey] || setting['scope.userFuzzyLocation'] || setting['scope.userLocation']) {
              resolve(true)
            } else {
              reject(makeLocationError('LOCATION_DENIED', 'openSetting denied'))
            }
          },
          fail: (err) => reject(classifyWxLocationError(err))
        })
      },
      fail: () => reject(makeLocationError('LOCATION_DENIED', 'modal fail'))
    })
  })
}

function callPreciseLocation() {
  return withTimeout(
    new Promise((resolve, reject) => {
      if (typeof wx.getLocation !== 'function') {
        reject(makeLocationError('MP_NO_PERMISSION', 'getLocation not supported'))
        return
      }
      wx.getLocation({
        type: 'gcj02',
        success: (res) => resolve(res),
        fail: (err) => reject(classifyWxLocationError(err))
      })
    })
  )
}

async function ensureUserLocationScope(allowOpenSetting) {
  const authSetting = await getWechatLocationSetting()
  const state = authSetting['scope.userLocation']

  // 仅当用户此前明确拒绝过（state === false）时引导去设置页开启；
  // 首次未询问（state === undefined）直接由 wx.getLocation 触发微信原生授权弹窗，避免重复授权/兼容性问题
  if (state === false) {
    if (!allowOpenSetting) {
      throw makeLocationError('LOCATION_DENIED', 'scope.userLocation denied')
    }
    await promptOpenLocationSetting('scope.userLocation')
  }
}

function tryReuseRecentWechatLocation() {
  const cached = getCachedLocation()
  if (
    cached &&
    cached.source === 'wechat' &&
    cached.updatedAt &&
    Date.now() - Number(cached.updatedAt) <= RATE_LIMIT_CACHE_TTL_MS &&
    isValidChinaCoords(cached.latitude, cached.longitude)
  ) {
    return {
      ...cached,
      reusedRecent: true
    }
  }
  return null
}

/**
 * 统一请求微信地理位置（与 app.json permission.scope.userLocation + requiredPrivateInfos.getLocation 严格对齐）：
 * 1. 先检查微信隐私保护指引（基础库 2.32.3+ / 3.18.0）
 * 2. 若用户曾拒绝 scope.userLocation，弹窗引导 wx.openSetting 开启
 * 3. 调用 wx.getLocation({ type: 'gcj02' })（不跨调未声明的 getFuzzyLocation，杜绝系统报错弹窗）
 * 4. 遇到微信 30 秒频控自动复用近期真实定位，避免连续点“重新定位”报错
 * 5. 严格校验有效中国经纬度，禁止 (0, 0) 静默映射成错误城市
 */
export async function requestWechatLocation({ allowOpenSetting = true } = {}) {
  await ensurePrivacyAuthorized()
  await ensureUserLocationScope(allowOpenSetting)

  let coords
  try {
    coords = await callPreciseLocation()
  } catch (err) {
    const normalized = err && err.code ? err : classifyWxLocationError(err)
    if (typeof console !== 'undefined' && console.warn) {
      console.warn('[LUMI-LOC] getLocation failed:', normalized.code, normalized.rawMsg)
    }
    if (normalized.code === 'RATE_LIMITED') {
      const reused = tryReuseRecentWechatLocation()
      if (reused) return reused
    }
    throw normalized
  }

  if (!isValidChinaCoords(coords && coords.latitude, coords && coords.longitude)) {
    throw makeLocationError('INVALID_COORDS', `invalid coords: ${coords && coords.latitude},${coords && coords.longitude}`)
  }

  const matched = resolveCityByCoords(coords.latitude, coords.longitude)
  const result = {
    city: matched.city,
    province: matched.province,
    latitude: coords.latitude,
    longitude: coords.longitude,
    source: 'wechat',
    authorized: true,
    updatedAt: Date.now()
  }
  saveCachedLocation(result)
  return result
}
