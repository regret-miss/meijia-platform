# LikeAdmin 功能接入 RuoYi 实施指南

- 版本：v1.0
- 状态：实施规范
- 前提：以 [长期开发总纲](AI美甲经营助手-长期开发总纲.md) 为准

## 1. 结论：不是把 LikeAdmin 合并到 RuoYi

LikeAdmin 的美甲创作功能要以“内部创作服务”方式接入 RuoYi，不是复制其 Maven 模块、表、Controller、后台页面或 Sa-Token 配置到 RuoYi。

正确的调用链如下：

```text
RuoYi 管理端
  -> RuoYi /nail/creation/**
  -> ruoyi-nail creation 域
  -> HMAC 签名私网请求
  -> LikeAdmin /internal/v1/creation/**
  -> LikeAdmin 既有 Prompt / Provider / Worker / 后处理
  -> nail_creation 临时结果
  -> RuoYi 轮询或接收回调，写 nail_creation_task 投影
  -> 门店确认采纳
  -> RuoYi 存 MinIO 正式资产，写 nail_style_asset
```

这样保留 LikeAdmin 已经完成的生图能力，同时由 RuoYi 统一门店用户、租户、权限、审计、款式库和唯一后台。

## 2. 功能逐项处理表

| LikeAdmin 现有能力 | 现有代码 | RuoYi 如何使用 | 实施动作 |
| --- | --- | --- | --- |
| 文生图/图生图 | `NailAiTaskService.createInternal` | RuoYi 创建创作任务 | 将服务方法抽为内部入口；由内部请求传租户、操作人、请求 ID |
| 火山引擎调用 | `NailImageProvider`、`VolcengineNailImageProvider` | 创建服务实际调用模型 | 原样保留，不在 RuoYi 重复接 SDK |
| 美甲提示词编译 | `NailPromptCompiler` | 输入美甲风格、甲型、工艺、排版、趋势预设 | 原样保留；RuoYi DTO 与其字段一一映射 |
| 异步任务 | `NailAiWorker` | 创建后后台处理并恢复队列 | 原样保留；增加任务租户过滤、回调和并发监控 |
| 图片后处理/美学分 | `NailImagePostProcessor`、评分器 | 在结果列表展示评分 | 原样保留；评分不是自动采纳依据 |
| 临时素材与结果 | `la_nail_asset`、`la_nail_ai_result` | 仅用于生成过程和结果读取 | 保留在 `nail_creation`；正式采纳后才进入 RuoYi |
| 结果采纳 | `NailAiTaskService.adopt` | RuoYi 建立正式款式资产 | RuoYi 重写资产入库；LikeAdmin 只记录 `ruoyi_asset_id` |
| 管理端创作页面 | LikeAdmin `admin` 下页面 | RuoYi 官方管理端 AI 款式创作页 | 不复用页面，按 RuoYi 前端体系重做 |
| 资产管理页面 | `NailAssetController` | RuoYi 款式库 | 不复用 Controller 和表；RuoYi 使用 `nail_style_asset` |
| 公开创作、会员和登录桥 | `NailPublicAiController`、`NailMember*`、`NailCreationBridge*` | 不属于门店经营后台 | P0/P1 不接入；生产路由关闭 |
| LikeAdmin 菜单权限 | `la_system_auth_menu` SQL | RuoYi 角色与菜单 | 不迁移，重建 RuoYi `sys_menu`/权限码 |

## 3. 两侧必须新增的代码

### 3.1 LikeAdmin：保留创作内核，新增内部适配层

在 `G:\desktop\likeadmin_java-master\server\like-admin\src\main\java\com\mdd\admin\nail` 新增：

```text
internal/
  InternalCreationController.java
  InternalCreationService.java
  InternalRequestAuthenticationFilter.java
  InternalRequestSignatureVerifier.java
  dto/
    InternalCreateTaskRequest.java
    InternalTaskResponse.java
    InternalResultResponse.java
    InternalAdoptionRequest.java
```

内部层只能调用 `NailAiTaskService`、`NailAiWorker`、`NailAssetStorage` 等领域服务，不得依赖：

- `LikeAdminThreadLocal`
- `NailMemberAuthService`
- `nail-member-token` Cookie
- `NailCreationBridgeService`
- `/api/nail/public/**` 或 LikeAdmin 后台路由

**必须完成的服务改造：**

