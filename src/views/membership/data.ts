// =============================================================
// 会员充值页私有数据 —— ★ 唯一维护人:hy
// 套餐结构参照 perfectcorp「服务计划&价格」
// =============================================================
import type { PlanItem } from '@/api/types'

export type BillingCycle = 'monthly' | 'yearly'

export interface PlanCard {
  id: string
  name: string
  desc: string
  /** 月费(元);集团企业方案无固定价格,走商务联络 */
  price?: number
  /** 原价月费(元),划线展示 */
  originalPrice?: number
  badge?: string
  /** 商务联络卡片:无价格、无试用按钮 */
  contact?: boolean
  /** 计价单位后缀,默认 /月;C端为 /件 */
  period?: string
  /** 主按钮文案,默认 30天免费试用 */
  cta?: string
  /** 隐藏「或立即订阅」链接(C端购买卡) */
  noSubscribe?: boolean
  features: string[]
}

export interface PlanGroup {
  id: string
  title: string
  subtitle: string
  /** cool = 浅紫面板,warm = 浅粉面板 */
  tone: 'cool' | 'warm'
  plans: PlanCard[]
}

export const planGroups: PlanGroup[] = [
  {
    id: 'easy-start',
    title: '轻松入门',
    subtitle: '适合准备扩展业务的小型店铺',
    tone: 'cool',
    plans: [
      {
        id: 'basic',
        name: '基础版',
        desc: '简单自助集成，专为国风穿戴甲小店设计的 AR 虚拟试戴组件',
        price: 59,
        originalPrice: 99,
        features: [
          '200 款穿戴甲 SKU',
          '湖湘文化纹样穿戴甲 AR 虚拟试戴',
          '无限试戴次数',
          '1 个后台账号',
          '文件中心及邮件客服支持',
          '网页客服支持',
        ],
      },
    ],
  },
  {
    id: 'growth',
    title: '加速增长',
    subtitle: '适合不断发展的品牌和Enterprise业务',
    tone: 'warm',
    plans: [
      {
        id: 'premium',
        name: '尊享版',
        desc: '简单自助集成，为中型国风文创品牌设计的 AR 虚拟试戴组件',
        price: 119,
        originalPrice: 199,
        badge: '最受欢迎',
        features: [
          '400 款穿戴甲 SKU',
          '湖湘文化纹样多系列穿戴甲 AR 试戴',
          '无限试戴次数',
          '3 个后台账号',
          '文件中心及邮件客服支持',
          '网页客服支持',
        ],
      },
      {
        id: 'enterprise',
        name: '集团企业方案',
        desc: '完整非遗文创 & 穿戴美学技术服务',
        contact: true,
        features: [
          '个性化手部尺寸检测工具',
          '全系列湖湘非遗穿戴甲虚拟试戴',
          '全系列配套珠宝配饰虚拟试戴',
          '虚拟染色及 3D 纹样预览',
          '定制纹样素材库搭建',
          '无上限穿戴甲 SKU',
          '全系列成套产品虚拟试戴',
          '无限试戴次数',
          '无限制后台账户授权',
          '完整定制化开发',
          '专属客户经理提供全面支持',
          '小程序、移动端 SDK、社交平台及专业咨询服务支持',
        ],
      },
    ],
  },
]

export const billingNotes = ['定价可能会根据市场情况调整；年付费用户购买后一年内费用无变化']

// ---------- C端(B端标签页)会员周期方案:内容统一为一套,仅周期与价格不同 ----------
const cUnifiedFeatures = [
  '全系列湖湘文化纹样穿戴甲 AR 虚拟试戴',
  'AI 肤色检测与智能推荐',
  '手部档案存储与尺寸精准确认',
  '无限试戴次数',
  '一物多戴：戒指、耳链、项链、手链搭配预览',
  '小程序多端同步 · 新品系列抢先体验',
]

