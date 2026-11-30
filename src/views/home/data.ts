// =============================================================
// 首页私有数据 —— ★ 唯一维护人:stt
// 文案与图片路径集中在这里,组件只消费,方便后期整体替换
// 素材命名规范:{页面}-{区块}-{描述}.{ext}(全小写 kebab-case)
//
// ★ 文案来源(指尖湘韵项目资料,均已逐条核对原文):
//   指尖湘韵-Z世代智绘指尖品牌活态传承计划.docx
//   2025年金种子杯大学生创业大赛商业计划书.docx
//   指尖湘韵-基于智能指尖微型雕塑IP品牌活态传承计划.pptx
//   指尖湘韵.pptx
//   · 品牌标语「以层叠指尖,以心传韵」为资料原话
//   · 6824 项湖南四级非遗、设计提效 70%、打样周期缩短 70%、
//     专利 3 项、软著 4 项、省级论文 1 篇、已签约门店 1 家
//     等数字均取自上述资料
// ★ 图片已替换为品牌自有素材(2026-10,来源:品牌产品图/PPT);
//   Hero 轮播配图按需求保持不变,仍沿用参考站素材
// =============================================================
import { asset } from '@/utils/assets'
import type { HeroSlide, TeamMemberItem } from '@/api/types'

const CDN = 'https://bcw-media.s3.ap-northeast-1.amazonaws.com/strapi/assets'

// ---------- 1. Hero 轮播(6 屏;仅替换文案,结构/动画/图片/跳转保持不变)----------
export const heroSlides: HeroSlide[] = [
  {
    image: asset('home/home-hero-skin.jpg'),
    video: `${CDN}/b2b_home_skin_esst_desktop.mp4`,
    title: '湖湘非遗\n智绘指尖',
    subtitle: '以穿戴甲为载体，把湘绣、剪纸、女书、醴陵瓷等湖湘非遗纹样，经 AI 与 3D 微雕转译为可穿戴的日常美学。',
    ctas: [
      { label: '探索非遗纹样', to: '/loading', variant: 'accent' },
      { label: '进入非遗数字展馆', to: '/loading', variant: 'outline' },
    ],
  },
  {
    image: asset('home/home-hero-makeup-02.jpg'),
    assets: [asset('home/home-hero-makeup-01.jpg')],
    layer: 'makeup',
    title: 'AI 智能定制指尖',
    subtitle: '生成式 AI 纹样设计与微米级 3D 打印，为每一只手建立专属手部档案，做零撞款的日常可穿戴定制甲。',
    badge: '零撞款的中国情绪指尖穿搭品牌',
    chips: ['定制前', '定制后'],
    ctas: [
      { label: '了解智能定制', to: '/loading', variant: 'outline' },
      { label: '在线 AI 定制', to: '/loading', variant: 'accent' },
    ],
  },
  {
    image: asset('home/home-hero-hair.jpg'),
    video: `${CDN}/b2b_home_hairstyle_esst_desktop.mp4`,
    title: '非遗纹样 × 指尖微雕',
    subtitle:
      '湖南四级非遗共 6824 项，我们把湘绣、剪纸、女书、醴陵瓷、石鼓油纸伞、土家织锦的纹样，转译成指尖上的微雕艺术。',
    ctas: [
      { label: '查看非遗系列', to: '/loading', variant: 'accent' },
      { label: '联系我们', to: '/loading', variant: 'outline' },
    ],
  },
  {
    image: asset('home/home-solution-enterprise.png'),
    layer: 'jewelry',
    chipIcons: [
      { label: '戒指', icon: asset('home/home-hero-jewel-earrings.svg') },
      { label: '耳链', icon: asset('home/home-hero-jewel-ring.svg') },
      { label: '项链', icon: asset('home/home-hero-jewel-watch.svg') },
      { label: '手链', icon: asset('home/home-hero-jewel-bracelet.svg') },
    ],
    title: '一物多戴 成套配饰',
    subtitle: '非遗纹样从甲面延展至戒指、耳链、项链与手链，一饰一文化，一物多戴。',
    ctas: [
      { label: '联系我们', to: '/loading', variant: 'accent' },
      { label: '在线体验', to: '/loading', variant: 'outline' },
    ],
  },
  {
    image: asset('home/home-hero-eyewear-model.jpg'),
    assets: [
      asset('home/home-hero-eyewear-bg.png'),
      asset('home/home-hero-eyewear-01.png'),
      asset('home/home-hero-eyewear-02.png'),
      asset('home/home-hero-eyewear-03.png'),
    ],
    layer: 'eyewear',
    title: 'AR\n实时虚拟试戴',
    subtitle: 'AR 与 3D 试戴技术结合 AI 手型、肤色推荐，下单前就能看到上手效果，让指尖选购所见即所得。',
    note: { title: '想先看看上手效果？', desc: '进入非遗数字展馆体验 AR 试戴' },
    ctas: [
      { label: '了解更多', to: '/loading', variant: 'outline' },
      { label: '在线试戴', to: '/loading', variant: 'accent' },
    ],
  },
  {
    image: asset('home/home-hero-shade.jpg'),
    video: `${CDN}/b2b_home_shade_esst_desktop.mp4`,
    title: 'AI 手型与肤色分析',
    subtitle: '手部 3D 建档与 AI 尺寸测量（目标 ±1mm），结合肤色智能推荐专属甲型与色号。',
    ctas: [
      { label: '了解更多', to: '/loading', variant: 'outline' },
      { label: '在线体验', to: '/loading', variant: 'accent' },
    ],
  },
]

