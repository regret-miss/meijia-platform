# 湖湘非遗 AI 定制穿戴甲平台 — 开发文档

> 文档性质：**开发者上手与规范文档**，描述当前代码库的实际技术形态、启动方式、架构约定与已知坑。
>
> 配套文档：[功能文档](./湖湘非遗AI定制穿戴甲平台-功能文档.md)（描述"有什么功能"）；本文件描述"怎么开发与运行"。

---

## 一、技术栈与版本

### 后端

| 组件 | 版本 / 选型 |
| :--- | :--- |
| JDK | 编译目标 17，实际运行 JDK 21（推荐 Microsoft OpenJDK 21） |
| Spring Boot | 3.5.8 |
| MyBatis / MyBatis-Plus | 3.5.16 / 3.5.14 |
| LangChain4j | 1.17.2 |
| 认证 | sa-token（管理端）+ 自研消费者会话（`X-Nail-Token`） |
| 数据库 | MySQL 8.0（`ruoyi-ai`，共 227 张表，其中 `nail_*` 约 140 张） |
| 缓存 | Redis（会话/缓存）、Redis Stack（RAG 向量检索，6380） |
| 对象存储 | MinIO（`sys_oss_config`，bucket `ruoyi`） |
| 构建 | Maven 3.9+，多模块 |

### 前端

| 端 | 技术栈 |
| :--- | :--- |
| 管理后台 `ruoyi-admin-web` | Vben Admin 5.5.9（monorepo）+ Vue 3 + Ant Design Vue + Pinia + ECharts + three.js，pnpm 10.14.0 |
| 小程序 `ruoyi-consumer-uniapp` | uniapp 3.0.0 + Vue 3.4.21 + Vite 5.2.8 + Pinia 2.1.7 + TypeScript 5.4.5 |
| 3D 试戴 `ruoyi-viewer-web` | Vue 3 + Vite 5 + three.js + MediaPipe Handpose + ONNX Runtime Web |
| 包管理 | pnpm（**必须**，`workspace:*` 协议不支持 npm） |

---

## 二、仓库结构

```
g:\desktop\meijia
├─ ruoyi-ai-main\                 # 后端（Maven 多模块）
│  ├─ ruoyi-admin\                # 启动模块 RuoYiAIApplication，application*.yml
│  ├─ ruoyi-common\               # 通用能力
│  ├─ ruoyi-extend\               # 扩展
│  ├─ ruoyi-modules\
│  │  ├─ ruoyi-system\            # 用户/角色/菜单/字典/租户
│  │  ├─ ruoyi-chat\              # 大模型接入（chat_model 配置）
│  │  ├─ ruoyi-aiflow\            # AI 流程编排
│  │  ├─ ruoyi-workflow\          # 工作流
│  │  ├─ ruoyi-generator\         # 代码生成
│  │  └─ ruoyi-nail\              # ★ 穿戴甲业务核心（约 80 个 Controller）
│  ├─ docs\nail-execution\        # 方案/验收/运维文档
│  └─ data\style-anchors\         # 实拍母版图（ON_HAND 自动挂载）
├─ ruoyi-admin-web\               # 管理后台（Vben monorepo）
│  └─ apps\web-antd\src\views\nail\   # 60+ 业务页面
├─ ruoyi-consumer-uniapp\         # 消费者小程序
├─ ruoyi-viewer-web\              # 3D/AR 试戴 H5（web-view 内嵌）
├─ packages\nail-viewer\          # 12 甲型参数化几何（3D 展示与 AR 共用）
├─ nail-art-mp\                   # 美术资源
└─ *.md                           # 方案与文档
```

---

## 三、本地环境准备

| 组件 | 要求 | 本机约定 |
| :--- | :--- | :--- |
| JDK | 17+（推荐 21） | `F:\jdk21` |
| Maven | 3.9+ | `F:\maven\apache-maven-3.9.16` |
| Node.js | ≥ 20.10 | 24.x |
| pnpm | 10.14.0（Corepack 对齐） | — |
| MySQL | 8.0 | 本机原生服务，`127.0.0.1:3306`，`root/123456`，库 `ruoyi-ai` |
| Redis | 任意版本 | 本机原生 `redis-server`，`127.0.0.1:6379` |
| Redis Stack | 带 RediSearch | Docker 容器 `nail-rag-redis`，`127.0.0.1:6380` |
| MinIO | — | Docker 容器 `ruoyi-ai-minio`，`9000/9001` |
| Docker Desktop | 可选但推荐 | 安装路径 `C:\Users\<用户>\AppData\Local\Programs\DockerDesktop\` |

> 启动后端前必须保证 Redis Stack（6380）与 MinIO（9000）就绪，否则 RAG 相关 Bean 启动期检查会失败。也可用 `--nail.reception.redis.enabled=false` 临时关闭 RAG 依赖。

---

## 四、启动指南

### 4.1 后端（端口 6039）

```powershell
# 首次构建（依赖模块变更后必须重新打包）
cd g:\desktop\meijia\ruoyi-ai-main
mvn -q -DskipTests package

