// =============================================================
// B 端企业方案介绍页(/business)数据 —— ★ 唯一维护人:lqy
// 版式框架 1:1 复刻 perfectcorp.com/zh-cn/business/solutions/enterprise
// 文案依据《项目计划书 2 版》改写为「指尖湘韵」湖湘非遗 AI 定制美甲 B 端方案
// 内容图已按文档 8.2 命名规范替换为项目适配图(assets/business/business-block-*.jpg)
// =============================================================

/** 参考站装饰底图(中性斜切几何,与主题无关,保留) */
const IMG = (name: string) =>
  new URL(`../../assets/business/enterprise/${name}`, import.meta.url).href

/** 项目图(来自《指尖湘韵(2026)》路演 deck,assets/business/ 下) */
const GEN = (name: string) => new URL(`../../assets/business/${name}.jpg`, import.meta.url).href

/** 单个解决方案图文块 */
export interface SolutionBlock {
  id: string
  title: string
  /** 正文,多段 */
  desc: string[]
  image: string
  to: string
}

/** 穿插的 CTA 横幅 */
export interface CtaBanner {
  title: string
  desc: string
  button: { label: string; to: string }
}

/** 一个分类分组 */
export interface SolutionCategory {
  /** 锚点 id,用于吸顶导航定位 */
  id: string
  /** 分类名(导航/药丸/标题) */
  name: string
  /** 分类标语第一行(右侧大字) */
  tagline: string
  /** 分类标语第二行(可选) */
  taglineSub?: string
  /** 区块底色:白 / 灰 */
  gray: boolean
  /** 区块装饰背景图 URL(参考站斜切装饰原图,可为空) */
  deco?: string[]
  blocks: SolutionBlock[]
  /** 该分类之后紧跟的 CTA 横幅(可选) */
  cta?: CtaBanner
}

export const hero = {
  /** 整张背景图(左侧留白放文字,右侧为产品图拼贴) */
  image: GEN('business-hero-poster'),
  title: '湖湘非遗 AI 指尖定制解决方案',
  subtitle: '以 AI 定制设计与非遗微雕工艺,为美甲门店与品牌打造零撞款的中国情绪指尖穿搭平台',
}

/** CTA 横幅背景(项目 deck 产品场景图,深色遮罩由样式叠加) */
export const CTA_BG = GEN('business-cta-banner')

