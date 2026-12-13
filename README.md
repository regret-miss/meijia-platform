# 湖湘非遗 AI 定制穿戴甲平台（LUMI NAIL）

> 以湖湘非遗为内容内核，以 AI 生图为设计引擎，以定制穿戴甲为首期交易载体，打通「文化选品 → AI 设计 → 3D/AR 试戴 → 确认下单 → 门店手工制作 → 物流交付 → 售后与社区」的完整产业闭环。

本仓库是后端、管理后台、消费者小程序、3D/AR 试戴 H5 的汇总快照。根目录下的方案文档保留了完整的产品、技术、排期与风险论证，本文只做统一入口和摘要。

## 项目状态

- 消费者端、管理后台、后端业务闭环、AI 设计、AI 接待、RAG 知识库、手部建档、订单履约、售后、社区等能力已落地。
- 3D/AR 试戴当前定位为「比赛演示级」：使用成熟的手部追踪 + 端侧指甲分割 + Three.js 渲染快速跑通体验闭环；生产级高精度建模与多机型适配仍在持续迭代。
- 指甲尺寸测量采用「AI 预置 + 人工微调」：H5 上传照片走 A4/参照物标定 + 服务端换算，工程精度口径为 ±1mm；实时 AR 读数属于端侧预估（约 ±1.5~2mm），只作参考，不直接写入业务尺寸档案。

## 系统组成

| 端                      | 代码位置                                     | 技术形态                                               | 使用者                               |
| ----------------------- | -------------------------------------------- | ------------------------------------------------------ | ------------------------------------ |
| 消费者小程序 / H5       | `ruoyi-consumer-uniapp`                      | uni-app 3 + Vue 3 + Vite + TypeScript + Pinia          | 终端消费者                           |
| 管理后台                | `ruoyi-admin-web/apps/web-antd`              | Vben Admin 5 + Vue 3 + Ant Design Vue                  | 门店运营、美甲师、审核员、平台管理员 |
| 3D/AR 试戴 H5           | `ruoyi-viewer-web`                           | Vue 3 + Vite + Three.js + MediaPipe / ONNX Runtime Web | 小程序 web-view 与 H5                |
| 业务后端                | `ruoyi-ai-main/ruoyi-modules/ruoyi-nail`     | Spring Boot 3.5.8 + MyBatis-Plus + LangChain4j         | 全部端                               |
| 3D 甲片资产管线         | `ruoyi-ai-main/tools/nail-experience-worker` | Node ESM + glTF-Transform                              | 后端异步任务                         |
| 甲型参数化几何（14 种） | `packages/nail-viewer`                       | TypeScript                                             | 3D 展示与 AR 共用                    |

## 核心能力

### 消费者端

- **统一身份**：微信小程序静默登录、H5 短信验证码登录；同一消费者跨端共享 `consumer_id`，支持双身份账号合并。
- **协议与隐私**：服务条款、隐私政策、手部照片处理分层独立同意；支持数据导出、删除申请与回执；手部原图私有存储、移除 EXIF、不进入提示词或向量库。
- **湖湘非遗选品**：湘绣、苗银、女书、油纸伞、剪纸、窑湾、万楼等文化元素与故事卡；只展示授权有效期内的元素，订单保存授权快照。
- **手部建档**：左右手拍摄引导、亮度/清晰度提示、A4 纸或银行卡/硬币参照物标定、服务端像素转毫米、门店人工复核；档案进入 `SUBMITTED` 后禁止再写照片和测量。
- **AI 设计**：灵感词或参考图 + 甲型/工艺/风格/肤色，Seedream 5.5 / 5.0 Pro 出图；支持两阶段生成（10 指甲片设计板 → 3:4 实拍上手）、图层拆分、改稿、设计版本与确认快照。
- **3D / AR 试戴**：实时摄像头试戴、定格精修、原图对比、保存试戴图；高精度贴合当前支持单手食指、本机处理、首次加载约 129MB 模型；AR 测量需用银行卡/硬币校准。
- **商品与交易**：商品目录、SKU、购物车、收藏、浏览历史、报价、下单、Mock / 微信支付、订单时间线、制作进度、物流、确认收货。
- **售后与社区**：售后申请、凭证上传、责任认定、补做/退款；美甲墙图文发布、评论、点赞、收藏。
- **24h AI 客服**：知识库问答、订单/物流/价格/档期查询、敏感问题转人工、恢复 AI、公众号/微信客服入口。

