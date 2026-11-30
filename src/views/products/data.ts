// =============================================================
// C 端产品功能页私有数据 —— ★ 唯一维护人:zyf
// 参考: https://www.perfectcorp.com/zh-cn/business/solutions/online-service/makeup
// 视觉规范:黑白灰极简 + 粉色 #EC0066 强调
// 素材命名: products-{区块}-{描述}.jpg (全小写 kebab-case)
// =============================================================
import { asset } from '@/utils/assets'

// ---------- Hero(白底左文右媒体) ----------
// 内容来源:项目计划书 2.1 产品定位 / PPT 技术创新页
export const hero = {
  title: 'AI 非遗微雕穿戴甲',
  desc: '以 AI 智雕技术结合湖湘非遗 IP 矩阵,打造零撞款的中国情绪指尖穿搭品牌。',
  ctas: [
    { label: '立即开启 AI 定制', to: '/loading', variant: 'accent' as const },
    { label: '在线试戴体验', to: '#feature-tab', variant: 'outline' as const },
  ],
  media: asset('products/products-hero-visual.jpg'),
  bg: asset('products/products-hero-bg.jpg'),
}

// ---------- 统计数据(PPT 运营模式页:70% / 60% / 90%) ----------
export const stats = [
  { value: 70, suffix: '%', label: '设计效率提升*', foot: '*数据来自团队内部测试,AI 辅助创作将传统数小时的款式设计压缩至分钟级。' },
  { value: 60, suffix: '%', label: '创意成本降低*' },
  { value: 90, suffix: '%', label: '系统性能提升*' },
]

// ---------- 功能特色 Tab(7 项核心功能,单大图模拟视频画面) ----------
// 内容来源:《指尖湘韵》PPT(技术创新/运营模式/价格区隔)+《项目计划书2版》第四章
/** 调节项:字符串为普通项,对象为带子项的父项(如「质地」展开成 哑光/缎面/水润/珠光) */
export type AdjustItem = string | { label: string; children: string[] }

export interface FeatureTab {
  key: string
  label: string
  image: string
  heading: string
  adjusts: AdjustItem[]
  cta: { label: string; to: string }
}

export const featureTabBg = asset('products/products-feature-tab-bg.jpg')

export const featureTabs: FeatureTab[] = [
  {
    key: 'design',
    label: 'AI样式生成',
    image: asset('products/products-hero-visual.jpg'),
    heading: '自研 AI 美甲创作平台,用日常语言描述需求(如「裸粉猫眼、杏仁甲形、通勤场景」),AI 自动生成结构化设计方案。自然语言生成、参考图创作、一键改款、分钟级出图,将传统数小时的款式设计压缩至分钟级,创意成本降低 60%。',
    adjusts: ['自然语言创作', '参考图生成', '一键改款', '工艺质感(亮面/磨砂/金属/闪粉/浮雕)', '分钟级出图'],
    cta: { label: 'AI样式生成体验', to: '/loading' },
  },
  {
    key: 'virtual',
    label: '虚拟试甲',
    image: asset('products/products-tab-ar-tryon.jpg'),
    heading: '上传手部照片,AI 自动定位甲面并局部重绘,直观预览真实佩戴效果。甲型、款式、配色自由切换,实时改款、所见即所得,大幅降低线上购买的决策门槛,先看后买、告别盲选。',
    adjusts: ['手部照片', 'AI甲面定位', '局部重绘', '实时改款', '佩戴预览'],
    cta: { label: '虚拟试甲体验', to: '/loading' },
  },
  {
    key: 'culture',
    label: '非遗纹样',
    image: asset('products/products-tab-heritage-pattern.jpg'),
    heading: '湖湘原创 IP 矩阵,深度挖掘湖湘本土非遗文化资源,对传统纹样解构再创作。每款纹样附带故事卡,呈现历史渊源与文化内涵,一饰一故事,打造独一无二的美甲穿搭文化。',
    adjusts: ['湖湘非遗纹样', '城市地标IP', '传统色系', '纹样再创作', '故事卡', '版权登记'],
    cta: { label: '非遗纹样库浏览', to: '/loading' },
  },
  {
    key: 'handprofile',
    label: '手部建档',
    image: asset('products/products-tab-hand-profile.jpg'),
    heading: 'AI 识别手型、肤色与甲面弧度,精准适配尺寸、千人千色;拍摄引导上传左右手照片,建立专属指甲条件档案,系统越用越懂你的个性化推荐。',
    adjusts: [
      '手型识别',
      '肤色检测',
      '甲面弧度',
      '测量模式(快速/高精度±1mm/手动微调)',
      '尺寸适配',
      '到店测量',
      '个性化推荐',
    ],
    cta: { label: '手部建档体验', to: '/loading' },
  },
  {
    key: 'carving',
    label: '3D微雕',
    image: asset('products/products-tab-micro-carving.jpg'),
    heading: '微米级 3D 微雕打印精准还原复杂非遗肌理,让每一件饰品都具备立体浮雕质感。结合个性化柔性量产,解决传统手工模式打样周期长、尺寸适配难的核心痛点,兼顾艺术观赏性与产品稀缺属性。',
    adjusts: ['微米级还原', '非遗肌理', '柔性量产', '手工修饰'],
    cta: { label: '3D微雕工艺鉴赏', to: '/loading' },
  },
  {
    key: 'fullset',
    label: '成套搭配',
    image: asset('products/products-tab-matching-set.jpg'),
    heading: '「甲+饰」完整产品矩阵,同一纹样一物多戴,可拓展为美甲戒指、耳链、项链、手链,风格统一、叙事完整。定制 ¥299、系列 ¥499、DIY ¥99、平价 ¥59 阶梯式定价,引流款获客、高定款创利,兼顾悦己与礼赠需求,从「价格敏感」走向「价值敏感」。',
    adjusts: ['定制 ¥299', '平价 ¥59', '系列 ¥499', 'DIY ¥99'],
    cta: { label: '成套搭配方案浏览', to: '/loading' },
  },
  {
    key: 'copyright',
    label: '版权合规',
    image: asset('products/products-tab-copyright.png'),
    heading: '每张设计图记录完整来源与版权状态,AI 生成 + 人工审核双保险,未通过审核的设计不进入款式资产库。非遗元素均取得正式授权并完成版权登记,从源头规避版权风险,100% 版权合规,让每一件饰品的故事都可溯源。',
    adjusts: ['来源溯源', '版权状态记录', 'AI生成', '人工审核'],
    cta: { label: '了解审核流程', to: '/loading' },
  },
]

