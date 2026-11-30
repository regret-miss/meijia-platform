// =============================================================
// 跨页共享 Mock 数据 —— 框架负责人维护(内容可由产品补充)
// 图片路径通过 asset() 解析;未上传素材时返回空串,LazyImage 显示占位
//
// ★ 内容来源:指尖湘韵项目资料(docx / pptx),数字均为资料原文数据
//   · 成功案例区块原为"客户证言"结构,因资料中无合作方评价原话,
//     现调整为品牌真实里程碑:指标用真实数据,引语用品牌自身原话,
//     署名为品牌本身而非具名个人,不伪造第三方证言
//   · 配图(cover)已替换为品牌自有产品图(2026-10,common-story-*.jpg);
//     品牌 Logo 仍为通用占位,待品牌 Logo 素材到位后替换
// ★ 本文件目前仅被 views/home 引用
// =============================================================
import { asset } from '@/utils/assets'
import type { SuccessStoryItem } from '@/api/types'

// 首页成功案例(现为品牌里程碑):数字取自项目资料
export const mockStories: SuccessStoryItem[] = [
  {
    id: 'craft-efficiency',
    metric: 70,
    metricSuffix: '%',
    metricLabel: 'AI 纹样设计提效',
    quote: '不做最便宜的美甲，做唯一「有手部档案、有真实非遗工艺、有湖湘 IP」的日常可穿戴定制甲。',
    author: '指尖湘韵',
    authorTitle: '品牌主张',
    brand: '指尖湘韵',
    cover: asset('common/stories/common-story-ai-custom.jpg'),
    brandLogo: asset('common/brand/common-logo-mark.png'),
    to: '/loading',
    category: 'AI 智能定制',
  },
  {
    id: 'heritage-library',
    metric: 6824,
    metricSuffix: '项',
    metricLabel: '湖湘四级非遗纹样库',
    quote: '打破非遗静态展馆的局限，让湘绣、剪纸、女书、醴陵瓷以可穿戴、可传播的方式实现活态传承。',
    author: '指尖湘韵',
    authorTitle: '项目立意',
    brand: '指尖湘韵',
    cover: asset('common/stories/common-story-heritage.jpg'),
    brandLogo: asset('common/brand/common-logo-mark.png'),
    to: '/loading',
    category: '非遗活态传承',
  },
  {
    id: 'early-users',
    metric: 200,
    metricSuffix: '名',
    metricLabel: '早期校内外客户',
    quote: '面向 Z 世代青年群体，打造集个性化穿戴定制、数字美学服务、文化 IP 共创于一体的原创美学品牌。',
    author: '指尖湘韵',
    authorTitle: '品牌定位',
    brand: '指尖湘韵',
    cover: asset('common/stories/common-story-early-users.jpg'),
    brandLogo: asset('common/brand/common-logo-mark.png'),
    to: '/loading',
    category: '用户验证',
  },
  {
    id: 'ip-portfolio',
    metric: 3,
    metricSuffix: '项',
    metricLabel: '发明专利（另有软著 4 项）',
    quote: '生成式 AI 纹样建模、CAD 与微米级 3D 打印协同，把湖湘纹样转译成可量产的指尖微雕艺术。',
    author: '指尖湘韵',
    authorTitle: '原创技术',
    brand: '指尖湘韵',
    cover: asset('common/stories/common-story-ip.jpg'),
    brandLogo: asset('common/brand/common-logo-mark.png'),
    to: '/loading',
    category: '自主知识产权',
  },
  {
    id: 'community',
    metric: 106,
    metricSuffix: '人',
    metricLabel: '微信售后社群用户',
    quote: '零撞款的中国情绪指尖穿搭品牌，一物多戴，一饰一文化。',
    author: '指尖湘韵',
    authorTitle: '品牌主张',
    brand: '指尖湘韵',
    cover: asset('common/stories/common-story-community.jpg'),
    brandLogo: asset('common/brand/common-logo-mark.png'),
    to: '/loading',
    category: '用户运营',
  },
  {
    id: 'b2b-channel',
    metric: 1,
    metricSuffix: '家',
    metricLabel: '已签约线下门店',
    quote: '为中小美甲商户与门店提供 AI 设计工具、成套配饰与供应链支持，另与 2 家企业达成意向订单。',
    author: '指尖湘韵',
    authorTitle: 'B 端合作',
    brand: '指尖湘韵',
    cover: asset('common/stories/common-story-b2b.jpg'),
    brandLogo: asset('common/brand/common-logo-mark.png'),
    to: '/loading',
    category: '渠道落地',
  },
]