// ---------- 2. 三大核心能力(非遗 / 定制 / 数字)----------
// ★ 配图已替换为品牌自有产品图(2026-10,src/assets/home/)
export const aiSolutions = [
  {
    image: asset('home/home-feature-heritage.jpg'),
    title: '湖湘非遗',
    desc: '湘绣、剪纸、女书、醴陵瓷、石鼓油纸伞、土家织锦等湖湘非遗纹样，经 AI 转译为可穿戴的指尖美学。',
    to: '/loading',
  },
  {
    image: asset('home/home-feature-custom.jpg'),
    title: '智能定制',
    desc: '手部 3D 建档与 AI 尺寸测量（目标 ±1mm），生成式 AI 纹样设计，设计提效 70%、打样周期缩短 70%。',
    to: '/loading',
  },
  {
    image: asset('home/home-feature-digital.jpg'),
    title: '数字体验',
    desc: 'AR/3D 虚拟试戴、微信小程序非遗数字展馆、AI 手型与肤色推荐，让指尖选购所见即所得。',
    to: '/loading',
  },
]

// ---------- 3. 合作入口(B 端定制合作 / C 端个性定制)----------
// ★ 配图已替换为品牌自有产品图(2026-10,src/assets/home/)
export const solutionEntries = [
  {
    image: asset('home/home-audience-b2b.jpg'),
    title: 'B 端定制合作',
    desc: '面向文旅与企业商户，开放湖湘文化资源库使用权与手部 3D 档案，提供高端用户信息，并依托校企合作的海外电商平台资源拓展渠道。企业端产品采用数据定制年费制度（2000 元/年），资产库数据量近万套，风格覆盖全、精度足够高、原创且新颖；目前已与 2 家企业签订意向订单。',
    to: '/loading',
  },
  {
    image: asset('home/home-audience-b2c.jpg'),
    title: 'C 端个性定制',
    desc: 'C 端小程序提供 AI 美甲定制与 AR 试戴服务：依托智能视觉识别建立手部档案，用户可口述美甲灵感，使用日常语言描述款式、甲形与使用场景，AI 自动生成结构化设计方案；也可上传手部照片，AI 精准定位甲面并局部重绘，直观预览美甲上甲效果。平台配套 AI 设计台、线下 DIY 体验以及定制化生产链路，打造专属美甲产品，同时安排售后专员跟进用户反馈。',
    to: '/loading',
  },
]