### 管理后台

- **经营工作台**：收入、咨询、AI 响应率、预约履约、创作采纳等核心指标。
- **商品与服务**：服务项目与规格、零售商品与 SKU、款式资产上传与审核。
- **客户与手部数据**：客户档案、手部校准、隐私工单、身份合并、协议版本。
- **AI 创作与设计审核**：创作任务、生成结果、文化审核 + 工艺审核、人工移交、采纳为款式资产。
- **订单与履约**：订单、支付与对账、退款、售后规则、美甲师、派单、生产任务、质检、发货、SLA、Outbox 事件。
- **门店运营**：预约排班、候补队列、客户触达任务。
- **AI 接待**：会话收件箱、预约草稿、转人工/接手、知识文档与条目治理、质量/评测/反馈/隐私面板。
- **文化与社区**：文化 IP、元素版本、素材、授权台账、使用日志、美甲墙内容审核。
- **小程序运营**：概览、Banner、公告、AI 作品、用户档案、购物车与互动。

### AI 接待与 RAG

- 基于 LangChain4j 的接待 Agent：关键词快速路由 + 模型意图分类补漏 + RAG 检索 + 模型生成 + 输出校验 + 熔断降级。
- 向量检索：智谱 `embedding-3`（2048 维）→ Redis Stack `nail_kb_idx`（HNSW / COSINE）→ 与关键词分数融合排序；知识条目按租户、状态、版本和有效期过滤。
- 两级证据缓存：精确问题缓存 + 语义缓存；知识变更主动失效。
- 知识治理：草稿 → 提交审核 → 发布 → 撤销/过期，版本化并自动重建向量。
- 当前接待模型可通过 `NAIL_RECEPTION_MODEL_NAME` 切换，默认 `deepseek-flash`；也可切回智谱 `glm-4-flash-250414`。
- 安全边界：AI 不直接写支付、退款、订单、结算状态；投诉、过敏、受伤、退款、侵权等敏感意图转人工。

### 3D / AR 与尺寸测量

- **3D 展示**：Three.js PBR + 14 种甲型参数化几何（12 种基础甲型 + 细长方圆/细长椭圆两个扩展款；后端 3D 体验枚举当前使用 12 种基础甲型），支持亮面、磨砂、金属、闪粉、浮雕等材质。
- **实时试戴**：MediaPipe / micro-handpose 手部关键点 + One Euro 平滑；端侧 U-Net 轻量分割；高精度模式可切 RF-DETR-Seg。
- **测量模型**：RF-DETR-Seg-Nano（Apache 2.0）自训练，ONNX Runtime Java 1.25.0，FP32，312×312 输入；无 NMS，后端自行解码与 NMS。
- **标定与精度**：A4 纸 + OpenCV 透视校正，或银行卡/硬币标定；服务端统一 `pixelsPerMM`；对外精度口径 ±1mm，禁止承诺 ±0.5mm。
- **AR 测量**：掌长比例传播 + 五指轮转分割 + 关键点仿射续位姿；读数标注「参考值 · 预估」。

## 技术架构

```text
消费者小程序 / H5            管理后台                3D/AR H5
(uni-app + Vue 3)          (Vben Admin)          (Vue 3 + Three.js)
        │                       │                       │
        └──────────── HTTPS / JSON ────────────────────┘
                                │
                 RuoYi-AI 3.1.0（Spring Boot 3.5.8）
        ┌──────────────────────────────────────────────┐
        │ ruoyi-nail 业务模块                           │
        │ consumer / culture / handprofile / creation   │
        │ design / trade / payment / artisan /          │
        │ fulfillment / ordermessage / aftersale /      │
        │ notification / reception / touch / dashboard  │
        └──────────────────────────────────────────────┘
           │                │                 │
        MySQL 8+        Redis / Redis Stack   MinIO
                         6379 / 6380          9000 / 9001
           │
   外部服务：火山方舟 Seedream、微信支付、企业微信、公众号、物流回调
```

