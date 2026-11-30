# F05 设计会话与双审核实施记录（2026-09-13）

## 实现边界

- `ConsumerDesignConfiguration` 独立装配设计服务，手部档案不再反向注册创作模块。
- `DesignBriefService` 校验已确认尺寸版本及其摘要，使用服务端 site 对应的地域/渠道加载已发布文化故事和工艺约束，同时检查销售和 AI 改编授权。照片、尺寸照片对象路径不进入提示词。
- `ConsumerDesignSessionService` 把会话、任务、文化使用证据与 `ConsumerMutationService` 幂等回执置于同一个事务。相同请求不新建第二个任务。
- `DesignTaskSubmission` 只在提交后调度已有 Worker；回滚不调度，调度器拒绝时保留 `QUEUED` 任务供现有恢复任务处理。
- `DesignQueries` 分开呈现生成状态和设计状态；任务成功映射为待审，不会覆盖已确认状态。消费者不能读取其他人的候选，未双审的候选不返回消费者预览地址。
- `DesignVersionService` 首次审核时冻结候选版本，文化与工艺审核各自追加一条不可覆盖的决定。消费者仅能确认双方通过的具体候选版本。输入快照、结果摘要、生成参数和提示词版本摘要在确认时重新核验。
- 双审和确认使用会话锁、当前读、版本号和幂等回执；确认时再次验证文化授权并记录销售使用证据。

## 数据迁移

- V047 此前未经集成验收。本次实际执行发现引用手部版本的复合索引缺失，已在建会话表前补齐 `(tenant_id,id)` 唯一键。
- 任务归属由会话的 `task_id` 唯一关联及租户外键确定，不再在通用 `CreationTask` 实体增加消费者字段，避免双向关联和对旧创作路径的不必要耦合。
- 消费者命令复用 V031 幂等表，移除了 V047 未使用的独立命令表。
- V048 新增 `nail_design_version`、`nail_design_review` 以及任务/会话关系约束；存储路径和快照仅用于内部证据，不直接作为消费者响应。
- 尚未执行正式环境发布迁移。已经手工运行旧 V047 的环境需先核对 schema，不能重复执行 `CREATE TABLE`。

## 当前接口

```text
POST /open/nail/design-sessions
GET  /open/nail/design-sessions/{id}
POST /open/nail/design-versions/{id}/confirm
GET  /nail/design-reviews/queue
POST /nail/design-versions/{id}/culture-review
POST /nail/design-versions/{id}/craft-review
```

写操作必须有 `X-Request-Id`；确认体为候选版本的 `{ "version": 2 }`，不是会话版本号。
两个审核接口分别要求 `nail:design-review:culture`、`nail:design-review:craft`，队列要求 `nail:design-review:list`。
消费者创建参数在原参数上增加受控枚举 `finish`、`designStyle`、`palette`，省略时使用确定的默认值。

## 验证

`ConsumerDesignMySqlTest` 使用独立 MySQL 8.0 schema，执行 V001/V002/V031/V032/V045–V048 真实迁移和 Spring 事务；文化发布、授权及尺寸读取均调用实际服务/Mapper。仅图片存储和异步调度使用内存替身，没有调用付费 Provider。

覆盖并发创建/审核/确认、请求内容冲突、事务回滚、调度拒绝后恢复记录、旧会话/越权/未确认尺寸拦截、旧款式采纳不能代替双审核、审核不可覆盖、摘要篡改、站点地域/渠道、销售与 AI 权限分离、授权撤销后确认拦截。

初次构建发生 JDK 21 原生崩溃，使用进程级 `JAVA_TOOL_OPTIONS=-Xint -Dfile.encoding=UTF-8` 验证，不修改项目默认 JVM 配置。`ConsumerDesignMySqlTest` 最终结果为 **10 项通过，0 失败、0 错误、0 跳过**。源码编译、测试编译和迁移执行均包含在该次 Maven test 中。

```powershell
$env:MAVEN_OPTS='-Xint'
$env:JAVA_TOOL_OPTIONS='-Xint -Dfile.encoding=UTF-8'
mvn -pl ruoyi-modules/ruoyi-nail test '-Dtest=ConsumerDesignMySqlTest' '-Dgroups=' '-Dnail.test.mysql=true' '-Dnail.test.mysql.localPort=13389' -q
```

随后回归 `HandProfileMySqlTest`（10）、`CultureContentMySqlTest`（9）、`CreationApplicationServiceTest`（6）、`CreationGenerationWorkerTest`（4）、`CreationRecoveryJobTest`（2）、`CreationPromptCompilerTest`（4）：35 项全部通过。连同设计专项，本轮 **45 项通过，0 失败、0 错误、0 跳过**。这些是服务/迁移及 Worker 单元测试证据，不是消费者浏览器、真实付费 Provider 或生产部署验收。

## 尚未完成

后续进展：V049 已实现改稿追加生成轮次、历史任务查询及次数限制，详见 `design-revisions-2026-09-13.md`；下列描述保留为双审核阶段验收时的范围记录。

F05 仍需改稿/重新生成与人工设计入口、租户预算和有限重试计费约束、消费者任务别名接口、完整管理端/消费者端页面、隐私与身份合并贡献者、真实 Provider 端到端与对象存储联调。正式订单门禁/四类快照属于后续 F06。以上实现和专项测试均不能代表 F05 或整份 90 天规划完成。