// ---------- 商业价值(3 列图标+文字卡,项目计划书 2.3 核心产品卖点) ----------
export const valueCards = [
  {
    title: 'AI赋能零撞款',
    body: 'AI 生成设计搭配千人千面定制模式,从设计源头解决市面款式同质化问题。',
    image: asset('products/products-value-ai-design.svg'),
  },
  {
    title: '主打情绪经济价值',
    body: '围绕 Z 世代情绪消费需求,产品输出个人风格、文化共鸣与身份认同。',
    image: asset('products/products-value-emotion.svg'),
  },
  {
    title: '一物多戴创新设计',
    body: '统一纹样可拓展为戒指、耳链、项链、手链多种饰品形态,提升产品复用价值。',
    image: asset('products/products-value-multi-wear.svg'),
  },
]

// ---------- 技术优势(3 张卡,PPT 技术创新页三大标签) ----------
export const advantages = [
  { title: 'AI智能建模', body: '解析湖湘非遗传统图案,自然语言生成、一键改款、分钟级出图。' },
  { title: '微米级3D微雕', body: '微米级精准还原复杂非遗肌理,支持小批量个性化柔性量产。' },
  { title: '手部档案数据', body: 'AI 识别手型、肤色与甲面弧度,精准适配尺寸,千人千色。' },
]

// ---------- 顶部 CTA(浅灰 #F2F2F2 背景,左图右文) ----------
export const topCta = {
  title: '立即为您的指尖换上\n湖湘非遗纹样',
  desc: '',
  image: asset('products/products-cta-visual.jpg'),
  features: [
    '10000+ 项自主 IP 非遗纹样库',
    'AR 实时试戴,先看后买',
    'AI 肤色检测 + 千人千面智能推荐',
  ],
  ctas: [
    { label: '注册并开启 AI 定制', to: '/loading', variant: 'accent' as const },
    { label: '了解产品与价格', to: '/loading', variant: 'outline' as const },
  ],
}

// ---------- 产品系列(PPT 价格区隔页:阶梯式定价 59-499) ----------
export const platforms = [
  { name: '定制系列 ¥299', image: asset('products/products-platform-custom.jpg'), cta: '立即定制', to: '/loading' },
  { name: '平价系列 ¥59', image: asset('products/products-platform-budget.jpg'), cta: '在线选购', to: '/loading' },
  { name: '成套系列 ¥499', image: asset('products/products-platform-bundle.jpg'), cta: '浏览套装', to: '/loading' },
  { name: 'DIY 体验 ¥99', image: asset('products/products-platform-diy.jpg'), cta: '预约体验', to: '/loading' },
]

// ---------- 运营现状与成果(PPT 运营现状页:10000项 / 8万 / 6次) ----------
import type { SuccessStoryItem } from '@/api/types'

export const stories: SuccessStoryItem[] = [
  {
    id: 'ip-db',
    metric: 10000,
    metricSuffix: '项',
    metricLabel: '自主IP全量数据库',
    quote: '团队摒弃传统美甲低效手工与同质化贴图,自主研发 AI 设计平台,实现湖湘非遗纹样的精准还原与个性化柔性量产。',
    author: '指尖湘韵团队',
    authorTitle: '技术创新',
    cover: asset('products/products-story-database.jpg'),
    to: '/loading',
    category: '核心数据',
  },
  {
    id: 'orders',
    metric: 8,
    metricSuffix: '万',
    metricLabel: '企业意向订单',
    quote: '以专利技术筑壁垒,实际订单验市场,已与 2 家企业签订意向订单。',
    author: '项目运营团队',
    authorTitle: '运营现状',
    cover: asset('products/products-story-orders.jpg'),
    to: '/loading',
    category: '对外合作',
  },
  {
    id: 'charity',
    metric: 6,
    metricSuffix: '次',
    metricLabel: '非遗传承公益活动',
    quote: '在学校大力支持下共开展 6 次公益活动,让湖湘非遗文化从指尖走向大众。',
    author: '公益传承小组',
    authorTitle: '社会价值',
    cover: asset('products/products-story-charity.jpg'),
    to: '/loading',
    category: '公益活动',
  },
]

// ---------- 底部 CTA(全站公共组件 CtaSection,文案与首页同款) ----------
export const bottomCta = {
  title: '买一套甲饰，传一段湘韵',
  desc: '联系我们，获取专属定制方案与 B 端合作资料',
  buttons: [
    { label: '联系我们', to: '/loading', variant: 'accent' as const },
    { label: 'AI 定制体验', to: '/loading', variant: 'outline' as const },
  ],
}