export const cPlanGroups: PlanGroup[] = [
  {
    id: 'c-duration',
    title: '会员周期方案',
    subtitle: '一次开通，整个周期畅享全部功能，周期越长越划算',
    tone: 'cool',
    plans: [
      {
        id: 'c-year1',
        name: '一年',
        desc: '湖湘文化穿戴甲 AR 试戴会员 · 有效期 1 年',
        price: 1999,
        originalPrice: 3000,
        badge: '最受欢迎',
        period: '/年',
        cta: '立即开通',
        noSubscribe: true,
        features: cUnifiedFeatures,
      },
      {
        id: 'c-year3',
        name: '三年',
        desc: '湖湘文化穿戴甲 AR 试戴会员 · 有效期 3 年',
        price: 5999,
        originalPrice: 8000,
        period: '/年',
        cta: '立即开通',
        noSubscribe: true,
        features: cUnifiedFeatures,
      },
      {
        id: 'c-year5',
        name: '五年',
        desc: '湖湘文化穿戴甲 AR 试戴会员 · 有效期 5 年',
        price: 8999,
        originalPrice: 10000,
        period: '/年',
        cta: '立即开通',
        noSubscribe: true,
        features: cUnifiedFeatures,
      },
    ],
  },
]

export const cBillingNotes = [
  '定价可能会根据市场情况调整；划线价为标准原价，现价为限时优惠价',
  '三种周期方案的功能与服务完全一致，仅有效期与价格不同',
]

/** 供 stores/membership 确认订单使用的可购买套餐(兼容 PlanItem 契约) */
export const mockPlans: PlanItem[] = [...planGroups, ...cPlanGroups]
  .flatMap((g) => g.plans)
  .filter((p) => !p.contact && p.price)
  .map((p) => ({
    id: p.id,
    name: p.name,
    price: p.price as number,
    period: (p.period ?? '/月').replace('/', ''),
    desc: p.desc,
    features: p.features,
    recommended: Boolean(p.badge),
  }))

// ---------- 完整计划功能列表和比较 ----------
export type CompareCell = boolean | string

export interface CompareRow {
  name: string
  basic: CompareCell
  premium: CompareCell
  enterprise: CompareCell
}

export interface CompareGroup {
  name: string
  /** false = 普通行(无折叠箭头),默认 true */
  collapsible?: boolean
  rows: CompareRow[]
}

export interface CompareCategory {
  name: string
  groups: CompareGroup[]
}

/** true = ✓,false = —,字符串 = 文本值 */
export const compareCategories: CompareCategory[] = [
  {
    name: '核心功能',
    groups: [
      {
        name: '穿戴甲 SKU 数量',
        collapsible: false,
        rows: [{ name: '穿戴甲 SKU 数量', basic: '200', premium: '400', enterprise: '根据需求' }],
      },
      {
        name: '虚拟试戴功能',
        rows: [
          { name: '穿戴甲 AR 预览', basic: true, premium: true, enterprise: true },
          { name: '配套耳饰虚拟试戴', basic: true, premium: true, enterprise: true },
          { name: '项链配饰虚拟试戴', basic: false, premium: false, enterprise: true },
          { name: '纹样实时换色预览', basic: false, premium: false, enterprise: true },
          { name: 'AI 手部尺寸测量', basic: true, premium: true, enterprise: true },
          { name: '用户手部档案存储', basic: false, premium: true, enterprise: true },
          { name: '3D 微雕细节预览', basic: false, premium: false, enterprise: true },
          { name: '自定义纹样上传', basic: false, premium: false, enterprise: true },
        ],
      },
    ],
  },
]

export const faqItems = [
  {
    q: '如何购买 AR 穿戴甲试戴服务？',
    a: '在本页选择基础版或尊享版,点击「30 天免费试用」或「或立即订阅」,选择支付方式完成订单即可开通;集团企业方案请点击「商务联络」获取专属报价。',
  },
  {
    q: '如果我想要免费试用 AR 穿戴试戴服务，需要先付款才能使用吗？',
    a: '不需要。基础版与尊享版均支持 30 天免费试用,试用期间无需付款,到期后再决定是否订阅。',
  },
  {
    q: '基础版和尊享版，哪一种 AR 试戴服务适合我？',
    a: '小型穿戴甲店铺选基础版(200 款 SKU、湖湘文化纹样试戴、1 个后台账号);中型国风文创品牌建议选尊享版(400 款 SKU、多系列纹样试戴、3 个后台账号,并支持用户手部档案存储)。',
  },
  {
    q: '选定套餐后能更改方案选择吗？',
    a: '可以随时升级,升级按剩余天数折算差价,即时生效;降级将在当前计费周期结束后生效。',
  },
  {
    q: '指尖湘韵会储存客户的手部照片吗？',
    a: '不会默认存储。试戴渲染在本地实时完成;尊享版及以上开启「用户手部档案存储」后,仅保存手部尺寸参数用于个性化推荐,客户可随时删除。',
  },
  {
    q: 'AR 穿戴试戴支持微信小程序吗？',
    a: '支持。基础版与尊享版提供网页端组件;集团企业方案包含小程序、移动端 SDK 及社交平台集成支持与专业咨询服务。',
  },
]

