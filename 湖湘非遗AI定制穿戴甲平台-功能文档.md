# 湖湘非遗 AI 定制穿戴甲平台 — 功能文档

> 文档性质：**现状功能清单**（描述代码中已实现的能力），区别于同目录下的方案/规划类文档。
>
> 覆盖范围：消费者端 uniapp 小程序、管理后台（Vben Admin）、后端业务接口、3D/AR 试戴 H5。
>
> 核验依据：`ruoyi-consumer-uniapp/src/pages.json`、`ruoyi-admin-web/apps/web-antd/src/views/nail/`、数据库 `sys_menu` 菜单表、`ruoyi-nail` 模块 Controller、`ruoyi-viewer-web/src/pages/`。

---

## 一、平台全景

| 端 | 代码位置 | 技术形态 | 使用者 |
| :--- | :--- | :--- | :--- |
| 消费者小程序 | `ruoyi-consumer-uniapp` | uniapp 3 + Vue 3 + Vite，构建微信小程序 / H5 | 终端消费者 |
| 管理后台 | `ruoyi-admin-web`（`apps/web-antd`） | Vben Admin 5 + Ant Design Vue | 门店运营、美甲师、平台管理员 |
| 3D/AR 试戴 H5 | `ruoyi-viewer-web` | Vue 3 + Vite + three.js + MediaPipe/ONNX | 小程序 web-view 内嵌 |
| 业务后端 | `ruoyi-ai-main/ruoyi-modules/ruoyi-nail` | Spring Boot 3.5.8 + MyBatis-Plus | 全部端 |
| AI 能力 | `ruoyi-chat` / `ruoyi-aiflow` / `ruoyi-nail.creation` | LangChain4j 1.17.2 + 火山方舟 Seedream | AI 生图、AI 接待 |

业务主线：**手部建档 → AI 设计 → 设计审核 → 下单支付 → 生产履约 → 售后 → 社区沉淀**。

---

## 二、角色划分

| 角色 | 入口 | 主要权限 |
| :--- | :--- | :--- |
| 消费者 | 小程序 | 建档、AI 设计、试戴、下单、售后、社区、客服 |
| 门店运营 | 管理后台 | 看板、商品服务、订单履约、预约排班、客户触达、接待收件箱 |
| 美甲师 / 工匠 | 管理后台 | 派单任务、生产进度、质检 |
| 设计审核员 | 管理后台 | 设计审核队列、文化合规审核、人工移交认领 |
| 平台管理员 | 管理后台 | 租户、功能开关、协议、隐私工单、通知模板、售后规则、SLA |

消费者侧使用独立会话体系（`X-Nail-Token`），与后台 sa-token 完全隔离。

---

## 三、消费者端（uniapp 小程序）功能

页面清单来源：`src/pages.json`（主包 16 页 + 分包 19 页）。

### 3.1 首页与入口

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| 首页 | `pages/home/index` | 非遗文化元素展示、社区热议、九宫格快捷入口（展厅、购物车、AI 灵感工坊、美甲墙、手部建档、3D/AR 试戴、我的订单、AI 客服、消息通知） |
| 消息通知 | `pages/notification/index` | 通知列表、未读数、批量已读 |
| 协议确认 | `pages/agreements/index` | 必需同意《用户条款》《隐私政策》《手部照片处理》；无协议版本时放行 |

### 3.2 账号体系

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| 登录 | `pages/login/index` | 短信验证码登录；微信小程序端支持 `wechatMiniLogin(code)` 静默登录 |
| 账号绑定 | `pages-sub/identity/index` | 绑定手机号 / 绑定微信 |
| 账号合并 | `pages-sub/merge/index` | 双身份验证（短信 + 微信）→ 合并凭证 → 发起合并申请 → 查询/取消申请 |
| 隐私与数据 | `pages/privacy/index` | 数据导出申请、删除申请、申请进度与回执、同意记录查看/撤回 |

对应接口：`/open/nail/auth/*`、`/open/nail/me/identity-merges`、`/open/nail/privacy/*`。

### 3.3 手部建档（核心前置能力）

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| 手部建档 | `pages/hand-profile/index` | 创建档案、左右手上传/重拍/删除照片、提交测量、提交档案 |
| 建档向导 | `pages/hand-profile/wizard` | 分步引导（拍照 → 校准 → 测量 → 确认） |
| 版本确认 | `pages-sub/hand-profile/version` | 查看档案版本、确认版本快照 |

