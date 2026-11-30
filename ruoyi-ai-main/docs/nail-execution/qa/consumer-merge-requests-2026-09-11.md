# 消费者身份合并工单与迁移组件验证

## 实现范围

- 两个独立的新鲜短信/微信证明；32字节随机凭证，10分钟有效，绑定请求人、入口、租户、会话代数；最多10个未消费证明。提交消费证明后开启24小时人工审核工单，不接受前端指定任意源账号。
- 申请、本人查询、任一方取消、租户管理员查询/驳回、过期任务；命令幂等与审计同事务。重叠在途申请并发下最多一单。
- 持久化 `session_epoch`：会话、刷新、绑定、地址和隐私写入、证明重放均校验；账号恢复不复活旧会话。
- 条件评估在锁内读取账号版本、证明归属、在途隐私请求、身份/地址/门店关系计数；摘要供后续执行重新核验。评估本身不迁移数据。
- 地址迁移组件要求调用者已有事务，迁移时按新所有者重新加密；保留目标默认地址，空目标继承源默认地址，总数最多20。回滚核验完整地址集合、版本与HMAC；任何新增、编辑、删除或归属变化均拒绝覆盖。迁移证据不复制地址明文/密文。
- 未结束的地址迁移阻止两方销户，即使工单已过期；已回滚的明细证据可随隐私事务清理，保留最小批次回执。
- 身份与门店关系迁移组件按身份→账号→工单顺序加锁，记录身份字段摘要及双方原始门店加入时间；检测并发新增身份、门店变化、身份密文改写后拒绝回滚。该组件同样要求外层 `READ_COMMITTED` 事务。
- 内部 `ConsumerMergeExecutionService` 复核审核摘要、工单版本和当前阻断条件，原子迁移三类资源、变更源账号为MERGED、递增双方会话代数并记录执行审计。回滚要求双方活动版本/会话代数未变；回滚本身继续递增代数，绝不恢复旧会话。任何后续登录或写入均转人工处理，链式合并暂不执行。
- 已接入领域守卫契约。3D 体验任务和设计授权存在时返回 `EXPERIENCE_OWNERSHIP_REVIEW`，条件评估显示为业务数据人工核查，执行及回滚均拒绝自动处理；该域也实现历史导出和销户贡献者接口。

## 接口和权限

消费者前缀 `/open/nail/me/identity-merges`，使用 `X-Nail-Token` 和写请求 `X-Request-Id`：

- `POST /proofs/sms/send`、`POST /proofs/sms`、`POST /proofs/wechat-mini`。
- `POST /`、`GET /`、`GET /{id}`、`POST /{id}/cancel`。

管理端前缀 `/nail/consumer-merges`：列表、详情、`POST /{id}/reject`、`GET /{id}/assessment`；权限 `nail:consumer-merge:list/review`（以控制器和V042为准）。V031/V042均未发布，未对业务数据库执行迁移。

## 验证证据

2026-09-11，后端地址组件执行后加入身份迁移组件和执行协调器；最新穿戴甲模块完整执行 Surefire XML 汇总：**309项，0失败、0错误、0跳过**，日志 `nail-merge-execution-nail-only.log`，进程退出0。其中地址迁移10项、身份迁移10项、执行协调器9项，覆盖所有权/加密目的、默认地址、零迁移幂等、修改后拒绝回滚、删除/新增冲突、损坏密文、外层事务失败、事务边界/20条容量、并发重试、删除阻断与隐私清理原子性；身份项另覆盖门店时间/重叠关系、并发绑定、身份密文变化和加锁隔离检查。执行协调器覆盖摘要过期、租户/版本、会话代数、后续登录、同意隔离、并发审批、地址回滚失败撤销先前身份回滚、外层回滚审计失败。

此前 `nail-merge-assessment-full-tests.log` 为280项通过，包含会话代数、过期、并发工单及条件评估。代数并发测试观察实际MySQL `data_lock_waits` 后验证排队旧请求被拒绝。

身份并发测试曾捕获MyBatis会话缓存导致的漏检：在已枚举身份、等待真实身份行锁期间另一事务绑定新身份，重复普通查询返回旧集合。修复为双账号单语句初始快照，加锁后使用明确清除缓存的当前ID查询；保留真实锁等待回归测试，`nail-merge-identity-concurrency-tests.log` 10项通过。Context7的Spring6.2事务文档查询成功；MyBatis文档查询两次网络失败，未据此声称已取得文档，修复通过本项目实际MyBatis/MySQL验证。

管理端 `nail-merge-execution-admin-typecheck.log` 和 `nail-merge-execution-admin-build-noopt.log` 退出0。浏览器使用真实Vue组件和测试API别名，已验证列表、详情、条件检查、无检查时执行按钮禁用、执行确认表单、已执行筛选和回滚入口；页面标注内存模拟数据，不代表正式后台鉴权或真实API端到端验收。

## 重现

独立MySQL8.0.43监听127.0.0.1:13389，Redis监听127.0.0.1:16389，测试自行创建/删除随机专用库；不读取业务数据源。启动说明见 `culture-admin-mysql-2026-09-10.md`。已有数据目录不得再次初始化。

编译JVM曾发生C2原生访问冲突，保留 `hs_err_pid69296.log` / `replay_pid69296.log`。本次使用C1限制后编译及测试通过。在后端根目录运行：

```powershell
$env:MAVEN_OPTS='-XX:TieredStopAtLevel=1'
mvn -pl ruoyi-modules/ruoyi-nail -am test '-Dgroups=' '-DfailIfNoTests=false' '-DskipTests=false' '-Dnail.test.mysql=true' '-Dnail.test.mysql.localPort=13389' '-Dnail.test.redis=redis://127.0.0.1:16389' -q
```

本次常规依赖链重跑曾在 `ruoyi-chat` 测试编译阶段提示已有类找不到，源码和class文件均存在；穿戴甲模块单独测试通过。一次性 `-Dmaven.compiler.useIncrementalCompilation=false` 重跑又遇到既有Wecom测试匿名内部类缺失，未修改源码或排除测试。最终执行 `mvn -pl ruoyi-modules/ruoyi-nail -am clean test`（其余参数同上），`nail-merge-execution-clean-tests.log`进程退出0，依赖链恢复；全新Surefire报告汇总**314项、0失败、0错误、0跳过**。相较309项多出的5项来自工作区本轮之外更新的 `ExperienceMySqlTest`，保留改动，不归因于本次身份功能。最新结果以314项为准。

管理端生产构建，在 `ruoyi-admin-web/apps/web-antd` 运行，避免嵌套脚本使用全局Node/pnpm：

```powershell
$env:NODE_PATH='G:\desktop\ruoyi-ai-main\ruoyi-admin-web\node_modules\.pnpm\node_modules'
& 'G:\desktop\ruoyi-ai-main\.tools\node-v22.23.2-win-x64\node.exe' '../../node_modules/vite/bin/vite.js' build
```

## 尚未交付

内部执行协调器尚未构成对外完整账号合并。历史账号隐私数据的导出/擦除归属、迁移完成后的隐私阻断解除、后续设计/订单冲突处理尚未完成，未暴露审批执行/回滚端点，也未提供执行按钮。同意事件保留原所有者，不自动扩散照片/营销授权。真实短信/微信、业务库上线、消费者双端及F03剩余/P0后续/P1/P2均另行实施。
