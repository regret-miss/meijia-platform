# 数据模型与一致性规则

## 数据归属

| 归属 | 表/数据 | 写入方 |
| --- | --- | --- |
| `nail_platform` | 所有 `nail_*` 经营表、RuoYi 系统表、对象资产元数据 | RuoYi-AI / `ruoyi-nail` |
| `nail_creation` | LikeAdmin 创作任务、原始模型结果、临时素材 | `nail-creation` |
| Weaviate | 美甲知识向量，元数据含 `tenant_id`、知识条目 ID 和版本 | RuoYi 的异步索引器 |
| MinIO | 归档资产 `tenant/{tenantId}/...`；临时创作素材由 creation 服务独立桶/前缀管理 | 对应服务 |

## 表与租户规则

`V001__nail_p0_schema.sql` 创建所有 P0 表。每一张经营表包含 `tenant_id`，而且必须使用 `TenantEntity` 或等价映射以使 `TenantLineInnerInterceptor` 生效。禁止在业务代码中使用 `TenantHelper.ignore()` 绕过隔离。

| 域 | 表 | 核心约束 |
| --- | --- | --- |
| 商品 | `nail_service`、`nail_service_variant`、`nail_product`、`nail_product_sku`、`nail_style_asset` | 服务价格和时长以变体为准；资产记录来源与版权 |
| 客户 | `nail_channel_user`、`nail_customer_profile` | 渠道用户的唯一键是 `(tenant_id, channel_code, external_user_id)`；客户归租户，不归技师 |
| 预约 | `nail_schedule_slot`、`nail_appointment`、`nail_appointment_transition`、`nail_waitlist` | 时段容量由原子更新控制；每次状态转换单独审计 |
| 履约 | `nail_checkin`、`nail_consume_log` | 一个预约只能有一次核销；核销事务内更新客户档案 |
| 渠道与接待 | `nail_channel_message`、`nail_conversation`、`nail_handoff_task` | 原始回调和发送结果可审计；外部消息 ID 幂等 |
| 运营与知识 | `nail_touch_task`、`nail_knowledge_entry`、`nail_coupon` | 触达以幂等键唯一；向量检索强制带 `tenant_id` 条件 |

## 预约状态机

```text
PENDING_CONFIRM --confirm--> BOOKED --checkin--> CHECKED_IN
PENDING_CONFIRM --cancel--> CANCELLED
BOOKED --cancel--> CANCELLED
BOOKED --markNoShow--> NO_SHOW
```

- `CHECKED_IN`、`CANCELLED`、`NO_SHOW` 为终态；终态不得回退或直接修改数据库状态。
- 每次转换通过领域服务执行，写 `nail_appointment_transition`，记录原状态、目标状态、操作人、时间、原因和请求 ID。
- 创建预约在一个 MySQL 事务中：请求幂等记录/校验、时段容量原子扣减、预约写入、状态审计、提醒任务创建。
- 锁键必须包含租户和时段，例如 `nail:booking:{tenantId}:{slotId}`。仅有 Java 锁不足以防止跨实例超卖，因此 SQL 还必须以 `booked_count < capacity` 为条件更新。

## 角色与权限

| 角色 | 租户范围 | 数据范围 |
| --- | --- | --- |
| 平台管理员 | 全部租户 | 平台运营；不得以日常业务接口绕开租户 |
| 老板 | 当前租户 | 当前门店全部经营数据 |
| 店长 | 当前租户 | 配置的门店/部门及下属技师 |
| 技师 | 当前租户 | 本人排班、本人服务的预约与获授权客户信息 |

租户隔离由框架拦截器作为最低层防线；技师范围在 Mapper 查询上使用 RuoYi 数据权限注解或显式 `technician_id` 条件作为第二层防线。对象读取使用服务端鉴权后的短期签名 URL，前端不得自行拼接 MinIO 路径。