关键规则：
- 档案状态机：一旦进入 `SUBMITTED`，拒绝照片上传与测量写入（返回 409）；重测需复用已存照片或新建档案。
- 尺寸测量以服务端换算为准：客户端只提交像素级参考结果（`result_json`），`pixelsPerMM` 换算仅在服务端完成。
- 照片读取走鉴权接口转 base64（`fetchHandPhotoBase64`），不暴露裸 URL。

对应接口：`/open/nail/hand-profiles/*`。

### 3.4 AI 设计

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| AI 设计 | `pages/design/index` | 输入灵感词或上传参考图 → 选择甲型/工艺/风格/肤色 → 生成；支持基于已生成设计板的一句话微调；展示剩余 AI 积分 |
| 设计会话 | `pages-sub/design/session` | 会话详情、版本列表、发起改版（附原因）、确认设计版本 |
| 我的 AI 作品 | `pages-sub/ai-works/index` | 作品列表、查看、复用 |

能力清单：
- `getAiQuota` 积分查询；`enhanceAiPrompt` 口语灵感扩写（LLM + 本地兜底）。
- 同步直出：`generateAiNail`；异步两阶段：`createAiJob` + `getAiJob`（先出 10 指甲片设计板，再出 3:4 实拍上手）。
- 5.5 专属：`decomposeAiLayers` 图层拆分（设计板拆为独立透明 PNG）。
- 设计会话：创建、查询、列表、发起改版、确认版本（`/open/nail/design-sessions`、`/open/nail/design-versions`）。
- 参考图上传：`uploadAiReference`。

### 3.5 3D / AR 试戴

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| 3D 体验 | `pages-sub/experience/index` | 可选款式/体验任务列表、创建体验任务、重试、埋点上报 |
| 3D 预览 | `pages-sub/experience/webview` | web-view 内嵌 `ruoyi-viewer-web` 页面 |

`ruoyi-viewer-web` 页面分工：

| 页面 | 作用 |
| :--- | :--- |
| `TryonPage.vue` | 摄像头实时 AR 试戴（MediaPipe 手部追踪 + 端侧 U-Net/RF-DETR 指甲分割） |
| `Viewer3dPage.vue` | 3D 款式查看（three.js，12 甲型参数化几何） |
| `MeasurePage.vue` | A4 纸校准 + 指甲尺寸测量 |
| `SegmentPage.vue` | 分割能力验证 |
| `GatePage.vue` | S0 真机环境闸门（安全上下文、摄像头、性能、桥接能力） |

接口：`/open/nail/experience-3d-designs`、`/open/nail/experience-3d-tasks`（含 `/{id}/retry`）、`/open/nail/experience-3d-assets/{id}/viewer-manifest`、`/open/nail/experience-3d-assets/{id}/events`。

### 3.6 商品与购物

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| 商品目录 | `pages/product/index` | 商品列表（游标分页）、分类筛选 |
| 商品详情 | `pages/product/detail` | 详情、SKU 选择、加入购物车、收藏 |
| 购物车 | `pages/cart/index` | 勾选、改数量、全选、删除、清空 |
| 我的收藏 | `pages-sub/favorites/index` | 收藏列表（按目标类型过滤）、取消收藏 |
| 试戴与浏览历史 | `pages-sub/history/index` | 历史列表、清空 |

接口：`/open/nail/products/*`、`/open/nail/cart/*`、`/open/nail/favorites/*`、`/open/nail/history/*`。

### 3.7 下单、支付与履约

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| 确认下单 | `pages-sub/order/create` | 报价、地址选择、下单 |
| 我的订单 | `pages/order/index` | 订单列表、状态筛选 |
| 订单详情 | `pages-sub/order/detail` | 订单明细、时间线、生产进度、物流、取消、确认收货、订单留言 |
| 支付 | `pages-sub/payment/index` | 收银台、预支付、支付状态轮询 |

接口：`/open/nail/orders`、`/open/nail/quotes`、`/open/nail/payments/*`、`/open/nail/orders/{id}/messages`。
支付提供 Mock 通道（`mock-pay-success`）用于联调，微信支付回调走 `/nail/payments/wechat/*`。

### 3.8 售后

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| 售后 | `pages/aftersale/index` | 售后单列表 |
| 申请售后 | `pages-sub/aftersale/apply` | 上传凭证、选择原因、提交申请 |
| 售后详情 | `pages-sub/aftersale/detail` | 处理进度、补充凭证 |

接口：`/open/nail/aftersales/*`。

### 3.9 社区（美甲墙）

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| 美甲墙 | `pages/forum/index` | 分类浏览、热议话题、点赞/收藏 |
| 美甲笔记详情 | `pages-sub/forum/detail` | 详情、评论、评论点赞 |
| 发布美甲笔记 | `pages-sub/forum/publish` | 图文发布、话题标签、关联商品 |

