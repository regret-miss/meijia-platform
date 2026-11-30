# F05 改稿与生成轮次（2026-09-13）

## 设计与行为

同一设计会话保留初始输入，每次改稿通过 `nail_design_attempt` 追加一轮新的输入与生成任务。当前任务指针与乐观版本递增；既有输入、生成结果和审核决定不覆盖。V049 回填 V048 已存在的任务为第一轮，并增加设计版本到所属轮次的复合外键。

真实 Worker 联调发现 `CreationResult` 继承的 `BaseEntity.createDept` 会被 MyBatis-Plus 加入 INSERT，而 V002 表缺少 `create_dept`。V050 以追加迁移补齐该可空审计列；这是生成结果无法落库的真实缺陷，既有使用模拟 Mapper 的 Worker 单元测试未能发现。运行设计接口前需应用至 V050。

`DesignGenerationService` 负责首次生成和改稿共同的入队路径。调用方必须处于事务中，持有会话/消费者锁和幂等回执；任务、轮次、授权使用证据与当前指针原子提交，提交后调度。每轮使用唯一任务号并重新验证尺寸、站点、文化销售/AI 改编授权。

`DesignRevisionService` 只允许终态生成任务申请改稿。QUEUED/RUNNING、已确认会话、旧版本号及越权请求都会被拒绝。候选结果仍需要重新完成文化、工艺两类审核。旧轮次可查询，但不再允许新增审核决定或消费者确认；重复旧审核请求只返回原有结果。

`nail.consumer-design.max-attempts-per-session` 默认 3，包含首次生成，可配置 1–20。重复幂等请求不消耗新次数；到达上限返回 `NAIL_DESIGN_REVISION_LIMIT`。这仅是会话生成次数限制，不等于租户预算计费，也不包含 Worker 的传输恢复次数。

## 接口

```text
POST /open/nail/design-sessions/{id}/revision-requests
POST /open/nail/creation/tasks
GET  /open/nail/creation/tasks/{id}
```

改稿体含 `version`（会话版本号）、`reason`、`input`（完整设计输入），必须提供 `X-Request-Id`。创建任务入口复用首次会话创建，重复调用返回原始任务，即使会话后来已改稿。

会话响应包含当前候选、`attemptsRemaining` 和 `history`；每个历史任务含轮次、是否当前、状态、输入摘要展示字段、原因和候选。指定任务查询严格关联当前消费者及租户，不会返回同租户其他消费者的任务。

候选新增 `availability`：`PENDING_REVIEW`、`REJECTED`、`AVAILABLE`、`SUPERSEDED`、`CONFIRMED`、`LICENSE_UNAVAILABLE`、`RESULT_UNAVAILABLE`。授权失效会关闭该轮预览/确认并返回可读提示，不再让整个会话查询失败；用户可以选其他文化元素重新生成。每次签出消费者预览地址前核对已审核快照，数据库中对象路径/结果摘要变更后不会继续发出地址。

## 验证范围

扩展 `ConsumerDesignMySqlTest`：改稿保留快照/审核、旧轮次不能确认、并发重复改稿只建一个任务、处理中/旧版本/他人/已确认会话拒绝改稿、次数上限与重放、失败轮次重生、历史任务隔离、改稿事务回滚、文化授权撤销后改换元素、每轮独立授权证据和篡改后关闭预览。

测试使用独立 MySQL 8.0 schema、真实迁移与领域服务。没有调用付费图片 Provider。最终 **19 项 ConsumerDesignMySqlTest + 12 项既有创作提交/Worker/恢复回归全部通过，0 失败、0 错误、0 跳过**。

```powershell
$env:MAVEN_OPTS='-Xint -Xshare:off -XX:+UseSerialGC'
$env:JAVA_TOOL_OPTIONS='-Xint -Xshare:off -XX:+UseSerialGC -Dfile.encoding=UTF-8'
mvn -pl ruoyi-modules/ruoyi-nail test '-Dtest=ConsumerDesignMySqlTest,CreationApplicationServiceTest,CreationGenerationWorkerTest,CreationRecoveryJobTest' '-Dgroups=' '-Dnail.test.mysql=true' '-Dnail.test.mysql.localPort=13389' -q
```

另加入实际 `CreationGenerationWorker.dispatch` + `MockImageGenerationProvider` + MyBatis Mapper 的数据库链路：首次生成成功、第二轮 Provider 失败、第三轮重新生成成功、双审核及消费者确认。验证任务重复 dispatch 不再生成第二份结果，旧轮次摘要保持不变。调度的线程边界不在该用例范围内；Worker 在测试线程直接调用，图片字节写入内存存储。

构建环境的 Microsoft JDK 21.0.12 在 `Unsafe.allocateInstance` 曾发生原生崩溃（包括解释模式）。本轮使用进程级 `-Xint -Xshare:off -XX:+UseSerialGC` 恢复测试，不修改系统 JDK、默认项目配置或其他进程。

## 后续必做

租户预算与实际调用次数/费用账本、超额转人工工单、人工设计上传入口、消费者端和管理端页面、隐私与身份合并贡献者、真实 Provider/对象存储联调、F06 订单快照门禁仍未完成。已确认设计需由订单改稿流程创建新证据，不允许此接口修改已确认会话。本次不能认定 F05 或整份规划完成。