// ---------- 4. 团队成员(版式对齐参考站案例轮播:一屏一张横向大卡)----------
// ★ 照片已就位:src/assets/home/home-team-member-01.jpg ~ -06.jpg(保持原图尺寸与比例)
//   name / role / tag / intro 已为成员真实内容,intro 统一为「专业背景 → 项目职责能力 → 荣誉」结构
//   ★ 名字对齐:2 字名「龙　娇」中的空格为全角空格(U+3000),用于补齐至 3 字宽,与其余 3 字名同宽
export const teamMembers: TeamMemberItem[] = [
  {
    id: 'member-01',
    name: '龙　娇',
    role: '产品设计经理',
    tag: '深耕湖湘非遗文创，主导 IP 挖掘落地，牵头打造万楼、湖南剪纸系列文创',
    intro: '环境设计专业，主导项目整体的文化IP挖掘、文创产品设计与落地运营，深耕湖湘非遗与城市地标文创赛道，美甲制作技术娴熟，曾获金种子创新创业项目立项、黄炎培职业教育创新创业大赛校级一等奖，牵头完成万楼、湖南剪纸两大系列文创产品的创作。',
    photo: asset('home/home-team-member-01.jpg'),
  },
  {
    id: 'member-02',
    name: '樊栩园',
    role: '人资经理',
    tag: '主导指尖湘韵视觉设计，深耕湖湘非遗文创跨界创新',
    intro: '数字动画专业，擅长视觉符号提炼、品牌形象与文创可视化设计。本项目主导「指尖湘韵」品牌视觉、非遗纹样再创作与美甲文创设计，探索湖湘非遗与青年时尚载体的跨界创新。曾获院内职业生涯规划大赛一等奖，闯入校级创新创业大赛，获校级优秀学生干部。',
    photo: asset('home/home-team-member-02.jpg'),
  },
  {
    id: 'member-03',
    name: '朱凯权',
    role: '视觉创意经理',
    tag: '擅长三维建模，手部模型搭建与视觉风格把控',
    intro: '数字动画专业，熟练使用Maya、ZBrush等软件，擅长三维建模、角色与场景设计。本项目负责手部模型搭建与视觉风格把控，善于将非遗文化融入动画创意创作，可高效完成文创与动画相关任务。曾获省级美术比赛一等奖，并获评优秀共青团员等荣誉。',
    photo: asset('home/home-team-member-03.jpg'),
  },
  {
    id: 'member-04',
    name: '杨唐琳',
    role: '营销经理',
    tag: '兼具艺术创作与市场研判能力，深耕市场调研，协同产出视觉创意物料',
    intro: '环境艺术设计专业，具备艺术审美与图文处理能力，掌握剪辑、PS基础操作。本项目深耕市场调研，协同产出视觉创意物料，兼具艺术创作与市场研判能力，具备文创实践与团队协作经验。曾参与创青春微电影大赛，获市级、县级手绘绘画与写作类赛事奖项。',
    photo: asset('home/home-team-member-04.jpg'),
  },
  {
    // 05 为实景写真照(非证件照),按需求一并放入团队轮播
    id: 'member-05',
    name: '欧阳舒窈',
    role: '文创设计师',
    tag: '深耕湖湘非遗文创转化，擅长地域IP发掘与项目全流程统筹，揽获多项设计创业赛事荣誉。',
    intro: '环境设计专业，深耕湖湘非遗文创设计研究，具备文化IP挖掘与文创产品设计能力。本项目负责地域IP发掘与项目全流程统筹，善于将地域文化内涵融入产品设计。曾获黄炎培职业教育奖创业规划大赛一等奖、全国高校数字艺术设计大赛湖南赛区三等奖。',
    photo: asset('home/home-team-member-05.jpg'),
  },
  {
    id: 'member-06',
    name: '陈宇昕',
    role: '首席品牌官',
    tag: '精通设计可视化与文创调研，依托多项赛事积淀，赋能项目成果系统化呈现',
    intro: '环境艺术设计专业，具备非遗美学创新思维与艺术审美能力，熟练使用专业设计软件。本项目负责可视化PPT体系策划、视觉排版与非遗素材调研，助力成果系统化呈现。曾获省级漫画大赛金奖、市级黄炎培创业规划优胜奖、全国青少年写作比赛金银铜奖。',
    photo: asset('home/home-team-member-06.jpg'),
  },
]

// ---------- 5. 底部 CTA ----------
export const bottomCta = {
  title: '买一套甲饰，传一段湘韵',
  desc: '联系我们，获取专属定制方案与 B 端合作资料',
  buttons: [
    { label: '联系我们', to: '/loading', variant: 'accent' as const },
    { label: 'AI 定制体验', to: '/loading', variant: 'outline' as const },
  ],
}