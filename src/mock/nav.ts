// =============================================================
// 跨页共享导航数据 —— 框架负责人维护
// 依据技术方案:
//   §7  AppHeader / AppFooter 无 props,内部读配置生成导航
//   §10 跨页共享数据(成功案例、新闻、导航配置)放 src/mock/
// ★ 栏目文案已按"指尖湘韵"品牌改写;两层结构与分组层级保持不变
// ★ 页头暂无真实落地页的条目统一指向全站加载页 /loading;
//   页脚链接按需求保持纯文字不可点(to 仅占位,不参与渲染)
// =============================================================

export interface NavLink {
  label: string
  to: string
  external?: boolean
}

export interface NavColumn {
  title?: string
  links: NavLink[]
}

export interface HeaderMenu {
  label: string
  /** 有 columns 则为下拉菜单;否则直接跳 to */
  to?: string
  external?: boolean
  desc?: string
  columns?: NavColumn[]
}

/** 第一行右侧:关于我们 / 登录 / 语言 / 搜索占位 */
export const topLinks = {
  ir: { label: '关于我们', to: '/loading' } as NavLink,
  signIn: { label: '登录', to: '/loading' },
  language: '简体中文',
  searchPlaceholder: '搜索非遗纹样',
}

/** 第二行主菜单 */
export const headerMenus: HeaderMenu[] = [
  {
    label: '品牌故事',
    to: '/loading',
    desc: '指尖湘韵立足湖湘非遗，以穿戴甲为载体，把湘绣、剪纸、女书、醴陵瓷等纹样经 AI 与 3D 微雕转译为可穿戴的日常美学。',
    columns: [
      {
        title: '品牌立意',
        links: [
          { label: '非遗活态传承', to: '/loading' },
          { label: '湖湘文化根源', to: '/loading' },
          { label: '品牌标语', to: '/loading' },
          { label: '创始团队', to: '/loading' },
          { label: '荣誉与成果', to: '/loading' },
        ],
      },
      {
        title: '湖湘非遗',
        links: [
          { label: '湘绣', to: '/loading' },
          { label: '湖南剪纸', to: '/loading' },
          { label: '女书', to: '/loading' },
          { label: '醴陵瓷', to: '/loading' },
          { label: '石鼓油纸伞', to: '/loading' },
          { label: '土家织锦', to: '/loading' },
        ],
      },
      {
        title: '原创 IP 形象',
        links: [
          { label: '窑湾湾小记', to: '/loading' },
          { label: '伞小湘', to: '/loading' },
          { label: '楼小湘', to: '/loading' },
          { label: '剪小湘', to: '/loading' },
        ],
      },
      {
        title: '知识产权',
        links: [
          { label: '发明专利 3 项', to: '/loading' },
          { label: '软件著作权 4 项', to: '/loading' },
          { label: '省级论文 1 篇', to: '/loading' },
        ],
      },
    ],
  },
  {
    label: '非遗系列',
    to: '/loading',
    desc: '非遗、城市 IP、校园文化与私人定制等多个主题系列，一饰一文化，一物多戴。',
    columns: [
      {
        title: '主题系列',
        links: [
          { label: '非遗系列', to: '/loading' },
          { label: '城市 IP 系列', to: '/loading' },
          { label: '校园文化系列', to: '/loading' },
          { label: '十二生肖系列', to: '/loading' },
          { label: '中国结系列', to: '/loading' },
          { label: '私人定制', to: '/loading' },
        ],
      },
      {
        title: '成套配饰',
        links: [
          { label: '美甲戒指', to: '/loading' },
          { label: '耳链', to: '/loading' },
          { label: '项链', to: '/loading' },
          { label: '手链', to: '/loading' },
        ],
      },
    ],
  },
  {
    label: '智能定制',
    to: '/loading',
    desc: '手部 3D 建档、AI 尺寸测量与生成式 AI 纹样设计，做零撞款的日常可穿戴定制甲。',
    columns: [
      {
        title: '定制流程',
        links: [
          { label: '手部 3D 建档', to: '/loading' },
          { label: 'AI 尺寸测量', to: '/loading' },
          { label: 'AI 纹样设计', to: '/loading' },
          { label: '微米级 3D 打印', to: '/loading' },
          { label: '激光雕刻', to: '/loading' },
        ],
      },
      {
        title: '技术支撑',
        links: [
          { label: '生成式 AI 纹样建模', to: '/loading' },
          { label: 'CAD 设计协同', to: '/loading' },
          { label: '设计提效 70%', to: '/loading' },
          { label: '打样周期缩短 70%', to: '/loading' },
        ],
      },
    ],
  },
  {
    label: '数字体验',
    to: '/loading',
    desc: 'AR 虚拟试戴、非遗数字展馆与 AI 手型肤色推荐，让指尖选购所见即所得。',
    columns: [
      {
        title: '数字工具',
        links: [
          { label: 'AR 虚拟试戴', to: '/loading' },
          { label: '非遗数字展馆(小程序)', to: '/loading' },
          { label: 'AI 手型与肤色推荐', to: '/loading' },
          { label: 'AI 设计平台', to: '/loading' },
          { label: 'B 端设计工具', to: '/loading' },
        ],
      },
    ],
  },
  { label: '产品功能', to: '/products' },
  { label: '企业方案', to: '/business' },
  { label: '会员方案', to: '/membership' },
]