接口：`/open/nail/community/*`。

### 3.10 客服与个人中心

| 页面 | 路径 | 功能 |
| :--- | :--- | :--- |
| 24h AI 智能客服 | `pages-sub/chat/index` | 会话获取、消息轮询、发送、转人工、恢复 AI |
| 我的 | `pages/profile/index` | 个人中心入口聚合 |
| 编辑个人资料 | `pages-sub/profile/edit` | 昵称、性别、头像、手部偏好、肤色 |
| 收货地址 | `pages/address/index`、`pages-sub/address/edit` | 地址增删改查、默认地址（带版本号乐观锁） |

接口：`/open/nail/support/*`（含 `/open/nail/support` 转人工）、`/open/nail/me/profile`、`/open/nail/addresses/*`。

---

## 四、管理后台功能

菜单为数据库动态下发，一级菜单见 `sys_menu`：美甲经营（30 项）、小程序管理（10 项）。

### 4.1 经营工作台

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| 经营工作台 | `nail/dashboard/index` | 日期筛选、指标刷新；经营收入、咨询会话、AI 响应率、预约履约、创作采纳等核心指标 |

### 4.2 商品与服务

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| 服务价目 | `nail/services/index` | 服务项目 CRUD、状态切换、服务规格（variant）管理 |
| 零售商品 | `nail/products/index` | 商品 CRUD、SKU 管理、上下架、图片、分类 |
| 款式资产 | `nail/style-assets/index` | 款式素材上传、审核、绑定风格/工艺标签 |

### 4.3 客户与手部数据

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| 客户档案 | `nail/customers/index` | 客户列表、联系方式面板、偏好面板 |
| 手部校准 | `nail/hand-profiles/index` | 手部档案列表、照片查看、测量数据、版本记录 |
| 身份合并申请 | `nail/consumer-merges/index` | 合并申请列表、评估面板、执行/驳回（含表单） |
| 隐私工单 | `nail/consumer-privacy/index` | 数据导出/删除工单处理 |
| 协议版本管理 | `nail/agreements/index` | 协议发布、版本管理 |

### 4.4 AI 创作与设计审核

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| AI创作 | `nail/creation/index` | 左侧任务轨（`task-rail`）+ 中间创作表单（`composer`）+ 右侧任务详情（`task-detail`）；brief 输入、参考款式选择、当季设计方向、专业参数抽屉、生成提案、采纳/驳回结果 |
| 设计审核 | `nail/design-reviews/index` | 「审核队列」与「人工移交」两个 tab；通过/驳回、审核结论与原因填写、移交任务认领 |
| 立体体验 | `nail/experience/index` | 3D 体验任务列表、源区域编辑器、3D 预览（`viewer.vue`） |

### 4.5 订单、支付、售后与履约

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| 订单管理 | `nail/orders/index` | 订单列表（订单号、订单/支付/履约状态、总额、时间）、状态与逾期筛选、详情与流转 |
| 支付与对账 | `nail/payments/index` | 支付单、退款、对账记录 |
| 售后管理 | `nail/aftersales/index` | 售后单处理、凭证查看、状态流转 |
| 售后规则配置 | `nail/aftersale-rules/index` | 售后时效、可退条件等规则配置 |
| 美甲师管理 | `nail/artisans/index` | 美甲师档案、技能标签、产能配置 |
| 派单中心 | `nail/assignments/index` | 派单/改派、派单事件记录 |
| 履约管理 | `nail/fulfillment/index` | 生产任务、生产进度、质检、发货 |
| 履约承诺配置 | `nail/fulfillment-sla/index` | 各环节 SLA 目标配置（对应 `nail_fulfillment_sla`） |
| 事件队列 | `nail/outbox-events/index` | Outbox 领域事件查看与重放 |

### 4.6 门店运营

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| 预约排班 | `nail/appointments/index` | 预约列表、状态流转、排班时段（schedule slots） |
| 候补队列 | `nail/waitlist/index` | 候补登记、转预约 |
| 客户触达 | `nail/touch-tasks/index` | 触达任务创建、执行记录、状态流转 |

### 4.7 AI 接待客服

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| 接待收件箱 | `nail/conversations/index` | 会话列表、消息流、预约草稿面板、转人工/接手 |
| 接待知识库 | `nail/knowledge/index` | 知识文档上传、知识条目维护、治理流转 |
| 接待治理 | `nail/reception-governance/index` | 模式面板（tenant mode）、质量面板、评测面板、反馈面板、隐私面板 |

