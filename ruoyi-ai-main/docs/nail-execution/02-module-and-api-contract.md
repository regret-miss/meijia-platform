# 模块与 API 契约

## RuoYi 模块结构

```text
ruoyi-modules/ruoyi-nail
  catalog/       服务、变体、商品、SKU、款式资产
  customer/      渠道用户、客户档案、标签、补甲周期
  booking/       排班、时段、预约、候补、核销、消费
  channel/       ChannelAdapter、消息收件、会话、人工接管
  reception/     规则路由、受控 AI 工具、预算和降级
  touch/         提醒任务与发送适配器
  creation/      CreationClient、状态投影、资产采纳编排
  dashboard/     经营指标与预聚合
```

`ruoyi-nail` 不依赖 LikeAdmin 的 Java 包。`ruoyi-admin` 后端启动模块只依赖 `ruoyi-nail` 的 JAR；各子域仅经服务接口协作，禁止 Controller 之间直接调用。

## 对外和内部路由

| 路由 | 调用方 | 认证与边界 |
| --- | --- | --- |
| `/nail/**` | 唯一 RuoYi 管理端 | Sa-Token、租户、权限、特性码 |
| `/open/nail/channels/**` | 渠道回调 | 渠道验签、请求去重、限流；快速确认后异步处理 |
| `/internal/v1/creation/**` | RuoYi 与 `nail-creation` | 私网 + 服务签名 + 时间戳 + nonce；不经公网 Nginx |

公共 API 执行顺序固定为：请求 ID -> 审计日志 -> 限流 -> 认证/验签 -> 租户解析 -> 授权 -> 参数校验 -> 业务处理 -> 统一错误响应。`X-Request-Id` 是所有可写请求的必填头；平台服务在未提供时可以生成，但必须返回该值。

## 创作服务契约

权威机器可读契约在 `contracts/creation-internal-v1.yaml`。RuoYi 发起请求时带 `tenantId`、`operatorId` 和 `requestId`；LikeAdmin 创建服务必须把前三者随任务持久化。调用端不得传递 LikeAdmin 用户 ID、Cookie、前端 URL 或后台凭证。

### 签名规范

- Header：`X-Creation-Timestamp`（Unix 秒）、`X-Creation-Nonce`、`X-Creation-Key-Id`、`X-Creation-Signature`、`X-Request-Id`。
- 签名原文：`METHOD + "\\n" + PATH + "\\n" + TIMESTAMP + "\\n" + NONCE + "\\n" + SHA256(UTF-8 body)`。
- 算法：`HMAC-SHA256`，Base64URL 无填充编码。
- 接收端只接受 300 秒时钟窗口，Redis 以 `keyId:nonce` 防重放直到窗口结束。签名失败、时间窗外和重复 nonce 均返回 401/409，且不进入业务方法。

### 任务状态映射

| 创建服务状态 | RuoYi 投影 | 说明 |
| --- | --- | --- |
| `QUEUED` | `QUEUED` | 已接受，等待 Worker |
| `RUNNING` | `RUNNING` | 正在调用模型或后处理 |
| `SUCCEEDED` | `SUCCEEDED` | 有至少一个结果，等待门店采纳 |
| `FAILED` | `FAILED` | 有可显示但已脱敏的失败原因 |
| `CANCELLED` | `CANCELLED` | 后续可扩展；P0 不承诺模型侧取消 |

采纳不复制 LikeAdmin 的 `la_nail_asset` 作为正式资产。RuoYi 下载或以私网受限读取经确认的结果，写入 MinIO 的 `tenant/{tenantId}/style-assets/{assetId}/...`，然后创建 `nail_style_asset`。LikeAdmin 仅将结果标记为已采纳并保存关联引用。

## 受控 AI 工具

| 工具 | 权限 | 不变量 |
| --- | --- | --- |
| `queryPrice` | 当前租户 | 只读取有效服务/变体 |
| `querySchedule` | 当前租户 | 只返回可约时段，不产生写入 |
| `createAppointment` | 当前租户、特性开启 | 必须经过预约领域服务，携带请求 ID |
| `queryCustomer` | 角色数据权限 | 不返回无授权客户的个人信息 |
| `createHandoffTask` | 当前租户 | 创建人工接管，不直接发送任意渠道消息 |

Agent 禁止执行 SQL、修改预约状态、执行退款或无限重试。价格、地址、营业时间、服务时长与排班优先走规则/工具；低置信度、敏感词、投诉、退款、连续未解决和模型异常创建人工接管任务。