export const categories: SolutionCategory[] = [
  {
    id: 'culture-ip',
    name: '湖湘非遗IP',
    tagline: '以湖湘非遗为内容内核',
    taglineSub: '打造零撞款的中国情绪指尖穿搭品牌',
    gray: false,
    deco: [IMG('enterprise_bg_2_9cfe19d203.png'), IMG('enterprise_bg_3_016d9b3663.png')],
    blocks: [
      {
        id: 'pattern-library',
        title: '非遗纹样资产库',
        desc: [
          '实地走访湖湘非遗原生场景,调研湘绣、湘瓷、剪纸、油纸伞等本土非遗项目,梳理纹样的历史渊源与民俗寓意,将传统纹样与现代指尖美学深度结合,形成差异化设计语汇。',
          '借助 CAD 计算机辅助设计完成纹样数字化、参数化处理,建立纹样元数据与授权标签,搭建可复用、可迭代、可持续扩充的项目自有非遗纹样资产库,为 AI 生成式设计提供素材底座。',
        ],
        image: GEN('business-block-pattern-library'),
        to: `/business/solutions/pattern-library`,
      },
      {
        id: 'story-card',
        title: '文化故事卡',
        desc: [
          '每一款产品背后承载对应的非遗民俗故事,附带历史渊源、文化内涵与设计灵感,让消费者在购买与佩戴中自然接触湖湘文化,让指尖饰品成为湖湘非遗活态传承的载体。',
          '故事卡随订单同步交付,支持小程序图文展示与分享传播,既提升产品文化附加值,也为门店提供可直接复用的内容素材。',
        ],
        image: GEN('business-block-story-card'),
        to: `/business/solutions/story-card`,
      },
      {
        id: 'ip-license',
        title: 'IP 授权与存证',
        desc: [
          '与江永县文旅部门、女书文化生态保护实验区管理方签订文创开发合作,获得官方授权与背书,把文化资源转化为自身供应链与内容壁垒。',
          '以版权登记与区块链存证为每一款纹样与生成设计固化权属证据,构筑文化 IP 独占性壁垒,有效防范抄袭与同质化竞争,并为后续授权分账提供依据。',
        ],
        image: GEN('business-block-ip-license'),
        to: `/business/solutions/ip-license`,
      },
    ],
    cta: {
      title: '携手共创湖湘非遗的商业表达',
      desc: '深入了解湖湘非遗矩阵与 IP 授权体系,如何将文化内核转化为可复制、可运营、可传承的指尖美饰产品,帮助你的门店与品牌建立文化识别度。',
      button: { label: '联系我们', to: '/business/contact' },
    },
  },
  {
    id: 'ai-design',
    name: 'AI定制设计',
    tagline: 'AI 生成式设计搭配千人千面定制',
    taglineSub: '从设计源头解决市面款式同质化问题',
    gray: true,
    blocks: [
      {
        id: 'ai-generate',
        title: 'AI 生成式设计与建模',
        desc: [
          '利用生成式 AI 解析非遗传统图案并完成创新生成,消费者依次选择文化元素、甲型、颜色、工艺与风格,系统即时输出多套虚拟设计效果,支持逐层微调与版本对比。',
          'AI 生成结果经人工审核后方可进入款式库;前置设计预览大幅降低实物打样损耗,实现真正的零撞款定制。',
        ],
        image: GEN('business-block-ai-generate'),
        to: `/business/solutions/ai-generate`,
      },
    ],
  },
  {
    id: 'store-system',
    name: '数字化门店系统',
    tagline: '打通 C 端消费者与 B 端合作商家',
    taglineSub: '构建线上服务闭环',
    gray: false,
    deco: [IMG('enterprise_bg_2_9cfe19d203.png'), IMG('enterprise_bg_3_016d9b3663.png')],
    blocks: [
      {
        id: 'store-base',
        title: '门店经营底座',
        desc: [
          '服务与 SKU 管理、客户与联系人、客户偏好、排班预约、候补、核销与消费记录一体化,为缺乏品牌的个体门店提供开箱即用、可落地的数字化经营能力。',
          '门店无需自建系统团队,开通账号即可使用;经营数据实时沉淀,帮助店主看清客流、复购与产能瓶颈。',
        ],
        image: GEN('business-block-store-base'),
        to: `/business/solutions/store-base`,
      },
      {
        id: 'order-dispatch',
        title: '订单与派单',
        desc: [
          '订单查询、状态时间线与订单快照全程可追溯,系统按美甲师技能标签、实时产能和门店服务范围智能派单,美甲师可接受或拒绝并说明原因。',
          '平台内聊天与改稿确认全流程留痕,沟通记录与订单绑定,纠纷发生时可直接调取完整证据链。',
        ],
        image: GEN('business-block-order-dispatch'),
        to: `/business/solutions/order-dispatch`,
      },
    ],
    cta: {
      title: '心动不如行动!即刻引入非遗美业数字化系统',
      desc: '指尖湘韵客户成功部门将为您讲解,如何用 AI + AR + 非遗 IP 赋能您的门店经营,并分享先行门店的成功经验,帮助品牌更好地落地数字化定制服务。',
      button: { label: '联系我们', to: '/business/contact' },
    },
  },
  {
    id: 'hand-profile',
    name: '手部档案与尺寸',
    tagline: '标准化测量与人工校准',
    taglineSub: '让手部数据沉淀为复购资产',
    gray: true,
    deco: [IMG('enterprise_bg_1_3f4fe4b295.png'), IMG('enterprise_bg_3_016d9b3663.png')],
    blocks: [
      {
        id: 'hand-archive',
        title: '手部档案建档',
        desc: [
          '支持拍摄引导上传、尺寸套件自测与到店测量三种建档方式,服务端自动校验文件类型与尺寸并移除 EXIF 元数据,保护用户隐私。',
          '每次修改生成不可变档案版本与哈希指纹,订单只引用用户已确认的版本,确保生产尺寸可追溯、不可抵赖。',
        ],
        image: GEN('business-block-hand-archive'),
        to: `/business/solutions/hand-archive`,
      },
      {
        id: 'ai-measure',
        title: 'AI 尺寸测量',
        desc: [
          '提供快速、高精度、手动三种测量模式,以 A4 纸或硬币作为参照物标定,配合透视校正算法,工程目标误差控制在 ±1mm。',
          'AI 测量结果仅作为建议展示,用户可逐甲微调并确认后,才会写入订单尺寸档案,避免误测直接进入生产环节。',
        ],
        image: GEN('business-block-ai-measure'),
        to: `/business/solutions/ai-measure`,
      },
      {
        id: 'manual-calibration',
        title: '人工校准复核',
        desc: [
          '门店技师或平台审核员对初版档案进行人工复核,从拍摄质量、轮廓识别与尺寸合理性三方面给出结论,结果分为可生产、需补拍、需重新测量。',
          '复核记录校准人员、时间与责任归属,形成可追溯的质量档案,确保进入生产环节的每份尺寸数据都经过双重确认。',
        ],
        image: GEN('business-block-manual-calibration'),
        to: `/business/solutions/manual-calibration`,
      },
    ],
  },
  {
    id: 'try-on',
    name: '3D/AR试戴体验',
    tagline: '线上沉浸式试戴',
    taglineSub: '让消费者看见、试戴、确认',
    gray: false,
    deco: [IMG('enterprise_bg_2_9cfe19d203.png'), IMG('enterprise_bg_3_016d9b3663.png')],
    blocks: [
      {
        id: '3d-viewer',
        title: '3D 静态展示',
        desc: [
          '基于 Three.js WebGPU/WebGL2 自动回退渲染,支持亮面、磨砂、金属、闪粉、浮雕五类材质实时呈现,复杂场景下 WebGPU 较 WebGL 性能提升约 50%—70%。',
          '甲片模型支持 360° 旋转、缩放与多光照环境预览,消费者可近距离确认纹理细节与工艺效果,再进入下单流程。',
        ],
        image: GEN('business-block-3d-viewer'),
        to: `/business/solutions/3d-viewer`,
      },
      {
        id: 'h5-ar',
        title: 'H5 AR 实时试戴',
        desc: [
          '双轨手部追踪与 L3/L2/L1/L0 四级降级链保障不同机型均可体验,指甲分割模型端侧推理,中高端手机目标帧率 ≥24—30fps。',
          '线上实时模拟佩戴效果,消费者可自由切换甲型、款式与配色,所见即所得,显著降低线上定制的不确定感。',
        ],
        image: GEN('business-block-h5-ar'),
        to: `/business/solutions/h5-ar`,
      },
      {
        id: 'asset-pipeline',
        title: '3D 甲片资产管线',
        desc: [
          '自建 nail-experience-worker 资产管线,将 AI 设计图自动转化为可试戴的 3D 甲片 GLB 模型,支持 standard/lite 双档输出适配不同设备。',
          '管线内置材质映射与拓扑检查,确保批量生成的模型风格统一、面数可控,支撑款式库持续扩充。',
        ],
        image: GEN('business-block-asset-pipeline'),
        to: `/business/solutions/asset-pipeline`,
      },
      {
        id: 'culture-select',
        title: '文化选品浏览',
        desc: [
          '在线浏览已发布、可售、在授权期内的湖湘非遗文化元素,每个元素附带故事卡、纹样来源与授权状态,选品过程透明可查。',
          '未授权或授权过期的素材不能进入可售目录,系统自动拦截并提示,从源头规避版权风险。',
        ],
        image: GEN('business-block-culture-select'),
        to: `/business/solutions/culture-select`,
      },
      {
        id: 'virtual-confirm',
        title: '虚拟预览与用户确认',
        desc: [
          '借助 AR 试戴与 3D 模型预览,消费者在线上即可完成方案确认,落地 C2M 反向定制模式,门店按确认稿生产,减少现场沟通成本。',
          '最终确认后的设计版本不可修改,作为订单设计快照的基础,交付物与确认稿的一致性有据可依。',
        ],
        image: GEN('business-block-virtual-confirm'),
        to: `/business/solutions/virtual-confirm`,
      },
      {
        id: 'fallback',
        title: '拍照试戴兜底',
        desc: [
          '在低兼容环境中自动回退到拍照测量与静态 3D 展示,不强制依赖 AR 能力,确保各类设备均可完成试戴体验。',
          '兜底链路同样支持方案确认与下单,试戴、选款、支付主流程不因设备差异而中断。',
        ],
        image: GEN('business-block-fallback'),
        to: `/business/solutions/fallback`,
      },
    ],
    cta: {
      title: '打造领先市场的非遗指尖试戴体验',
      desc: '以 3D/AR 试戴与 AI 尺寸测量降低线上定制的不确定感,立即联系我们了解更多详细信息。',
      button: { label: '预约演示', to: '/business/contact' },
    },
  },
  {
    id: 'fulfillment',
    name: '美甲师履约网络',
    tagline: '不自建门店',
    taglineSub: '与个体门店共建履约网络',
    gray: true,
    blocks: [
      {
        id: 'platform-fulfillment',
        title: '平台化履约',
        desc: [
          '与缺乏品牌的个体门店签订「品牌输出 + 门店履约」协议,平台提供美甲师认证、技能与产能管理、派单台调度,门店专注服务交付。',
          '以 SOP 操作规范、双重质检与用户评价闭环约束服务一致性,让分散的门店网络输出统一标准的定制体验。',
        ],
        image: GEN('business-block-platform-fulfillment'),
        to: `/business/solutions/platform-fulfillment`,
      },
    ],
  },
  {
    id: 'payment',
    name: '交易与支付',
    tagline: '微信支付与订单快照',
    taglineSub: '保障交易安全可追溯',
    gray: false,
    blocks: [
      {
        id: 'pay-snapshot',
        title: '支付与订单快照',
        desc: [
          '接入微信支付 API v3 Jsapi 支付与回调验签,以通知 ID、微信交易号和商户订单号三重唯一约束防止重复入账,资金链路安全可靠。',
          '创建订单时同步保存设计、尺寸、价格、地址、授权五类不可变快照,后续任何修改都不改变已支付订单的历史,纠纷与对账有据可查。',
        ],
        image: GEN('business-block-pay-snapshot'),
        to: `/business/solutions/pay-snapshot`,
      },
    ],
  },
  {
    id: 'service',
    name: '售后与智能客服',
    tagline: 'AI 客服与人工接管',
    taglineSub: '让服务留在订单时间线',
    gray: true,
    blocks: [
      {
        id: 'ai-service',
        title: '智能客服与售后工作台',
        desc: [
          '基于知识库的 AI 客服 7×24 小时回答服务、预约、款式与售后政策问题,命中退款、过敏、投诉等敏感意图时自动转人工接管,不让情绪问题停留在机器应答。',
          '售后单管理、证据审查、责任认定与退款协同在工作台一站完成,所有沟通留在订单时间线内,服务过程全程可追溯。',
        ],
        image: GEN('business-block-ai-service'),
        to: `/business/solutions/ai-service`,
      },
    ],
  },
  {
    id: 'dashboard',
    name: '经营看板与运营助手',
    tagline: '数据回流驱动经营决策',
    taglineSub: '只读脱敏保障合规',
    gray: false,
    blocks: [
      {
        id: 'dashboard-board',
        title: '经营看板',
        desc: [
          '订单漏斗、AI 指标、履约指标、售后指标与异常队列一屏呈现,实时掌握门店与平台经营状况。',
          '异常自动预警并推送到责任人,帮助管理者第一时间定位瓶颈环节,把数据看板变成日常决策工具。',
        ],
        image: GEN('business-block-dashboard-board'),
        to: `/business/solutions/dashboard-board`,
      },
      {
        id: 'ops-assistant',
        title: '运营助手',
        desc: [
          '只读、内网访问的聚合接口,提供经营摘要、触达统计、预约热力图与知识缺口分析,运营人员无需写 SQL 即可获得洞察。',
          '接口仅返回租户范围内的脱敏聚合指标,不暴露个体用户明细,便利性与合规性兼得。',
        ],
        image: GEN('business-block-ops-assistant'),
        to: `/business/solutions/ops-assistant`,
      },
    ],
  },
  {
    id: 'supply-chain',
    name: '供应链与生产',
    tagline: '分层供应链与双重质检',
    taglineSub: '兼顾规模与工艺品质',
    gray: true,
    blocks: [
      {
        id: 'manufacture',
        title: '智造与质检',
        desc: [
          '高精度 3D 打印与激光雕刻实现微米级纹样还原,通货代工走量、匠人手工做高端、门店履约做服务,三层供应链兼顾规模与工艺品质。',
          '原材料入厂检验 + 成品出厂检验双重检测,质检未通过的批次不能发货,从制度上守住交付品质。',
        ],
        image: GEN('business-block-manufacture'),
        to: `/business/solutions/manufacture`,
      },
    ],
  },
  {
    id: 'platform',
    name: '全渠道接入平台',
    tagline: '小程序 / H5 / 管理后台',
    taglineSub: '一套系统覆盖全角色',
    gray: false,
    deco: [IMG('enterprise_bg_5_b8bfa7c565.png'), IMG('enterprise_bg_3_016d9b3663.png')],
    blocks: [
      {
        id: 'miniapp',
        title: '微信小程序',
        desc: [
          '原生小程序负责入口、选款、订单、支付与分享,依托微信生态实现低门槛获客与社交裂变传播。',
          '与 H5 共用统一 consumer_id、设计、手部档案与订单数据,消费者跨端切换身份与数据无缝衔接。',
        ],
        image: GEN('business-block-miniapp'),
        to: `/business/solutions/miniapp`,
      },
      {
        id: 'h5',
        title: 'H5 体验层',
        desc: [
          '承载 3D 展示、AR 试戴与测量微调等重交互能力,基于 uni-app + Vue 3 + TypeScript + Pinia 构建,一套代码多端运行。',
          '复杂渲染能力集中在 H5 层实现,小程序保持轻量,兼顾体验与包体积限制。',
        ],
        image: GEN('business-block-h5'),
        to: `/business/solutions/h5`,
      },
      {
        id: 'admin',
        title: '管理后台',
        desc: [
          '基于 Vben Admin + Ant Design Vue 构建,承载门店经营、订单履约、AI 创作、文化 IP、客服接管与经营看板等全部管理职能。',
          '按角色划分权限菜单,总部、门店与平台运营各自看到职责范围内的功能与数据,互不越界。',
        ],
        image: GEN('business-block-admin'),
        to: `/business/solutions/admin`,
      },
      {
        id: 'backend',
        title: '业务后端',
        desc: [
          '以 RuoYi-AI 为唯一经营主系统,ruoyi-nail 模块负责门店与平台业务扩展,避免多系统并立造成的数据分裂。',
          '后端是交易、订单、支付与隐私数据的唯一事实源,前端与运营工具一律通过接口读写,保证口径一致。',
        ],
        image: GEN('business-block-backend'),
        to: `/business/solutions/backend`,
      },
      {
        id: 'ai-data',
        title: 'AI 与数据层',
        desc: [
          'LangChain4j 统一负责 RAG 检索增强、AI 客服、运营助手与创作 Agent,让 AI 能力以受控方式接入业务流程。',
          'MinIO 私有桶保存手部照片、设计图与过程图片,存储不出内网,敏感文件访问全程留痕。',
        ],
        image: GEN('business-block-ai-data'),
        to: `/business/solutions/ai-data`,
      },
      {
        id: 'external',
        title: '外部服务集成',
        desc: [
          '微信支付 API v3、火山方舟 Seedream、企业微信、物流服务商与短信订阅消息统一接入管理,外部依赖集中治理。',
          '每个外部服务配置超时、重试与降级策略,单一服务商故障不影响主交易链路。',
        ],
        image: GEN('business-block-external'),
        to: `/business/solutions/external`,
      },
      {
        id: 'creation-mcp',
        title: '美甲 AI 创作管理',
        desc: [
          '将 AI 创作能力封装为受控 MCP 工具,仅接收结构化设计数据,不直接接触订单与隐私信息,能力边界清晰。',
          '设计成果未经人工审核与用户确认,不得进入正式款式资产库,保证上架内容质量与文化准确性。',
        ],
        image: GEN('business-block-creation-mcp'),
        to: `/business/solutions/creation-mcp`,
      },
      {
        id: 'data-security',
        title: '数据安全分级',
        desc: [
          '建立 S0 至 S3 四级数据分级体系,手部原图、手机号、支付标识等高敏感数据落入高等级管控。',
          '敏感字段采用私有存储、字段级加密与强审计策略,任何访问与导出均有日志可查,满足合规要求。',
        ],
        image: GEN('business-block-data-security'),
        to: `/business/solutions/data-security`,
      },
      {
        id: 'privacy',
        title: '合规与隐私',
        desc: [
          '服务条款、隐私政策、手部照片处理三份协议独立勾选,授权颗粒度清晰,不捆绑营销同意,把选择权交还用户。',
          '支持个人数据导出与删除请求,响应流程线上化留痕,满足个人信息保护相关合规要求。',
        ],
        image: GEN('business-block-privacy'),
        to: `/business/solutions/privacy`,
      },
      {
        id: 'state-machine',
        title: '订单状态机',
        desc: [
          '订单从 DRAFT 到 COMPLETED 完整状态流转,拆分为四个正交状态维度各自演进,避免单一状态字段承载过多语义。',
          '以乐观锁与状态审计表保障并发一致性,每一次状态变更都有记录可回放,异常流转可精确定位。',
        ],
        image: GEN('business-block-state-machine'),
        to: `/business/solutions/state-machine`,
      },
      {
        id: 'data-loop',
        title: '数据回流',
        desc: [
          '手部档案作为唯一 ID 贯穿试戴、下单、履约、复购全链路,线上线下数据自然打通,无需重复测量建档。',
          '沉淀的偏好与尺寸数据反哺 AI 推荐与门店备货,让每次复购都比首次更精准,档案即资产。',
        ],
        image: GEN('business-block-data-loop'),
        to: `/business/solutions/data-loop`,
      },
    ],
    cta: {
      title: '携手指尖湘韵重塑非遗美业数字化',
      desc: '立即联系我们,了解更多 AI + AR + 湖湘非遗的指尖定制解决方案。',
      button: { label: '联系我们', to: '/business/contact' },
    },
  },
]

// ---------- 底部 CTA(全站公共组件 CtaSection,文案与首页同款) ----------
export const bottomCta = {
  title: '买一套甲饰，传一段湘韵',
  desc: '联系我们，获取专属定制方案与 B 端合作资料',
  buttons: [
    { label: '联系我们', to: '/business/contact', variant: 'accent' as const },
    { label: 'AI 定制体验', to: '/loading', variant: 'outline' as const },
  ],
}