// ---------- B端(周期会员)对比表列头、对比数据与 FAQ ----------
export interface CmpColumn {
  name: string
  cta: string
  tone: 'cool' | 'warm'
  planId?: string
}

export const bCmpColumns: CmpColumn[] = [
  { name: '基础版', cta: '30天免费试用', tone: 'cool', planId: 'basic' },
  { name: '尊享版', cta: '30天免费试用', tone: 'cool', planId: 'premium' },
  { name: '集团企业方案', cta: '商务联络', tone: 'warm', planId: 'enterprise' },
]

export const cCmpColumns: CmpColumn[] = [
  { name: '一年', cta: '立即开通', tone: 'cool', planId: 'c-year1' },
  { name: '三年', cta: '立即开通', tone: 'cool', planId: 'c-year3' },
  { name: '五年', cta: '立即开通', tone: 'cool', planId: 'c-year5' },
]

/** 列字段沿用 basic/premium/enterprise,分别对应 一年/三年/五年;功能权益三档统一,差异仅在周期与价格 */
export const cCompareCategories: CompareCategory[] = [
  {
    name: '周期与价格',
    groups: [
      {
        name: '基本信息',
        collapsible: false,
        rows: [
          { name: '划线原价', basic: '¥3,000', premium: '¥8,000', enterprise: '¥10,000' },
          { name: '限时优惠价', basic: '¥1,999', premium: '¥5,999', enterprise: '¥8,999' },
          { name: '折算年均', basic: '¥1,999/年', premium: '约 ¥2,000/年', enterprise: '约 ¥1,800/年' },
          { name: '会员有效期', basic: '1 年', premium: '3 年', enterprise: '5 年' },
        ],
      },
    ],
  },
  {
    name: '核心数字化功能',
    groups: [
      {
        name: '全链路数字化定制',
        rows: [
          { name: 'AR 虚拟试戴(成套穿戴效果预览)', basic: true, premium: true, enterprise: true },
          { name: 'AI 智能纹样建模与生成 · 千人千面零撞款', basic: true, premium: true, enterprise: true },
          { name: 'AI 肤色检测与甲型智能推荐', basic: true, premium: true, enterprise: true },
          { name: '手部档案建立与尺寸精准确认', basic: true, premium: true, enterprise: true },
          { name: '微米级 3D 微雕工艺细节预览', basic: true, premium: true, enterprise: true },
          { name: '试戴记录留存与复购推荐', basic: true, premium: true, enterprise: true },
        ],
      },
      {
        name: '平台与场景',
        rows: [
          { name: '小程序 · 移动端多端同步', basic: true, premium: true, enterprise: true },
          { name: '数字展馆:纹样故事与工艺科普', basic: true, premium: true, enterprise: true },
          { name: '日常通勤 / 文旅打卡 / 社交分享场景适配', basic: true, premium: true, enterprise: true },
          { name: '私密化定制流程与数据保护', basic: true, premium: true, enterprise: true },
        ],
      },
    ],
  },
  {
    name: '纹样与工艺',
    groups: [
      {
        name: '湖湘文化纹样库',
        rows: [
          { name: '湘绣 / 湖南剪纸经典纹样系列', basic: true, premium: true, enterprise: true },
          { name: '醴陵釉下彩 / 城市 IP 主题系列', basic: true, premium: true, enterprise: true },
          { name: '短甲与中性风主题系列(男女皆可佩戴)', basic: true, premium: true, enterprise: true },
          { name: '新品系列抢先体验', basic: true, premium: true, enterprise: true },
        ],
      },
      {
        name: '工艺与材质',
        rows: [
          { name: '半手工工艺量产甲片', basic: true, premium: true, enterprise: true },
          { name: '匠人手工单定制甲片', basic: true, premium: true, enterprise: true },
          { name: '可溯源工艺档案(匠人/工序/耗时)', basic: true, premium: true, enterprise: true },
          { name: '成套搭配预览:戒指、耳链、项链、手链', basic: true, premium: true, enterprise: true },
        ],
      },
    ],
  },
  {
    name: '履约与服务',
    groups: [
      {
        name: '履约网络',
        rows: [
          { name: '线上小程序下单 · 快递到家', basic: true, premium: true, enterprise: true },
          { name: '合作门店取件 · 线下沉浸式服务', basic: true, premium: true, enterprise: true },
          { name: '门店 DIY 文化参与体验', basic: true, premium: true, enterprise: true },
        ],
      },
      {
        name: '客服与售后',
        rows: [
          { name: '专属客服支持', basic: true, premium: true, enterprise: true },
          { name: '7 天内未使用可申请全额退款', basic: true, premium: true, enterprise: true },
          { name: '中途升级周期方案 · 补差价即时生效', basic: true, premium: true, enterprise: true },
          { name: '到期 90 天内续费保留手部档案', basic: true, premium: true, enterprise: true },
        ],
      },
    ],
  },
  {
    name: '会员增值权益',
    groups: [
      {
        name: '文化与专属权益',
        rows: [
          { name: '文旅联名限定甲片优先购', basic: true, premium: true, enterprise: true },
          { name: '销售额 3% 注入湖湘文化传习基金 · 捐赠记录可查', basic: true, premium: true, enterprise: true },
          { name: '会员专属文化叙事内容与晒单活动', basic: true, premium: true, enterprise: true },
          { name: '无限试戴次数', basic: true, premium: true, enterprise: true },
        ],
      },
    ],
  },
]

