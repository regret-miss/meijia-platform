// =============================================================
// 全站共享数据类型(组件契约)—— 框架负责人维护
// 后端接入后 src/api/ 直接复用这些类型
// =============================================================

// ---------- 内容数据 ----------
export interface NewsItem {
  id: string
  cover: string
  tag: string
  date: string
  title: string
  to: string
}

export interface SuccessStoryItem {
  id: string
  metric: number
  metricDecimals?: number
  metricSuffix?: string
  metricLabel: string
  quote: string
  author: string
  authorTitle: string
  /** 客户品牌名(卡片上展示) */
  brand?: string
  /** 客户品牌 logo(卡片上展示) */
  brandLogo?: string
  cover: string
  to: string
  category?: string
}

export interface TeamMemberItem {
  id: string
  /** 姓名(卡片中部大字展示) */
  name: string
  /** 职位 */
  role: string
  /** 一句话标签(卡片中部的描边小标签) */
  tag?: string
  /** 自我介绍(卡片右侧长文) */
  intro: string
  /** 成员照片;未上传素材时传空串,组件显示占位 */
  photo: string
}

export interface PlanItem {
  id: string
  name: string
  price: number
  period: string
  desc?: string
  features: string[]
  recommended?: boolean
}

// ---------- 组件契约类型 ----------
export interface HeroCta {
  label: string
  to: string
  variant?: 'primary' | 'accent' | 'outline'
}

export interface HeroSlide {
  image: string
  /** 背景视频(参考站 Image/Video Banner 屏),有则优先播放,image 作为 poster 降级 */
  video?: string
  eyebrow?: string
  /** 主标题,可用 \n 强制换行(参考站多屏为两行标题) */
  title: string
  subtitle?: string
  ctas?: HeroCta[]
  /** 参考站各屏右侧视觉类型:普通图 / 上妆前后 / 珠宝 SVG 拼合 / 眼镜 PNG 拼合 */
  layer?: 'image' | 'makeup' | 'jewelry' | 'eyewear'
  /** 该屏需要用到的附加素材(上妆前图 / 眼镜背景与镜框) */
  assets?: string[]
  /** 纯文字标签(如上妆前·上妆后) */
  chips?: string[]
  /** 带图标的标签(如珠宝四品类:耳环/戒指/手表/手链饰品) */
  chipIcons?: { label: string; icon: string }[]
  /** 角标文字(如 ISO 27001 认证) */
  badge?: string
  /** 右侧辅助提示卡(眼镜屏:想要尝试3D眼镜服务?) */
  note?: { title: string; desc: string }
}

export interface CtaButton {
  label: string
  to: string
  variant?: 'primary' | 'accent' | 'outline'
}

export interface FaqItem {
  q: string
  a: string
}