| 层级       | 技术选型                                                                                         |
| ---------- | ------------------------------------------------------------------------------------------------ |
| 后端       | RuoYi-AI 3.1.0、Java 17（推荐 JDK 21 运行）、Spring Boot 3.5.8、MyBatis-Plus、LangChain4j 1.17.2 |
| 认证       | 管理端 sa-token；消费者端自研会话 `X-Nail-Token`                                                 |
| 数据       | MySQL（`ruoyi-ai`，`nail_*` 业务表）、Redis、Redis Stack、MinIO 私有桶                           |
| 管理端     | Vben Admin 5 + Vue 3 + Ant Design Vue + Pinia + ECharts                                          |
| 小程序     | uni-app 3 + Vue 3 + Vite + Pinia + TypeScript                                                    |
| 3D/AR      | Three.js、MediaPipe / micro-handpose、ONNX Runtime Web、RF-DETR-Seg、U-Net                       |
| AI 生图    | 火山方舟 Doubao Seedream 5.5 / 5.0 Pro，Mock Provider 用于开发测试                               |
| 支付       | 微信支付 API v3（`wechatpay-java`），开发默认 Mock                                               |
| 异步与补偿 | 任务表 + Worker + SnailJob，Outbox 事件                                                          |
| 测试       | JUnit 5 + Testcontainers、Vitest、Playwright                                                     |

## 仓库结构

```text
.
├─ ruoyi-ai-main/                    # 后端（Maven 多模块）
│  ├─ ruoyi-admin/                   # 启动模块、application*.yml
│  ├─ ruoyi-common/                  # 通用能力
│  ├─ ruoyi-extend/                  # 扩展模块
│  ├─ ruoyi-modules/
│  │  ├─ ruoyi-nail/                 # 穿戴甲业务核心
│  │  ├─ ruoyi-chat/                 # 大模型接入
│  │  ├─ ruoyi-aiflow/               # AI 流程编排
│  │  ├─ ruoyi-workflow/             # 工作流
│  │  ├─ ruoyi-system/               # 用户/角色/菜单/租户
│  │  └─ ...
│  ├─ docs/nail-execution/           # 方案、验收、运维文档
│  └─ tools/nail-experience-worker/  # 3D 甲片资产生成管线
├─ ruoyi-admin-web/                  # 管理后台（Vben monorepo）
├─ ruoyi-consumer-uniapp/            # 消费者小程序 / H5
├─ ruoyi-viewer-web/                 # 3D/AR 试戴 H5
├─ packages/nail-viewer/             # 甲型参数化几何（14 种）
└─ *.md / *.docx                     # 产品、技术、排期与风险文档
```

## 快速开始

### 环境要求

| 组件           | 要求                                  |
| -------------- | ------------------------------------- |
| JDK            | 17+（推荐 21）                        |
| Maven          | 3.9+                                  |
| Node.js        | ≥ 20.10                               |
| pnpm           | 10.14+（前端 monorepo 必须使用 pnpm） |
| MySQL          | 8.0+                                  |
| Redis          | 6379                                  |
| Redis Stack    | 6380（RAG 向量检索，需带 RediSearch） |
| MinIO          | 9000 / 9001                           |
| Docker Desktop | 推荐，用于 Redis Stack 与 MinIO       |

### 1. 启动后端（端口 6039）

```powershell
cd ruoyi-ai-main
mvn -pl ruoyi-admin -am package -DskipTests
java -jar ruoyi-admin/target/ruoyi-admin.jar
```

- 数据库连接、Redis、MinIO、模型配置见 `ruoyi-ai-main/ruoyi-admin/src/main/resources/application-dev.yml`。
- 启动前确保 Redis Stack（6380）与 MinIO 可用；只想先跑通业务接口时，可加 `--nail.reception.redis.enabled=false` 临时关闭 RAG 依赖。
- 健康检查：`GET http://127.0.0.1:6039/auth/tenant/list`。

### 2. 启动管理后台（端口 5666）

```powershell
cd ruoyi-admin-web
corepack enable
pnpm install
pnpm -F @vben/web-antd run dev
```

默认账号：`admin / admin123`；`/api` 已代理到 `http://127.0.0.1:6039`。

### 3. 启动消费者小程序 / H5