1. 为 `NailAiTaskService` 新增内部创建方法，例如 `createInternal(InternalCreateTaskCommand command)`。
2. 该方法写入 `tenant_id`、`request_id`、`operator_id`，并将 `(tenant_id, request_id)` 作为幂等键。
3. 任务详情、结果读取和采纳确认均必须以 `taskId + tenantId` 查询，找不到与跨租户一律返回 404，不能返回“无权限”来泄漏任务存在。
4. 当前 Worker 读取参考图时要从内部请求提供的临时输入或受限下载 URL 获取；不得相信浏览器传入 URL。
5. Worker 完成后，优先回调 RuoYi；若回调失败，RuoYi 可轮询查询。回调必须带同样的 HMAC、任务 ID、租户 ID、状态和结果摘要。

### 3.2 RuoYi：创建代理和正式资产领域

在 `G:\desktop\ruoyi-ai-main\ruoyi-ai-main\ruoyi-modules\ruoyi-nail\src\main\java\org\ruoyi\nail\creation` 新增：

```text
api/
  NailCreationController.java
  NailCreationCallbackController.java
application/
  CreationApplicationService.java
  CreationAdoptionService.java
client/
  CreationClient.java
  HmacCreationRequestSigner.java
  CreationClientProperties.java
domain/
  CreationTask.java
  CreationTaskStatus.java
  CreationResult.java
  CreationRequest.java
  CreationResultAdoption.java
mapper/
  NailCreationTaskMapper.java
  NailStyleAssetMapper.java
```

RuoYi 的 `NailCreationController` 只暴露以下管理端 API：

| RuoYi API | 用途 | 权限/特性 |
| --- | --- | --- |
| `POST /nail/creation/tasks` | 创建创作任务 | `nail:creation:create` + `nail.creation` |
| `GET /nail/creation/tasks` | 任务列表 | `nail:creation:list` |
| `GET /nail/creation/tasks/{id}` | 任务/结果详情 | `nail:creation:query` |
| `POST /nail/creation/tasks/{id}/refresh` | 手动刷新状态 | `nail:creation:query` |
| `POST /nail/creation/results/{resultId}/adopt` | 采纳为正式款式资产 | `nail:creation:adopt` |
| `POST /internal/v1/nail/creation/callbacks` | 创建服务回调 | 服务签名，不面向浏览器 |

控制器不应将创建服务的 URL、`source_task_id`、原始结果存储路径、供应商错误全文或签名响应直接输出给前端。

## 4. 数据库执行顺序

### 4.1 LikeAdmin 数据库：先改造再接入

目标库为 `nail_creation`。先在 MySQL 8 测试环境执行：

`G:\desktop\likeadmin_java-master\sql\nail_ai_v11_internal_ruoyi.sql`

该迁移的意义：

```text
la_nail_ai_task
  + tenant_id       RuoYi 门店租户
  + request_id      RuoYi 请求幂等键
  + operator_id     RuoYi 用户 ID（BIGINT，不能复用旧 int creator_id）

la_nail_ai_result
  + ruoyi_asset_id  采纳后的 nail_style_asset ID
```

旧记录保持 `tenant_id = NULL`。不要给旧资产“猜测”门店；没有明确资产归属的历史数据永远不参与 RuoYi 门店查询。

### 4.2 RuoYi 数据库：任务投影和正式资产

目标库为 `nail_platform`。执行：

`docs\script\sql\nail\V001__nail_p0_schema.sql`

关键表职责：

| 表 | 写入方 | 作用 |
| --- | --- | --- |
| `nail_creation_task` | RuoYi | 创建服务任务的门店侧投影和状态查询 |
| `nail_style_asset` | RuoYi | 采纳后的正式款式资产，唯一供门店使用的资产库 |
| `nail_tenant_feature` | RuoYi | 为每个门店启用/关闭 `nail.creation` |

必须保证：

- `nail_creation_task` 使用 `(tenant_id, request_id)` 和 `(tenant_id, source_task_id)` 唯一约束。
- 创建服务任务 ID 作为 `source_task_id` 字符串保存，不能当成 RuoYi 雪花 ID 使用。
- 创建服务 `PARTIAL_SUCCEEDED` 映射为 RuoYi `SUCCEEDED`，但 `result_count` 记录实际成功数量，并在页面显示“部分结果已生成”。

## 5. 内部 API 的实现规则

机器可读定义以 [creation-internal-v1.yaml](contracts/creation-internal-v1.yaml) 为准。需要实施的接口是：

| LikeAdmin 内部 API | RuoYi 调用时机 | 关键行为 |
| --- | --- | --- |
| `POST /internal/v1/creation/tasks` | 店员提交创作 | `202` 返回 `sourceTaskId`，同请求 ID 重试返回同任务 |
| `GET /internal/v1/creation/tasks/{taskId}` | 列表刷新、失败回调补偿 | 以 `X-Tenant-Id` 限制任务可见性 |
| `GET /internal/v1/creation/tasks/{taskId}/results/{resultId}/content` | 采纳结果前 | 私网原始字节流；RuoYi 服务端读取并写 MinIO |
| `POST /internal/v1/creation/tasks/{taskId}/results/{resultId}/adoption` | RuoYi 正式资产创建成功后 | 保存 `ruoyi_asset_id`，操作幂等 |
| `POST /internal/v1/nail/creation/callbacks` | Worker 完成后 | 创建服务调用 RuoYi；失败可重试，RuoYi 按事件 ID 去重 |