/** 页脚六大栏 */
export const footerColumns: NavColumn[] = [
  {
    title: '非遗系列',
    links: [
      { label: '湘绣纹样', to: '/home' },
      { label: '湖南剪纸', to: '/home' },
      { label: '女书', to: '/home' },
      { label: '醴陵瓷', to: '/home' },
      { label: '石鼓油纸伞', to: '/home' },
      { label: '土家织锦', to: '/home' },
      { label: '城市 IP 系列', to: '/home' },
      { label: '十二生肖系列', to: '/home' },
      { label: '中国结系列', to: '/home' },
      { label: '私人定制', to: '/home' },
    ],
  },
  {
    title: '智能定制',
    links: [
      { label: '手部 3D 建档', to: '/home' },
      { label: 'AI 尺寸测量', to: '/home' },
      { label: 'AI 纹样设计', to: '/home' },
      { label: '微米级 3D 打印', to: '/home' },
      { label: '激光雕刻', to: '/home' },
    ],
  },
  {
    title: '数字体验',
    links: [
      { label: 'AR 虚拟试戴', to: '/home' },
      { label: '非遗数字展馆', to: '/home' },
      { label: 'AI 手型与肤色推荐', to: '/home' },
      { label: 'AI 设计平台', to: '/home' },
    ],
  },
  {
    title: '品牌',
    links: [
      { label: '关于指尖湘韵', to: '/home' },
      { label: '新闻动态', to: '/home' },
      { label: '荣誉与成果', to: '/home' },
      { label: '原创 IP 形象', to: '/home' },
      { label: '团队成员', to: '/home' },
      { label: '联系我们', to: '/home' },
    ],
  },
  {
    title: '合作与资源',
    links: [
      { label: '文旅合作', to: '/home' },
      { label: '企业礼品定制', to: '/home' },
      { label: '校园文化合作', to: '/home' },
      { label: '门店合作', to: '/home' },
      { label: '会员方案', to: '/home' },
      { label: 'B 端设计工具', to: '/home' },
    ],
  },
  {
    title: '支持',
    links: [
      { label: '常见问题解答', to: '/home' },
      { label: '资料中心', to: '/home' },
      { label: '服务条款', to: '/home' },
      { label: '隐私条款', to: '/home' },
    ],
  },
]

// ★ 地址 / 邮编 / 电话 / 备案号留空:项目资料中未提供,
//   且不得沿用原参考站(玩美商贸)的他人备案与联系方式,待品牌方补充
export const footerCompany = {
  copyright: '2026 © 指尖湘韵 版权所有',
  company: '指尖湘韵 · Z 世代智绘指尖品牌活态传承计划',
  address: '',
  zip: '',
  phone: '',
  icp: '',
}