# 方式 A：jar 启动（推荐，避免 Windows 命令行过长）
& "F:\jdk21\bin\java.exe" -jar "G:\desktop\meijia\ruoyi-ai-main\ruoyi-admin\target\ruoyi-admin.jar" `
  --nail.reception.redis.enabled=false

# 方式 B：开发模式
mvn -pl ruoyi-admin spring-boot:run -Dspring-boot.run.profiles=dev
```

- 端口在 [application.yml](file:///g:/desktop/meijia/ruoyi-ai-main/ruoyi-admin/src/main/resources/application.yml#L4)（`server.port: 6039`）。
- IDEA 运行需使用 **@argfile (Java 9+)** 缩短命令行，否则 Windows 报 `CreateProcess error=206`。
- 健康检查：`GET /auth/tenant/list` 返回 `code:200`。

### 4.2 管理后台（端口 5666）

```powershell
cd g:\desktop\meijia\ruoyi-admin-web
corepack enable
pnpm install
pnpm -F @vben/web-antd run dev
```

- `/api` 代理已指向 `http://127.0.0.1:6039`（`apps/web-antd/vite.config.mts`）。
- 一键脚本：`ruoyi-admin-web\start-dev.bat`。
- 默认账号：`admin / admin123`。

### 4.3 消费者小程序

```powershell
cd g:\desktop\meijia\ruoyi-consumer-uniapp
pnpm install
# 微信小程序：用微信开发者工具导入 dist\dev\mp-weixin
pnpm dev:mp-weixin
# H5 联调
pnpm dev:h5
```

关键环境变量 [.env](file:///g:/desktop/meijia/ruoyi-consumer-uniapp/.env)：

| 变量 | 作用 |
| :--- | :--- |
| `VITE_API_BASE` | 后端网关地址（本地 `http://localhost:6039`） |
| `VITE_SITE_KEY` | 站点键：H5 默认 `h5`，小程序默认 `wechat-mini` |
| `VITE_VIEWER_URL` | 3D 体验 H5 地址（本地 `http://localhost:5677`；生产必须 HTTPS 业务域名） |
| `VITE_SHOW_DEV_CODE` | 是否展示 dev 短信验证码（仅本地） |
| `VITE_DEV_MOCK_PAY` | 是否显示模拟支付（仅本地） |

### 4.4 3D/AR 试戴 H5（端口 5677）

```powershell
cd g:\desktop\meijia\ruoyi-viewer-web
pnpm dev      # 会先执行 weights 脚本拷贝 handpose wasm 与 U-Net 模型到 public/models
```

页面：`/tryon`（AR 实时试戴）、`/viewer3d`、`/measure`、`/segment`、`/gate`（真机环境闸门）。

---

## 五、后端架构约定

### 5.1 接口命名空间

| 前缀 | 使用者 | 鉴权 |
| :--- | :--- | :--- |
| `/nail/**` | 管理后台 | sa-token（后台） |
| `/open/nail/**` | 消费者端 | 自研消费者会话 `X-Nail-Token`（部分接口 `@SaIgnore` + 自定义拦截） |
| `/nail/channels/**`、`/nail/payments/wechat/**`、`/nail/logistics/**` | 外部回调 | 签名校验 |

消费者接口控制器示例：[ConsumerAiArtworkController.java](file:///g:/desktop/meijia/ruoyi-ai-main/ruoyi-modules/ruoyi-nail/src/main/java/org/ruoyi/nail/social/controller/ConsumerAiArtworkController.java)（`@SaIgnore` + `@RequestMapping("/open/nail")`）。

### 5.2 消费者会话体系

实现见 `org.ruoyi.nail.consumer.security`：
- 固定头名 `X-Nail-Token`，sa-token 不回退读 `Authorization`/Cookie。
- 站点键 `siteKey` 区分 `h5` / `wechat-mini`，登录态存 Redis。
- 所有 POST 必须带 `X-Request-Id`（格式 `[A-Za-z0-9_-]{16,64}`，前端用 UUID）。

### 5.3 统一响应

- 后端返回 `R<T>`：`{ code, message, data, requestId }`。
- 前端统一解包（小程序见 [request.ts](file:///g:/desktop/meijia/ruoyi-consumer-uniapp/src/utils/request.ts#L88-L99)），`code !== 200` 抛错，401 清会话跳登录。

### 5.4 ID 与并发

- **雪花 ID 必须序列化为字符串**（防止前端 Number 精度丢失）。
- 写操作普遍带 `version` 乐观锁；确认式写入需具备重放安全性。
- 时间列是 `DATETIME(3)`（毫秒），查询谓词要下推 SQL，不要取出后在 Java 比较。

### 5.5 错误码

见 `org.ruoyi.nail.shared.exception.NailErrorCode`。常见：409 表示状态机冲突（如档案已提交仍写入）、400 参数错误、401 会话失效。

### 5.6 数据访问

- 主用 MyBatis-Plus；部分统计/复杂查询用 `JdbcTemplate`。
- 注意 `JdbcTemplate` 对 `DATETIME(3)` 返回 `LocalDateTime` 而非 `Timestamp`，禁止盲目强转。

---

## 六、数据模型

数据库总量 227 张，`nail_*` 约 140 张，按域分组：

| 域 | 代表表 |
| :--- | :--- |
| 消费者与身份 | `nail_consumer`、`nail_consumer_identity`、`nail_consumer_profile_ext`、`nail_consumer_address`、`nail_consumer_consent`、`nail_consumer_merge_*` |
| 手部档案 | `nail_hand_profile`、`nail_hand_profile_version`、`nail_hand_photo`、`nail_hand_measurement`、`nail_hand_measurement_size`、`nail_hand_calibration`、`nail_measure_task` |
| AI 创作 | `nail_creation_task`、`nail_creation_result`、`nail_creation_reference`、`nail_consumer_ai_artwork`、`nail_design_ai_budget`、`nail_design_ai_call` |
| 设计会话 | `nail_consumer_design_session`、`nail_design_version`、`nail_design_review`、`nail_design_handoff`、`nail_design_attempt` |
| 3D 体验 | `nail_experience_3d_task`、`nail_experience_3d_asset`、`nail_experience_3d_artifact`、`nail_experience_3d_event`、`nail_experience_3d_audit` |
| 商品与服务 | `nail_product`、`nail_product_sku`、`nail_service`、`nail_service_variant`、`nail_style_asset`、`nail_style_reference` |
| 交易 | `nail_quote`、`nail_order`、`nail_order_item`、`nail_order_transition`、`nail_payment_order`、`nail_payment_transaction`、`nail_refund_order`、`nail_coupon` |
| 履约 | `nail_assignment_event`、`nail_production_task`、`nail_production_progress`、`nail_quality_inspection`、`nail_quality_item`、`nail_shipment`、`nail_logistics_event` |
| 售后 | `nail_after_sale`、`nail_after_sale_action`、`nail_after_sale_evidence`、`nail_after_sale_rule` |
| 门店运营 | `nail_artisan`、`nail_artisan_skill`、`nail_artisan_capacity`、`nail_schedule_slot`、`nail_appointment`、`nail_waitlist`、`nail_touch_task` |
| AI 接待 | `nail_conversation`、`nail_channel_message`、`nail_knowledge_document`、`nail_knowledge_entry`、`nail_reception_run`、`nail_reception_eval_result`、`nail_reception_tenant_mode` |
| 文化 IP | `nail_culture_element`、`nail_culture_element_version`、`nail_culture_asset`、`nail_culture_ip`、`nail_culture_license`、`nail_culture_usage_log` |
| 社区 | `nail_community_post`、`nail_community_comment`、`nail_community_reaction`、`nail_story_card` |
| 基础设施 | `nail_outbox_event`、`nail_notification`、`nail_notification_template`、`nail_tenant_feature`、`nail_agreement`、`nail_mp_banner` |

---

## 七、关键链路

### 7.1 AI 生图（同步直出）

```
小程序 POST /open/nail/ai/generate
  → ConsumerAiArtworkController
  → CreationPipelineService（FAST / STUDIO_2STAGE / BEST_OF_N）
  → CreationPromptCompiler.compile（按模型选 Profile）
  → NailPromptEnricher.enrichForPrompt（口语补全）
  → StyleAnchorLibrary 自动挂载母版图（ON_HAND 无参考图时）
  → VolcengineImageProvider（主模型失败按 fallback 降级）
  → 落库 nail_consumer_ai_artwork → 返回 resultImageUrl
```

要点：
- 请求体 `modelTier` 可做**请求级模型切换**：`SEEDREAM_5_5` / `SEEDREAM_5_0_PRO` / `HYBRID_PRO_55`，传了就自动走 pipeline。
- 5.5 与 5.0 Pro 在 `ON_HAND` 路径共用同一编译模板（`CreationPromptCompiler.onHandPreamble` 分支合并）。
- 5.0 端点面积硬约束：3,686,400 ~ 4,624,220 px（1.5K/4K 会被 400 拒绝）。

### 7.2 手部建档与测量

```
建档 createProfile → 上传 handPhoto（鉴权读取）→ A4 校准（OpenCV）→ 测量写 result_json
→ 服务端换算 pixelsPerMM → 提交档案（SUBMITTED，之后禁写）→ 版本快照
```

- 端侧可跑 RF-DETR-Seg / U-Net 分割，模型导出固定 312×312（RF-DETR）或 256×256（U-Net）。
- 前后端都需处理 EXIF 方向。

### 7.3 订单与支付

```
报价 createQuote → 下单 createOrder → 收银台 paymentCashier → prepay
→ 微信回调 /nail/payments/wechat → 支付单转 PAID → 订单流转 → 派单 → 生产 → 发货 → 签收
```

- 支付、退款、订单状态、结算的**最终写入必须由领域服务或人工确认**，AI 不得直接执行。
- Mock 支付仅开发环境可用（`nail.payment.mock-checkout-enabled=true`）。

### 7.4 售后

`applyAfterSale` → 上传凭证 `uploadEvidenceFile` + `addAfterSaleEvidence` → 后台处理 → 状态流转（`nail_after_sale_action` 留痕）。

### 7.5 3D/AR 试戴

```
小程序 experience/index → createExperienceTask（申请 design grant）
→ web-view 打开 viewer-web（VITE_VIEWER_URL）
→ TryonPage：摄像头 → MediaPipe 手部关键点 → 端侧分割 → 甲面贴合渲染
→ postExperienceEvent 埋点 → 产物落 nail_experience_3d_artifact
```

---

## 八、AI 能力配置

| 项 | 说明 |
| :--- | :--- |
| 大模型配置 | 数据库 `chat_model` 表（`category=image/chat/embedding`），`api_host` 不要带尾随路径 |
| 生图模型 | `nail.creation.*`，主 5.5、`pro-model` 5.0 Pro、`fallback-models` |
| API Key | 环境变量 `VOLC_ARK_API_KEY`（**不入库、不入代码**） |
| Prompt 体系 | `CreationPromptCompiler`（静态模板）+ `CreationPromptDirector`（LLM 视觉导演，可关闭） |
| 质量闸门 | `nail.creation.quality-gate.enabled`（默认 false） |
| 母版图 | `ruoyi-ai-main/data/style-anchors/*.jpg`，按「甲型 × 风格 × 肤色」自动匹配 |
| RAG | Redis Stack 6380，知识文档在后台「接待知识库」上传 |

---

## 九、前端开发规范

### 9.1 管理后台

- 页面放 `apps/web-antd/src/views/nail/<模块>/index.vue`，API 集中放 `src/api/nail/*.ts`。
- 菜单是**数据库动态菜单**（`sys_menu`），新增页面需同步插入菜单与权限标识。
- 复用组件：`views/nail/components/`（`page-header`、`filter-bar`、`status-tag`、`detail-section`、`help-hint`）。
- 菜单组件路径形如 `nail/orders/index`，与文件路径一一对应。

### 9.2 消费者小程序

- 页面注册在 `src/pages.json`；主包保持精简，重功能放 `pages-sub` 分包。
- 所有请求经 `utils/request.ts`，禁止直接 `uni.request`（会丢 `X-Nail-Token` / `X-Request-Id`）。
- 平台差异用条件编译：`// #ifdef MP-WEIXIN` / `// #ifndef MP-WEIXIN`。
- 图片资源用 `resolveMediaUrl` 拼基址；需鉴权的图片用 `fetchImageBase64`。

### 9.3 viewer-web

- 模型权重放 `public/models/`，由 `scripts/copy-*.mjs` 在 dev 前自动拷贝。
- 不要启用 COOP/COEP：会破坏 ORT Web 多线程 WASM 加载。
- 推理提供程序（WebGPU / WASM）必须在会话创建前探测并固定，运行时不切换。

---

## 十、测试

| 层 | 方式 |
| :--- | :--- |
| 后端单测 | `mvn -pl ruoyi-modules/ruoyi-nail test`；Testcontainers 需加 `-Dnail.test.mysql.image=mysql:8.0.33` |
| 小程序/工具单测 | `node --test test/*.test.mjs`（包源码 import 必须带 `.ts` 扩展名） |
| viewer 单测 | `cd ruoyi-viewer-web && pnpm test` |
| 端到端 | `docs/script/sql/nail/demo/tools/verify-measure-chain.ps1`（登录→consent→上传→测量→确认） |
| 真机闸门 | viewer `/gate` 页面（安全上下文、摄像头、性能、桥接） |

接入新功能前建议先跑对应单测；涉及手部测量/指甲分割的改动必须回归 Dice 与 ±1mm 精度。

---

## 十一、构建与部署

```powershell
# 后端
cd ruoyi-ai-main
mvn -DskipTests package
# 产物：ruoyi-admin/target/ruoyi-admin.jar

# 管理后台
cd ruoyi-admin-web
pnpm build

# 小程序（微信）
cd ruoyi-consumer-uniapp
pnpm build:mp-weixin

# 3D viewer
cd ruoyi-viewer-web
pnpm build

# Docker 一体化（MySQL + Redis + 后端 + 前端）
cd ruoyi-ai-main
docker compose -f docs/docker/ruoyi-ai/docker-compose-all.yaml up -d
# 本地依赖服务（MinIO / Redis Stack 等）：docker compose -f deploy/docker-compose.yml up -d
```

> 修改依赖模块后，务必清理 `ruoyi-admin/target/ruoyi-admin.jar` 再打包，增量构建可能保留旧 jar。

---

## 十二、常见问题与已知约束

| 现象 | 原因 / 处理 |
| :--- | :--- |
| `CreateProcess error=206` | IDEA 用 @argfile 启动；或改用 jar 方式 |
| 后端启动即失败，6380 连接错误 | Docker Desktop 未启动，Redis Stack/MinIO 容器未拉起；或用 `--nail.reception.redis.enabled=false` 临时关闭 |
| `Port 6039 was already in use` | 已有旧实例，先结束进程再启动 |
| 前端依赖装不上 | 必须用 pnpm；npm 不支持 `workspace:*` |
| 后台改包源码不生效 | 被 Vite 预打包，需在 `optimizeDeps.exclude` 排除或用源码入口 |
| Vite 报 EBUSY 退出 | `public/models/**`、`public/test/**` 写入触发，需加入 `server.watch.ignored` 或用 `vite build` |
| 小程序 401 | 请求未带 `X-Nail-Token`，或用了 `Authorization` |
| 手部档案写入 409 | 档案已 `SUBMITTED`，需复用照片或新建档案 |
| 雪花 ID 前端精度丢失 | 后端应序列化为字符串，前端保持 string |
| 生图 400 | 尺寸面积不在 3,686,400~4,624,220 内，或模型端点欠费/关闭 |
| 测量任务全部 PROCESSING_FAILED | 时间列 `LocalDateTime` 强转问题，谓词要下推 SQL |
| Windows 下训练/推理死锁 | PyTorch DataLoader 设 `num_workers=0` |
| SQL 性能优化 | 加索引前先在 staging 验证，PR 附前后耗时对比 |

---

## 十三、开发约定与安全红线

1. **AI 只做建议**：不得由 AI 直接写支付、退款、订单状态、结算。
2. **密钥不入库不入代码**：`VOLC_ARK_API_KEY`、微信 AppSecret、支付密钥一律走环境变量。
3. **消费者隐私**：手部照片、手机号、地址必须走鉴权接口，日志脱敏，导出/删除走工单。
4. **幂等与重放**：确认类接口必须可安全重放；金额比较用 `BigDecimal.compareTo`。
5. **提交规范**：一个 PR 只做一件事；涉及 DB 变更需附 SQL 脚本（`docs/script/sql/nail/Vxxx__*.sql`）与回滚说明。
6. **前后端契约**：接口字段变更需同步三端类型定义与文档，避免 `code`/`message` 混用 `msg`（前端已做兼容）。