```powershell
cd ruoyi-consumer-uniapp
pnpm install
pnpm dev:mp-weixin   # 微信开发者工具导入 dist/dev/mp-weixin
pnpm dev:h5          # H5 联调
```

关键环境变量：`VITE_API_BASE`（后端地址）、`VITE_SITE_KEY`（`h5` / `wechat-mini`）、`VITE_VIEWER_URL`（3D 体验 H5 地址）。

### 4. 启动 3D/AR 试戴 H5（端口 5677）

```powershell
cd ruoyi-viewer-web
pnpm install
pnpm dev
```

页面：`/tryon`（实时 AR）、`/viewer3d`（3D 展示）、`/measure`（尺寸测量）、`/segment`（分割验证）、`/gate`（真机环境闸门）。

### 默认端口

| 服务                | 端口        |
| ------------------- | ----------- |
| 后端                | 6039        |
| 管理后台            | 5666        |
| 3D/AR H5            | 5677        |
| MySQL               | 3306        |
| Redis               | 6379        |
| Redis Stack（RAG）  | 6380        |
| MinIO API / Console | 9000 / 9001 |

## 关键配置

| 配置                                    | 作用                                                           |
| --------------------------------------- | -------------------------------------------------------------- |
| `NAIL_RECEPTION_MODEL_NAME`             | 接待模型，当前默认 `deepseek-flash`，可切 `glm-4-flash-250414` |
| `NAIL_EMBEDDING_MODEL`                  | RAG 向量模型，默认 `embedding-3`（2048 维）                    |
| `NAIL_RAG_REDIS_URL`                    | RAG Redis Stack 地址，默认 `redis://127.0.0.1:6380`            |
| `NAIL_RAG_INDEX_NAME`                   | 向量索引名，默认 `nail_kb_idx`                                 |
| `VOLC_ARK_API_KEY`                      | 火山方舟 Seedream 生图密钥                                     |
| `VOLC_ARK_MODEL` / `VOLC_ARK_PRO_MODEL` | Seedream 5.5 / 5.0 Pro 模型 ID                                 |
| `NAIL_PAYMENT_ACTIVE_PROVIDER`          | 支付通道，开发默认 `MOCK`                                      |
| `NAIL_CONSUMER_WECHAT_DEV_MOCK`         | 小程序微信登录本地 Mock 开关                                   |

模型 API Key 存在 `chat_model` 表中，不写入仓库。修改模型后需要重新打包后端或通过 `--nail.reception.model-name=...` 覆盖启动参数。

## 关键业务规则

1. **AI 不直接写业务状态**：支付、退款、订单状态、结算的最终变更必须由领域服务或人工确认，AI 只做建议与草稿。
2. **手部档案状态机**：`SUBMITTED` 后拒绝照片上传与测量写入；重测需复用已存照片或新建档案。
3. **尺寸口径**：客户端只提交像素级参考结果，毫米换算以服务端 `pixelsPerMM` 为准；对外精度口径 ±1mm。
4. **确认式写入幂等**：相同内容重放返回成功；金额比较使用 `BigDecimal.compareTo`。
5. **雪花 ID 字符串化**：所有长 ID 序列化为字符串，前端不得转 Number。
6. **乐观锁**：地址、档案版本、设计版本、合并申请等写操作带 `version`，冲突返回 409。
7. **消费者会话隔离**：固定头 `X-Nail-Token`，所有 POST 必须带 `X-Request-Id`（16~64 位字母数字）。
8. **数据分级**：手部原图、手机号、地址、支付标识为 S3 高敏感；设计草稿、尺寸、聊天、售后证据为 S2；经营指标为 S1；已发布故事卡与公开款式为 S0。

## 测试与验收

- 后端：JUnit 5 + Testcontainers，覆盖手部档案、测量链、订单、售后、接待知识治理等。
- 前端：Vitest 单测 + Playwright 端到端；3D/AR 提供 `/gate` 真机环境闸门和 `?probe=1` 探针。
- 关键链路可用 `ruoyi-ai-main/docs/script/sql/nail/demo/tools/verify-measure-chain.ps1` 等脚本验证。
- AI 接待知识库可用管理端「接待知识库」发布后，通过小程序 AI 客服或 `/open/nail/support/messages` 抽查命中效果。

## 文档索引

