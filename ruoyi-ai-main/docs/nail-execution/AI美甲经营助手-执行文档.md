# AI 美甲经营助手执行文档

- 版本：v1.0
- 日期：2026-08-31
- 状态：待项目启动
- 适用范围：3-5 家门店 P0 试点

> 本文是快速执行摘要。长期开发、技术演进和需求变更以 [AI美甲经营助手-长期开发总纲.md](AI美甲经营助手-长期开发总纲.md) 为唯一依据。

## 1. 执行目标

在 12 周内，以 RuoYi-AI 3.1.0 为唯一经营主系统和唯一门店管理后台，交付可试点的美甲经营闭环：客户咨询、客户沉淀、排班预约、到店核销、消费回写、提醒触达、人工接管和 AI 款式创作。

P0 验收目标：AI 30 秒内响应率不低于 95%，咨询到预约转化率不低于 30%，新客企业微信沉淀率不低于 80%，租户间数据越权为零。

## 2. 已确定的架构

```text
店主 / 店长 / 技师
        |
RuoYi-AI 官方管理端（唯一用户后台）
        |
RuoYi-AI 后端 + ruoyi-nail 业务模块
        |
nail_platform: MySQL 8 + Redis + Weaviate + MinIO
        |
私网签名 API
        |
nail-creation: LikeAdmin 创作服务 + nail_creation 数据库
```

### 不可违反的边界

1. 门店、员工、服务、价格、客户、预约、消费、提醒、套餐和款式正式资产以 RuoYi 为唯一事实来源。
2. LikeAdmin 仅保留生图 Provider、提示词编译、异步 Worker、后处理、临时素材、任务和模型原始结果。
3. 两个服务各自连接独立数据库，禁止跨库 SQL、共享 ORM 实体和共享登录态。
4. 浏览器只访问 RuoYi；不保留 LikeAdmin Cookie，不 iframe 嵌入 LikeAdmin，不开放 LikeAdmin 后台给门店用户。
5. 所有经营表、缓存、向量检索和对象路径都必须携带 `tenant_id`。

完整决策记录见 [ADR-001](ADR-001-primary-system.md)。

## 3. 仓库落位

| 位置 | 作用 | 当前动作 |
| --- | --- | --- |
| `ruoyi-modules/ruoyi-nail` | 美甲经营领域模块 | 已创建 Maven 骨架并加入聚合 |
| `ruoyi-admin` | RuoYi 后端启动模块 | 已增加 `ruoyi-nail` 依赖；不是前端目录 |
| 同级独立前端目录 | 匹配 3.1.0 的官方 RuoYi-AI 管理端 | 待拉取，建议命名 `ruoyi-ai-admin-web` |
| `G:\desktop\likeadmin_java-master` | `nail-creation` 内部创作服务 | 待增加内部 v1 Controller 和签名校验 |

`ruoyi-admin` 已在当前后端工程存在，不能被官方管理端前端源码覆盖。前端必须以独立工作区维护，但它是门店用户唯一看到的后台。

## 4. P0 功能范围

### 4.1 门店、权限和商品

- `sys_tenant` 表示试点门店；建立极简、标准、连锁套餐和功能特性码。
- 角色为平台管理员、老板、店长、技师；权限由租户隔离加门店/技师数据范围共同控制。
- 建立到店服务、服务变体、零售商品、SKU 和款式资产。P0 只建立零售模型，不上线电商交易。
- 管理端菜单：经营工作台、门店设置、服务与价目表、技师与排班、客户档案、预约、会话处理、款式库、AI 款式创作。

### 4.2 预约与客户经营闭环

- 技师排班、可预约时段、预约创建、取消、改期、候补、到店核销和消费登记。
- 预约状态机：`PENDING_CONFIRM -> BOOKED -> CHECKED_IN`，或从待确认/已预约进入 `CANCELLED`、从已预约进入 `NO_SHOW`。
- 同一时段以 `nail:booking:{tenantId}:{slotId}` 加分布式锁，并以 `booked_count < capacity` 的原子 SQL 更新作为最终防超卖保护。
- 写请求必须有 `X-Request-Id`；预约创建、时段扣减、状态审计和提醒创建必须在一个 MySQL 事务内完成。
- 到店核销是消费流水、客户标签、上次到店时间和补甲周期的唯一可信触发点。

### 4.3 渠道和 AI 接待

- 定义 `ChannelMessage`、`ChannelContact` 和 `ChannelAdapter`。开发期实现 `MockChannelAdapter`；企微资质完成后增加真实 Adapter，不改业务域代码。
- 回调处理：验签 -> 原始消息幂等落库 -> 快速确认 -> 异步处理 -> 审计日志。
- 价格、地址、营业时间、时长、排班等确定性问题优先走规则或工具；模糊咨询、款式推荐和开放问答才进入 Agent。
- Agent 仅可调用查价格、查排班、创建预约、查客户档案、创建人工接管任务。禁止 SQL、直接改订单和无限重试。
- 低置信度、敏感词、投诉、退款、连续未解决或模型故障时，自动创建人工接管任务并通知店长。

### 4.4 触达和创作

- 触达状态：`PENDING`、`SENDING`、`DELIVERED`、`FAILED`、`CANCELLED`；幂等键唯一，最多 3 次指数退避。
- P0 上线 24 小时和 2 小时到店提醒、补甲周期提醒；短信是企业微信不可用时的合规兜底。
- AI 创作由 RuoYi 页面发起、RuoYi 后端代理。创建服务一项任务最多并发 1-2 个，失败不得阻塞接待、预约或核销。

## 5. 数据与迁移执行