签名原文必须是：

```text
HTTP_METHOD + "\n" + PATH + "\n" + TIMESTAMP + "\n" + NONCE + "\n" + SHA256(UTF-8_BODY)
```

所有内部请求均带以下 Header：

```text
X-Request-Id
X-Tenant-Id
X-Creation-Timestamp
X-Creation-Nonce
X-Creation-Key-Id
X-Creation-Signature
```

接收端先验签、再验证 300 秒时间窗、再以 Redis 记录 `keyId:nonce` 防重放，最后才反序列化业务对象。失败请求不触发 Worker。

## 6. RuoYi 创建与采纳的详细流程

### 6.1 创建任务

```text
1. 前端提交 prompt、甲型、工艺、风格、比例、清晰度、数量、可选参考资产 ID。
2. RuoYi 校验登录、租户、nail.creation 特性、权限、每租户并发额度、X-Request-Id。
3. 若含参考资产：RuoYi 校验资产属于当前租户、版权允许、AI 可用；生成一次性受限下载 URL 或上传临时副本。
4. RuoYi 插入 nail_creation_task，状态 QUEUED，记录 requestId 和操作人。
5. RuoYi 对内部创建请求签名并调用 LikeAdmin。
6. LikeAdmin 对 (tenantId, requestId) 幂等创建 la_nail_ai_task，状态 QUEUED，并提交后触发 Worker。
7. RuoYi 回写 source_task_id；若第 6 步超时，保留本地任务并按同一 requestId 安全重试/查询。
8. 前端仅轮询 RuoYi 的任务详情，不轮询 LikeAdmin。
```

创建任务事务边界只覆盖 RuoYi 本地投影。跨服务调用不使用分布式事务；网络超时依靠请求 ID 幂等和状态查询恢复。

### 6.2 任务完成和状态同步

```text
1. LikeAdmin Worker 以 QUEUED -> RUNNING -> SUCCEEDED/PARTIAL_SUCCEEDED/FAILED 更新任务。
2. Worker 写每一张 NailAiResult 后，向 RuoYi 回调最终状态和结果摘要。
3. RuoYi 验签、按 callbackEventId 或 taskId+status+completedAt 去重。
4. RuoYi 更新 nail_creation_task 的状态、结果数、失败摘要和 last_synced_time。
5. 回调失败时 LikeAdmin 至少重试 3 次指数退避；RuoYi 定时扫描非终态任务作为补偿。
6. RuoYi 页面展示投影状态，允许用户手动刷新，但不允许从 RuoYi 重复提交模型任务。
```

状态标准化：

| LikeAdmin | RuoYi | 页面说明 |
| --- | --- | --- |
| `QUEUED` | `QUEUED` | 等待生成 |
| `RUNNING` | `RUNNING` | 正在生成 |
| `SUCCEEDED` | `SUCCEEDED` | 生成完成 |
| `PARTIAL_SUCCEEDED` | `SUCCEEDED` + `partial=true` | 部分图片完成 |
| `FAILED` | `FAILED` | 展示脱敏失败摘要，可重新创建 |
| `CANCELLED`（后续） | `CANCELLED` | 已取消 |

### 6.3 采纳为 RuoYi 正式款式资产

```text
1. 店员在 RuoYi 结果页面点击采纳，提交 X-Request-Id 和资产元数据。
2. RuoYi 校验任务、结果和用户均属于当前 tenantId，结果状态必须可采纳。
3. RuoYi 服务端从 LikeAdmin 内部内容接口读取结果字节，校验 MIME、尺寸、文件大小和 SHA-256。
4. RuoYi 写入 MinIO：tenant/{tenantId}/style-assets/{assetId}/original 与缩略图。
5. RuoYi 事务内创建 nail_style_asset，来源为 AI_CREATION，记录 source_creation_task_id。
6. 提交后调用 LikeAdmin adoption 接口，写 ruoyi_asset_id；若失败，记录待补偿事件而不删除正式资产。
7. 资产出现在 RuoYi 款式库，按 RuoYi 权限和短期签名 URL 访问。
```

采纳操作的最终事实在 RuoYi。LikeAdmin 标记失败只能影响补偿任务，不能使已入库的 RuoYi 正式资产丢失。