export const cFaqItems = [
  {
    q: '一年、三年、五年三种周期方案有什么区别？',
    a: '三种方案的功能与服务完全一致,仅会员有效期与价格不同;周期越长折算的年均价格越划算,推荐预算允许时优先选择三年或五年。',
  },
  {
    q: '划线价和现价有什么区别？',
    a: '划线价为标准原价,现价为限时优惠价;优惠期内开通按现价一次性计费,会员期内不再额外收费。',
  },
  {
    q: '会员到期后手部档案和试戴记录会保留吗？',
    a: '会保留。到期后进入只读状态,90 天内续费即可继续使用;超过 90 天数据将按隐私政策匿名化处理。',
  },
  {
    q: '可以中途升级周期方案吗？',
    a: '可以。升级时按剩余有效期折算差价补足,升级后新周期立即生效,全部功能不受影响。',
  },
  {
    q: '购买后支持退款吗？',
    a: '支持。购买后 7 天内未实际使用试戴功能可申请全额退款;已使用后将按剩余周期比例核算。',
  },
  {
    q: '如何在小程序中使用会员权益？',
    a: '在「指尖湘韵」小程序登录购买时的同一账号,会员权益自动同步,即可畅享全系列 AR 试戴与搭配预览。',
  },
]

// 货币下拉数据 —— 参照 perfectcorp「服务计划&价格」货币选择器(57 种货币)
export interface Currency {
  code: string
  zh: string
  en: string
  flag: string
  symbol: string
  /** 1 CNY ≈ rate 外币(演示用固定汇率) */
  rate: number
}