接口：`/nail/conversations`、`/nail/knowledge-*`、`/nail/reception-*`、`/nail/channels/*`（企微、公众号 webhook）。

### 4.8 文化与社区

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| 文化 IP 与授权 | `nail/culture/index` | 文化元素/版本、素材、IP 管理、授权（license）与使用日志、撤回授权 |
| 美甲墙论坛（小程序管理下） | `nail/community/index` | 帖子/评论管理、内容审核、话题运营 |

### 4.9 小程序运营

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| 小程序概览 | `miniprogram/overview/index` | 小程序侧核心数据概览 |
| 小程序商品 | 复用 `nail/products/index` | 小程序商品运营 |
| 美甲墙论坛 | 复用 `nail/community/index` | 社区内容运营 |
| 小程序订单 | 复用 `nail/orders/index` | 订单运营 |
| 购物车与互动 | `miniprogram/cart-social/index` | 购物车与互动数据 |
| 小程序用户档案 | `miniprogram/users/index` | 用户列表与档案 |
| 首页装修 Banner | `miniprogram/banners/index` | Banner 配置、排序、上下线 |
| 消息推送 | `miniprogram/notices/index` | 公告/推送配置 |
| AI 作品管理 | `miniprogram/ai-works/index` | 用户 AI 作品审核与管理 |
| 小程序售后 | 复用 `nail/aftersales/index` | 售后处理 |

### 4.10 系统配置

| 菜单 | 页面 | 功能 |
| :--- | :--- | :--- |
| 通知模板配置 | `nail/notification-templates/index` | 站内信/短信/微信模板维护 |
| 功能开关配置 | `nail/tenant-features/index` | 租户级功能开关（灰度与降级） |

### 4.11 平台通用能力（RuoYi 基座）

智能体管理、MCP 管理、对话管理、工作流、我的任务、系统管理（用户/角色/菜单/部门/字典/参数/日志）、系统监控（在线用户/定时任务/缓存）、系统工具（表单构建/代码生成）、租户管理。

---

## 五、端到端业务闭环

```
① 手部建档            ② AI 设计                 ③ 设计审核
小程序拍照 → A4 校准   灵感/参考图 + 甲型/工艺/肤色   后台设计审核队列
→ 服务端换算尺寸        → Seedream 出图（可两阶段）   → 通过/驳回/移交
→ 档案 SUBMITTED       → 用户确认设计版本             → 文化合规校验
        │                       │                          │
        └──────────────┬────────┴──────────────┬───────────┘
                       ▼                       ▼
④ 下单支付        ⑤ 生产履约               ⑥ 售后与社区
报价 → 下单 → 收银台   派单 → 生产 → 质检    售后申请 → 凭证 → 处理
→ 微信支付回调 → 订单    → 发货 → 签收       → 美甲墙分享 → 收藏/浏览历史
```

---

## 六、关键业务规则

1. **AI 不得直接写业务状态**：支付、退款、订单状态、结算的最终变更由领域服务或人工确认，AI 只做建议与草稿。
2. **手部档案状态机**：`SUBMITTED` 后禁写，保证测量数据与照片的一致性。
3. **AI 积分**：每次生成扣减积分（`getAiQuota` 可查），积分不足时前端拦截。
4. **确认式写入幂等**：确认类接口对相同内容的重放返回成功（比较用 `BigDecimal.compareTo`）。
5. **雪花 ID 字符串化**：所有长 ID 序列化为字符串，前端不得转 Number。
6. **乐观锁**：地址、档案版本、设计版本、合并申请等均带 `version`，冲突返回 409。
7. **消费者会话隔离**：`X-Nail-Token` 固定头名，禁用 Cookie/body 读取；所有 POST 必带 `X-Request-Id`。

---

## 七、外部系统边界

| 系统 | 用途 | 接入位置 |
| :--- | :--- | :--- |
| 火山方舟（Doubao Seedream） | AI 生图（5.5 / 5.0 Pro）、图层拆分 | `VolcengineImageProvider` |
| 微信小程序 | 登录、支付、订阅消息 | `/open/nail/auth/wechat-mini`、`/nail/payments/wechat` |
| 微信公众号 / 企业微信 | 客服消息 webhook | `/nail/channels/wechat-mp`、`/nail/channels/wecom` |
| 物流 | 运单回调 | `/nail/logistics/*` |
| MinIO | 图片对象存储 | `sys_oss_config`（bucket `ruoyi`） |
| Redis / Redis Stack | 会话缓存 / RAG 向量检索 | 6379 / 6380 |
