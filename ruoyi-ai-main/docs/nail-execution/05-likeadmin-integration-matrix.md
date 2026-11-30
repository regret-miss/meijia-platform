# LikeAdmin 创作功能混合矩阵

来源仓库实际路径为 `G:\desktop\likeadmin_java-master`。其 `server/like-admin/src/main/java/com/mdd/admin/nail` 已实现专用美甲创作能力，但整体技术栈是 Java 21、Spring Boot 2.7、MyBatis-Plus 和独立 Sa-Token，不能作为 RuoYi Maven 子模块直接引入。

## 复用决策

| LikeAdmin 能力 | 现有实现 | 目标落点 | 决策 |
| --- | --- | --- | --- |
| 图像 Provider | `NailImageProvider`、`VolcengineNailImageProvider` | `nail-creation` | 保留并通过内部 API 调用 |
| 提示词编译 | `NailPromptCompiler`、模板版本和美甲枚举 | `nail-creation`，P1 再迁入 `ruoyi-nail/creation` | 保留 |
| 异步执行与恢复 | `NailAiWorker`、启动时恢复队列 | `nail-creation` Worker | 保留，增加并发/积压监控 |
| 后处理与美学评分 | `NailImagePostProcessor`、`NailHeuristicScorer`、`NailAestheticClient` | `nail-creation` | 保留；失败不得影响经营接口 |
| 参考图快照 | `NailAiTaskReference` | `nail_creation` | 保留；输入由 RuoYi 授权后提供 |
| 临时存储与媒体签名 | `NailAssetStorage`、`NailMediaSigner` | `nail-creation` 私有存储 | 保留；改为服务到服务受限读取 |
| 任务、结果与审阅 | `NailAiTaskService`、`la_nail_ai_task`、`la_nail_ai_result` | `nail_creation` | 保留，但新增租户/请求/操作人映射 |
| 资产采纳 | `NailAssetService`、`la_nail_asset` | RuoYi `nail_style_asset` | 重写正式资产入库；LikeAdmin 只确认源结果 |
| 管理后台和静态美甲站点 | `admin/`、`frontend/nail-site/`、`public/nail-site/` | RuoYi 官方管理端 | 不迁移、不向门店开放 |
| 会员、公开访问和登录回填 | `NailMember*`、`NailPublicAiController`、`NailCreationBridge*` | 不进入 P0 | 不接入；与单后台决策冲突 |
| LikeAdmin 菜单和权限 SQL | `la_system_auth_menu` 写入 | RuoYi `sys_menu` / 角色权限 | 重写，不复制 SQL |

## 改造顺序

1. 在 LikeAdmin 创建 `InternalCreationController`，仅暴露契约列出的创建、查询、结果读取和确认采纳接口；移除对 `LikeAdminThreadLocal`、浏览器 Cookie 和公开 URL 的依赖。
2. 执行 `likeadmin/V001__internal_creation_tenant.sql` 到独立 `nail_creation` 数据库。旧任务保持 `tenant_id IS NULL`，不迁移到门店资产。
3. 创建服务对所有内部请求验证服务签名、时间戳和 nonce；任务通过 `(tenant_id, request_id)` 幂等。
4. 在 RuoYi `creation` 域实现 `CreationClient`、状态投影与回调去重；管理端只调用 `/nail/creation/**`。
5. RuoYi 采纳结果后创建 `nail_style_asset`。创建服务只保存 `ruoyi_asset_id` 或外部资产引用，不拥有正式款式库。
6. 在兼容性回归、契约测试和私网部署通过后，关闭 LikeAdmin 管理端与公开创作接口的 Nginx 路由。

## 必须修正的差异

- LikeAdmin 任务的 `creator_id` 是 `int`，而 RuoYi 用户 ID 为 `Long`。内部 API 使用新增 `operator_id BIGINT`，不得截断或塞入 `creator_id`。
- LikeAdmin 当前任务未持久化租户。内部任务必须写 `tenant_id`，所有查询以它为强制条件。
- LikeAdmin 现有 Docker Compose 使用 MySQL 5.7；生产 `nail_creation` 目标是 MySQL 8。执行迁移前必须在 MySQL 8 跑创建、查询、索引、JSON 条件和图片任务回归。
- 当前 `NailCreationBridgeController` 服务的是公开站点到 LikeAdmin 登录的回填，不是 RuoYi 内部 API；不能复用为服务间认证。