export const currencies: Currency[] = [
  // 常用货币在前(与参考站展示顺序一致)
  { code: 'USD', zh: '美元', en: 'US Dollar', flag: '🇺🇸', symbol: '$', rate: 0.14 },
  { code: 'CAD', zh: '加拿大元', en: 'Canadian Dollar', flag: '🇨', symbol: 'C$', rate: 0.19 },
  { code: 'MXN', zh: '墨西哥比索', en: 'Mexican Peso', flag: '🇲🇽', symbol: 'MX$', rate: 2.6 },
  { code: 'BRL', zh: '巴西雷亚尔', en: 'Brazilian Real', flag: '🇧🇷', symbol: 'R$', rate: 0.76 },
  { code: 'ARS', zh: '阿根廷比索', en: 'Argentine Peso', flag: '🇦🇷', symbol: 'ARS', rate: 138 },
  { code: 'GBP', zh: '英镑', en: 'British Pound', flag: '🇬', symbol: '£', rate: 0.105 },
  { code: 'CHF', zh: '瑞士法郎', en: 'Swiss Franc', flag: '🇨', symbol: 'CHF', rate: 0.11 },
  { code: 'EUR', zh: '欧元', en: 'Euro', flag: '🇪', symbol: '€', rate: 0.12 },
  { code: 'CNY', zh: '人民币', en: 'Chinese Yuan', flag: '🇨', symbol: '¥', rate: 1 },
  { code: 'AUD', zh: '澳大利亚元', en: 'Australian Dollar', flag: '🇦🇺', symbol: 'A$', rate: 0.21 },
  { code: 'NZD', zh: '新西兰元', en: 'New Zealand Dollar', flag: '🇳🇿', symbol: 'NZ$', rate: 0.35 },
  { code: 'JPY', zh: '日元', en: 'Japanese Yen', flag: '🇯', symbol: '¥', rate: 20.5 },
  { code: 'HKD', zh: '港币', en: 'Hong Kong Dollar', flag: '🇭', symbol: 'HK$', rate: 1.09 },
  { code: 'KRW', zh: '韩元', en: 'Korean Won', flag: '🇰🇷', symbol: '₩', rate: 185 },
  { code: 'SGD', zh: '新加坡元', en: 'Singapore Dollar', flag: '🇸', symbol: 'S$', rate: 0.18 },
  { code: 'TWD', zh: '新台币', en: 'New Taiwan Dollar', flag: '🇹', symbol: 'NT$', rate: 4.4 },
  { code: 'THB', zh: '泰铢', en: 'Thai Baht', flag: '🇹🇭', symbol: '฿', rate: 4.5 },
  { code: 'MYR', zh: '马来西亚林吉特', en: 'Malaysian Ringgit', flag: '🇲🇾', symbol: 'RM', rate: 0.6 },
  // 其余按代码字母序
  { code: 'AED', zh: '阿联酋迪拉姆', en: 'UAE Dirham', flag: '🇦', symbol: 'AED', rate: 0.51 },
]

