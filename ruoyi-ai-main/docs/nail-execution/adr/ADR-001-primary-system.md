# ADR-001: 单一后台与服务边界

- 状态：已采纳
- 日期：2026-08-31
- 决策者：产品与技术负责人

## 决策

1. RuoYi-AI 3.1.0 是唯一经营主系统和唯一面向门店用户的管理后台。
2. 美甲业务以模块化单体实现于 `ruoyi-modules/ruoyi-nail`，不复制 LikeAdmin 的 Maven 模块、Sa-Token、表结构或后台页面。
3. LikeAdmin 仅作为内部 `nail-creation` 异步创作服务，保留创作任务、模型原始结果和临时素材；P0 不迁移其既有 `la_nail_ai_task` 与 `la_nail_ai_result`。
4. RuoYi 的 `nail_platform` 是门店、员工、服务、价格、客户、预约、消费、提醒、套餐和款式资产的唯一事实来源。
5. `nail_platform` 与 `nail_creation` 是独立 MySQL 8 数据库。任何服务不得跨库查询、共享 ORM 实体或以数据库直连集成。
6. 浏览器只调用 RuoYi API，不保留 LikeAdmin Cookie，不 iframe 嵌入 LikeAdmin，不共享 Sa-Token 会话。

## 理由

经营闭环需要单一权限、租户和审计边界。将两个后台或两套认证暴露给门店会产生租户越权、主数据冲突和排障困难；生图属于长耗时、可降级的外围能力，应隔离其失败域。

## 后果与约束

- 所有 `nail_*` 业务表必须包含 `tenant_id`，并继承 RuoYi 的 `TenantEntity`/审计字段约定。
- 所有对象路径必须以 `tenant/{tenantId}/` 起始；缓存使用当前租户上下文或显式同样的隔离前缀。
- AI、预约、核销、触达和 webhooks 必须具备请求 ID、审计记录和幂等策略。
- 创建服务使用 `/internal/v1/creation/**`、mTLS 或网络隔离加应用层签名；该路由不由公网 Nginx 暴露。
- 官方管理端必须放在独立目录，例如 `G:\desktop\ruoyi-ai-main\ruoyi-ai-admin-web`。不得将其覆盖到后端 `ruoyi-admin` 模块。

## 替代方案

- 双后台：拒绝。门店用户无法确定权威入口，且会形成两套权限与数据模型。
- 迁移 LikeAdmin 全量代码：拒绝。会引入第二套 Sa-Token、无关表和不可控发布耦合。
- 跨库 SQL：拒绝。破坏服务边界、事务与租户审计，无法可靠灰度或回滚。