先创建两个独立数据库：`nail_platform` 和 `nail_creation`。生产只通过版本化迁移执行，禁止手工建表或修表。

| 数据库 | 迁移文件 | 内容 |
| --- | --- | --- |
| `nail_platform` | [V001__nail_p0_schema.sql](../script/sql/nail/V001__nail_p0_schema.sql) | 21 张 P0 经营表、租户索引、预约/触达/创作幂等约束 |
| `nail_creation` | `G:\desktop\likeadmin_java-master\sql\nail_ai_v11_internal_ruoyi.sql` | 为既有 LikeAdmin 任务补充 `tenant_id`、`request_id`、`operator_id` 与 RuoYi 资产引用 |

旧 `la_nail_ai_task`、`la_nail_ai_result` 记录保持 `tenant_id IS NULL`，不迁移到 RuoYi 的正式资产库。每张新增 `nail_*` 经营表都具备 `tenant_id`，由 RuoYi 多租户拦截器强制过滤。

## 6. LikeAdmin 功能混合方案

| 能力 | 执行方式 |
| --- | --- |
| 火山引擎 Provider、提示词编译、Worker、后处理、美学评分 | 留在 `nail-creation` 服务 |
| 临时参考图、任务结果、审阅记录 | 留在 `nail_creation` 数据库 |
| 任务创建、查询、结果读取、采纳确认 | 改造成 `/internal/v1/creation/**` 私网接口 |
| 租户、操作人、请求 ID | RuoYi 每次调用显式传入，LikeAdmin 持久化 |
| 正式款式资产 | RuoYi 把经确认的结果写到 MinIO 并创建 `nail_style_asset` |
| LikeAdmin 后台、会员、公开创作网站、登录回填 | 不接入门店 P0，生产 Nginx 不暴露 |

服务间请求使用 HMAC-SHA256 签名。请求必须携带时间戳、nonce、key ID 和请求 ID；接收端只接受 300 秒时钟窗口，以 Redis 记录 nonce 防重放。权威接口定义见 [creation-internal-v1.yaml](contracts/creation-internal-v1.yaml)，详细复用矩阵见 [LikeAdmin 集成矩阵](05-likeadmin-integration-matrix.md)。

## 7. 12 周排期

| 周期 | 交付结果 | 完成标准 |
| --- | --- | --- |
| 第 1 周 | 基础环境、安全基线、版本冻结 | 本地/云端 Compose 可启动；无默认密钥；仅 Nginx 对公网 |
| 第 2-3 周 | 租户、套餐、角色、商品和款式库 | 两租户无法读取对方数据、缓存或对象 |
| 第 3-5 周 | 排班、预约、核销、消费回写、看板 | 并发预约不超卖；重复核销不重复记账 |
| 第 5-8 周 | Mock 渠道、会话收件箱、AI 接待与人工兜底 | 重复回调不重复回复；模型异常转人工 |
| 第 8-10 周 | 触达、创作内部 API、功能灰度 | 提醒可追踪、取消、重试和告警；创作故障可隔离 |
| 第 10-12 周 | 自营店两周试运行、3-5 家门店试点 | 满足 P0 指标并完成上线演练 |

每周一锁定工作包和依赖，每周五以真实业务链路演示验收；未通过完成标准的事项不得标记为已完成。

## 8. 上线前检查清单

### 安全与配置

- [ ] RuoYi 演示模式关闭。
- [ ] JWT/Sa-Token、数据库、MinIO、企业微信、短信、模型和服务签名密钥全部从环境变量或密钥管理注入。
- [ ] MySQL、Redis、Weaviate、MinIO、创建服务没有公网端口。
- [ ] 生产没有默认管理员密码、示例密钥或调试公开接口。
- [ ] 创建服务只接受私网与服务签名，未暴露 LikeAdmin 管理后台给门店。

### 可靠性与数据隔离

- [ ] 并发预约验证容量不超卖。
- [ ] webhook 重放、预约/核销/触达/创作重复请求均幂等。
- [ ] Weaviate 检索与对象读取均按租户隔离。
- [ ] LLM 预算和并发超限会降级为规则回复及人工接管。
- [ ] AI、渠道、创作服务任一不可用时，预约和核销仍然可用。

### 测试与试点

- [ ] 单元测试覆盖状态机、时段锁、消费回写、补甲周期、特性码与工具权限。
- [ ] 集成测试覆盖 MySQL/Redis 并发预约、消息重投、触达重试、对象存储和向量隔离。
- [ ] 创作 API 契约、签名、防重放、状态和采纳流程通过双方测试。
- [ ] 端到端跑通咨询到预约、人工接管、核销到提醒、创作采纳到款式库和跨租户拒绝。

## 9. 当前待办与启动顺序

1. 固定 RuoYi、官方管理端、LikeAdmin 三个代码库的 Git SHA 和发布标签。
2. 单独拉取与 RuoYi-AI 3.1.0 匹配的官方管理端；不得覆盖本工程的后端 `ruoyi-admin`。
3. 在 MySQL 8 对 LikeAdmin 完成创作任务、JSON 查询、索引、异步 Worker 和图片流程回归。
4. 实现 LikeAdmin 的 `InternalCreationController` 与 HMAC/nonce 校验，再执行其 v11 迁移。
5. 实现 RuoYi `ruoyi-nail` 的商品、预约、渠道、触达、创作 Client 和管理端页面，按上述周计划验收。
6. 企业微信资质、客户联系 API、回调域名、短信签名与模板同步申请；未完成前只运行 Mock Adapter。

运行参数示例见 [application-nail.example.yml](config/application-nail.example.yml)，发布、监控与验收细节见 [发布与验收标准](04-release-and-acceptance.md)。