const rest: Currency[] = [
  { code: 'BHD', zh: '巴林第纳尔', en: 'Bahraini Dinar', flag: '🇧🇭', symbol: 'BHD', rate: 0.043 },
  { code: 'BOB', zh: '玻利维亚诺', en: 'Bolivian Boliviano', flag: '🇧🇴', symbol: 'Bs', rate: 0.97 },
  { code: 'BBD', zh: '巴巴多斯元', en: 'Barbadian Dollar', flag: '🇧🇧', symbol: 'Bds$', rate: 0.28 },
  { code: 'BMD', zh: '百慕大元', en: 'Bermudian Dollar', flag: '🇧🇲', symbol: '$', rate: 0.14 },
  { code: 'CLP', zh: '智利比索', en: 'Chilean Peso', flag: '🇨🇱', symbol: 'CLP', rate: 131 },
  { code: 'COP', zh: '哥伦比亚比索', en: 'Colombian Peso', flag: '🇨🇴', symbol: 'COL$', rate: 570 },
  { code: 'CZK', zh: '捷克克朗', en: 'Czech Koruna', flag: '🇨🇿', symbol: 'Kč', rate: 3.05 },
  { code: 'DKK', zh: '丹麦克朗', en: 'Danish Krone', flag: '🇩🇰', symbol: 'kr', rate: 0.9 },
  { code: 'DOP', zh: '多米尼加比索', en: 'Dominican Peso', flag: '🇩🇴', symbol: 'RD$', rate: 8.3 },
  { code: 'EGP', zh: '埃及镑', en: 'Egyptian Pound', flag: '🇪🇬', symbol: 'E£', rate: 6.9 },
  { code: 'GTQ', zh: '格查尔', en: 'Guatemalan Quetzal', flag: '🇬🇹', symbol: 'Q', rate: 1.08 },
  { code: 'HNL', zh: '伦皮拉', en: 'Honduran Lempira', flag: '🇭🇳', symbol: 'L', rate: 3.5 },
  { code: 'HTG', zh: '海地古德', en: 'Haitian Gourde', flag: '🇭🇹', symbol: 'G', rate: 1.85 },
  { code: 'HUF', zh: '匈牙利福林', en: 'Hungarian Forint', flag: '🇭🇺', symbol: 'Ft', rate: 48 },
  { code: 'IDR', zh: '印尼盾', en: 'Indonesian Rupiah', flag: '🇮🇩', symbol: 'Rp', rate: 2150 },
  { code: 'ILS', zh: '以色列新谢克尔', en: 'Israeli Shekel', flag: '🇮🇱', symbol: '₪', rate: 0.47 },
  { code: 'INR', zh: '印度卢比', en: 'Indian Rupee', flag: '🇮🇳', symbol: '₹', rate: 11.8 },
  { code: 'ISK', zh: '冰岛克朗', en: 'Icelandic Króna', flag: '🇮🇸', symbol: 'kr', rate: 17.5 },
  { code: 'JMD', zh: '牙买加元', en: 'Jamaican Dollar', flag: '🇯🇲', symbol: 'J$', rate: 22 },
  { code: 'KES', zh: '肯尼亚先令', en: 'Kenyan Shilling', flag: '🇰🇪', symbol: 'KSh', rate: 18 },
  { code: 'KZT', zh: '哈萨克斯坦坚戈', en: 'Kazakhstani Tenge', flag: '🇰', symbol: '', rate: 72 },
  { code: 'LBP', zh: '黎巴嫩镑', en: 'Lebanese Pound', flag: '🇱🇧', symbol: 'L£', rate: 12500 },
  { code: 'MAD', zh: '摩洛哥迪拉姆', en: 'Moroccan Dirham', flag: '🇲🇦', symbol: 'DH', rate: 1.32 },
  { code: 'MUR', zh: '毛里求斯卢比', en: 'Mauritian Rupee', flag: '🇲🇺', symbol: '₨', rate: 6.3 },
  { code: 'NAD', zh: '纳米比亚元', en: 'Namibian Dollar', flag: '🇳🇦', symbol: 'N$', rate: 2.5 },
  { code: 'NOK', zh: '挪威克朗', en: 'Norwegian Krone', flag: '🇳🇴', symbol: 'kr', rate: 1.4 },
  { code: 'PAB', zh: '巴波亚', en: 'Panamanian Balboa', flag: '🇵🇦', symbol: 'B/.', rate: 0.14 },
  { code: 'PEN', zh: '秘鲁新索尔', en: 'Peruvian Sol', flag: '🇵🇪', symbol: 'S/', rate: 0.52 },
  { code: 'PHP', zh: '菲律宾比索', en: 'Philippine Peso', flag: '🇵🇭', symbol: '₱', rate: 8 },
  { code: 'PLN', zh: '波兰兹罗提', en: 'Polish Zloty', flag: '🇵🇱', symbol: 'zł', rate: 0.51 },
  { code: 'PYG', zh: '瓜拉尼', en: 'Paraguayan Guaraní', flag: '🇵🇾', symbol: '₲', rate: 1030 },
  { code: 'QAR', zh: '卡塔尔里亚尔', en: 'Qatari Riyal', flag: '🇶🇦', symbol: 'QR', rate: 0.51 },
  { code: 'SAR', zh: '沙特里亚尔', en: 'Saudi Riyal', flag: '🇸🇦', symbol: 'SR', rate: 0.52 },
  { code: 'SEK', zh: '瑞典克朗', en: 'Swedish Krona', flag: '🇸🇪', symbol: 'kr', rate: 1.35 },
  { code: 'TRY', zh: '土耳其里拉', en: 'Turkish Lira', flag: '🇹', symbol: '', rate: 4.1 },
  { code: 'UYU', zh: '乌拉圭比索', en: 'Uruguayan Peso', flag: '🇺🇾', symbol: '$U', rate: 5.6 },
  { code: 'VND', zh: '越南盾', en: 'Vietnamese Dong', flag: '🇻', symbol: '₫', rate: 3500 },
  { code: 'ZAR', zh: '南非兰特', en: 'South African Rand', flag: '🇿🇦', symbol: 'R', rate: 2.5 },
]

currencies.push(...rest)

export const defaultCurrency = currencies.find((c) => c.code === 'CNY')!

// ---------- 底部 CTA(全站公共组件 CtaSection,文案与首页同款) ----------
export const bottomCta = {
  title: '买一套甲饰，传一段湘韵',
  desc: '联系我们，获取专属定制方案与 B 端合作资料',
  buttons: [
    { label: '联系我们', to: '/loading', variant: 'accent' as const },
    { label: 'AI 定制体验', to: '/loading', variant: 'outline' as const },
  ],
}