| 文档                                                                                               | 内容摘要                                                               |
| -------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------- |
| [产品功能介绍](./湖湘非遗AI定制穿戴甲平台-产品功能介绍.md)                                         | 产品定位、四层业务架构、消费者/门店/平台功能、比赛演示路线             |
| [功能文档](./湖湘非遗AI定制穿戴甲平台-功能文档.md)                                                 | 当前代码已实现的功能清单：小程序页面、管理后台菜单、业务闭环与关键规则 |
| [开发文档](./湖湘非遗AI定制穿戴甲平台-开发文档.md)                                                 | 技术栈、仓库结构、本地启动、架构约定、常见坑                           |
| [完整技术方案汇总](./湖湘非遗AI定制穿戴甲平台-完整技术方案汇总.md)                                 | Three.js + micro-handpose + RF-DETR-Seg 的总体架构、选型与测量口径     |
| [最终完整技术方案](./湖湘非遗AI定制穿戴甲平台-最终完整技术方案.md)                                 | V3.0 融合版：3D 展示、AR 试戴、尺寸测量、小程序适配与排期              |
| [3D 与 AR 代码开发设计](./湖湘非遗AI定制穿戴甲平台-3D与AR代码开发设计.md)                          | NailSurface 几何、材质、光照、追踪、分割与性能降级设计                 |
| [指甲尺寸精准测量方案评估](./湖湘非遗AI定制穿戴甲平台-指甲尺寸精准测量方案评估.md)                 | RF-DETR-Seg 选型、许可、精度上限、三端三模式与 M0 闸门                 |
| [AI 虚拟试戴可行性评估与实施计划](./湖湘非遗AI定制穿戴甲平台-AI虚拟试戴可行性评估与实施计划.md)    | 手部追踪、分割、渲染、性能预算与分阶段实施计划                         |
| [双 YOLO 差分尺寸测量方案评估](./湖湘非遗AI定制穿戴甲平台-双YOLO差分尺寸测量方案评估.md)           | 早期测量路线评估与取舍记录                                             |
| [90 天开发实施规划](./湖湘非遗AI定制穿戴甲平台-90天开发实施规划.md)                                | 已核验工程基线、P0 功能设计、里程碑与资源计划                          |
| [技术风险与管控](./湖湘非遗AI定制穿戴甲平台-技术风险与管控.md)                                     | 技术、合规、供应链与数据风险清单及应对措施                             |
| [双方案实施依赖与难度评估](./湖湘非遗AI定制穿戴甲平台-双方案实施依赖与难度评估（排期颗粒度版）.md) | 双方案依赖关系、难度与排期颗粒度评估                                   |
| [产业生态平台开发执行总方案](./湖湘非遗AI定制穿戴甲产业生态平台开发执行总方案.md)                  | 产业生态、商业模式、组织与阶段执行计划（另有同名 docx）                |
| [企微微信客服联调架构与清单](./企微微信客服联调架构与清单.md)                                      | 企业微信「微信客服」链路、开通步骤、应用配置与联调清单                 |
| [后端执行文档目录](./ruoyi-ai-main/docs/nail-execution/README.md)                                  | 后端方案、数据模型、接口契约、验收与运维文档入口                       |
| [RAG 导入验证记录](./rag-ingestion-e2e-test.md)                                                    | RAG 知识导入/删除链路的临时验证说明                                    |

## 已知边界

- 3D/AR 当前为比赛演示级，生产级高精度建模、更多机型适配与长时间运行热节流仍在迭代。
- 尺寸测量受视差影响，工程精度口径为 ±1mm；实时 AR 读数为端侧预估，不能替代门店复核。
- 微信小程序 web-view 访问 3D/AR 页面需要已备案 HTTPS 域名并配置业务域名白名单。
- 开发环境支付默认 Mock；微信支付、企业微信、公众号、物流回调需要各自凭据与回调地址。
- AI 生图与接待模型依赖外部 API 额度；额度不足时接待会按熔断策略转人工。

## 许可证

本仓库根目录 [LICENSE](./LICENSE) 为 Apache License 2.0。RuoYi-AI、Vben Admin、uni-app、Three.js、MediaPipe 等第三方组件遵循各自上游许可证；二次分发或商用前请分别核对。