## 7. 不应直接搬运的 LikeAdmin 代码

以下代码不能直接复制到 `ruoyi-nail`：

| LikeAdmin 内容 | 原因 | RuoYi 替代 |
| --- | --- | --- |
| `NailAiController`、`NailAssetController` | 依赖 LikeAdmin ThreadLocal、权限和响应类型 | RuoYi Controller + Sa-Token 权限码 |
| `NailPublicAiController` | 面向访客，按 IP 限流和 public token | P0 不提供公开创作 |
| `NailMember*` | 第二套会员/登录体系 | RuoYi `sys_user`、租户和角色 |
| `NailCreationBridge*` | 用于浏览器在 LikeAdmin 登录和回填 | 服务间 HMAC 请求 |
| `la_system_auth_menu` SQL | LikeAdmin 菜单模型 | RuoYi `sys_menu` 与套餐菜单 |
| `la_nail_asset` 正式资产语义 | 不具备 RuoYi 租户和经营归属 | `nail_style_asset` |
| LikeAdmin `creator_id int` | 与 RuoYi `Long` 用户 ID 不兼容 | `operator_id BIGINT` |

## 8. 实施任务拆分与验收

### Sprint C1：创建服务内部化

- [ ] 在 MySQL 8 测试库执行 v11 迁移。
- [ ] 增加内部签名认证、nonce 防重放、私网路由限制。
- [ ] 增加 `InternalCreationController` 的创建、查询、内容读取、采纳确认接口。
- [ ] 抽离 `NailAiTaskService` 的内部命令，去除 ThreadLocal/Cookie 依赖。
- [ ] 给任务查询、Worker 恢复和结果查询加入强制 `tenant_id` 条件。
- [ ] 增加 RuoYi 回调与 3 次退避重试。

**验收**：重复 `requestId` 创建只产生一个任务；篡改签名/过期时间/重复 nonce 被拒绝；一个租户不能读取另一租户任务和结果；Worker 继续能生成和恢复任务。

### Sprint C2：RuoYi 创作代理

- [ ] 完成 `CreationClient`、配置、签名器和异常映射。
- [ ] 创建 `nail_creation_task` 实体、Mapper、服务和定时补偿。
- [ ] 完成 `/nail/creation/tasks` 创建、列表、详情、刷新接口。
- [ ] 完成内部回调 Controller 及回调去重。
- [ ] 实现创建任务的特性码、角色权限、租户配额与操作审计。

**验收**：RuoYi 页面创建后只通过 RuoYi 获取状态；模拟网络超时后以同一请求 ID 恢复为单任务；关闭 `nail.creation` 后接口和菜单都不可用。

### Sprint C3：正式资产采纳

- [ ] 实现结果内容私网读取、MIME/大小/SHA-256 校验和病毒扫描钩子。
- [ ] 实现 MinIO 正式路径、缩略图、`nail_style_asset` 写入和资产审计。
- [ ] 实现创建服务采纳确认的补偿任务。
- [ ] 在 RuoYi 管理端完成任务列表、结果预览、采纳表单和款式库联动。

**验收**：采纳后只在 RuoYi 款式库出现正式资产；重复采纳不产生第二份资产；创建服务临时文件被删除后，RuoYi 正式资产仍可读取。

### Sprint C4：生产隔离与灰度

- [ ] Nginx 移除 LikeAdmin `admin`、`nail-site`、`/api/nail/public/**` 的生产暴露。
- [ ] 创建服务只开放 Docker 私网端口。
- [ ] 配置 `nail.creation` 为默认关闭，先在内部租户启用，后按门店灰度。
- [ ] 补齐任务积压、失败、耗时、生成次数、采纳率、成本和回调失败监控。

**验收**：浏览器网络面板没有 LikeAdmin 主机、Cookie、Token 或内部 URL；创建服务不可用时 RuoYi 创作显示可重试失败，预约/接待/核销完全不受影响。

## 9. 现在的实际执行顺序

1. 不改 RuoYi 与 LikeAdmin 的现有公开 Controller；先把 v11 迁移在 MySQL 8 测试环境跑通。
2. 先完成 LikeAdmin `InternalCreationController` 和签名过滤器，写契约测试。
3. 再实现 RuoYi `creation` 域 Client、任务投影和回调入口。
4. 使用 Mock Provider 或测试模型跑创建、查询、回调、采纳全链路。
5. 接入真实火山引擎密钥并限制一个内部租户、并发 1。
6. 通过租户隔离、回放、回调失败和创建服务下线演练后，才开放给种子门店。

任何一步不通过，不进入下一步。不要因为前端页面完成而提前开放创建服务。

