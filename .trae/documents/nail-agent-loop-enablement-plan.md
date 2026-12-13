# 美甲 Agent 能力升级全量方案(观测 → 预算 → 开闸 → 预约体验 → 平台护栏)

## Context

全量代码审查结论:工程底座(写操作隔离、降级链、测试)达生产级,但存在四块短板:①真正的工具循环代码已写好却被启动断言禁用,预算未接线、工具调用无审计、Run 表 token 恒 0;②预约多轮编排有体验边角(先说时间后说服务会丢、技师/人数不持久化、多时段取最早不追问、时间解析覆盖窄);③平台 Supervisor(`ChatServiceFacade`)无超时无步数护栏,SSE 可能无限挂起;④nail 模块无 trace(平台侧已有 TraceRun 基建)。

本方案五批落地,前四批**不改任何默认线上行为**(所有开关默认关),每批独立可验证、可回滚。全部改动**无需数据库迁移**。

已确认的关键事实:

- `nail_reception_run_step` 表已支持多步骤(uk: tenant_id+run_id+step_no),管理端已有"运行审计"菜单
- 租户级灰度机制已存在:`ReceptionTenantModeService.isRulesOnly()`,`ReceptionAgentFactory.getAgent:71` 已二次校验
- langchain4j 1.17.2:装饰器实现 `ChatModel.doChat(ChatRequest)`,Token 从 `ChatResponse.tokenUsage()` 取(可能为 null,参考 `RuoYiReceptionAnswerGenerator.java:96-112`)
- `ConversationSummarizer` 纯正则无模型调用;`ScheduleQueryTool` 已返回 top5 列表
- 槽位快照用 Jackson record + StringRedisTemplate,新增字段对旧快照向后兼容(缺失字段→null)
- `NailAppointmentDraft` 已有 technicianId 字段;partySize 无列,用 remark 携带(避免 DDL)

## 验证中发现的 5 个坑(设计已针对性修正)

1. **工具异常默认不终止循环**:langchain4j ToolService 默认把异常文本喂回模型继续循环 → 必须注册自定义 `toolExecutionErrorHandler` 识别预算异常时重抛
2. **maxModelCalls 默认 1 且 @Max(1)**:agent 循环每轮 round-trip 都是一次模型调用 → 模型调用预算改用派生值 `agentLoopMaxSteps + 1`,不动现有属性
3. **step_no 冲突**:`ReceptionAgentRuntime.persistStep:135` 硬编码 step_no=1 → 最终决策步骤取 context 计数器 max+1
4. **启动断言条件**:`enabled` 默认 true,断言必须是 `agentLoopEnabled && !agentLoopBudgetConfirmed` 才抛
5. **ThreadLocal 清理**:超时 `cancel(true)` 中断可能打断任意代码,必须 finally 清理

---

## 批次一:观测补齐(nail,agentLoopEnabled 保持 false,线上行为零变化)

**新建**(装饰器放 `ruoyi-common-chat` 通用化,批次五平台侧直接复用;nail 已依赖该模块):

- `ruoyi-common-chat` 新增 `BudgetedChatModel implements ChatModel`:实现 `doChat`,委托真实模型,`ChatBudgetContext` 有值时计数 modelCalls、累加 tokenUsage(判 null),无 context 纯透传
- `ruoyi-common-chat` 新增 `ChatBudgetContext` 接口(getModelCalls()/recordTokens(in,out))与 `ChatBudgetContextHolder`(ThreadLocal set/get/clear)
- nail `runtime` 包新增 `ReceptionRunContext implements ChatBudgetContext`:{runId, tenantId, requestId, toolCalls(AtomicInteger), modelCalls, inputTokens, outputTokens, totalSteps(AtomicInteger)}

**修改**:

- `ReceptionAgentRuntime.java:49`:创建 context(requestId=`ReceptionHashes.stableRequestId("run",tenantId,inboundMessageId)`),传给 `router.decide(tenantId, question, conversationId, context)`;decide 返回后 context tokens 写入 run 表(替换 :121-122 的 0)+ `metrics.recordTokenUsage`
- `ReceptionIntentRouter.java`:decide 加 RunContext 参数,**保留旧重载**(内部传 null,现有测试零改动);:154-155 orchestrate 改传 `context.requestId()`,修复草稿更新幂等
- `ReceptionAgentExecutor.java:60`:execute 加 context 参数;:73-74 lambda 内 `ChatBudgetContextHolder.set(context)`,finally clear(防 cancel(true) 泄漏)
- `ReceptionAgentFactory.buildAgent:96-97`:`.chatModel(new BudgetedChatModel(model))`
- `ReceptionToolRegistry.execute:27`:注入 `ReceptionRunStepMapper`+`ReceptionMetrics`;ThreadLocal 有 context 时每笔工具调用同步 insert 一条 step(step_type="TOOL_CALL",tool_name=capability,input_summary 掩码≤255,output_summary≤255,status=SUCCESS/FAILED/POLICY_BLOCKED,latency_ms),step_no 用 context 计数器;**insert 失败仅 log.warn 不影响业务**;无 context 走老路径。同步 insert 理由:循环线程本就阻塞在秒级模型 I/O 上,1-2ms 可忽略;单线程循环计数天然有序;审计独立于 runtime 事务,中断后已写步骤仍留存
- 清理验证:确认 `ReceptionRetentionMapper.deleteRunSteps`(按 create_time 分批删,180 天)覆盖新步骤量——已确认无风险

## 批次二:预算闭环(仍不开闸)

- 新建 `ReceptionBudgetExceededException`(runtime 包)
- `BudgetedChatModel`:modelCalls 超 `agentLoopMaxSteps + 1` 抛预算异常;`ReceptionToolRegistry`:toolCalls 超 `maxToolCalls` 抛
- `ReceptionAgentFactory.buildAgent`:`.toolExecutionErrorHandler(...)` —— 预算异常重抛(终止循环),其余异常维持 langchain4j 默认行为
- 失败链路复用现有降级:预算异常 → executor catch 返回 null → router 落入 LLM 分类/RAG 兜底 → 转人工,无需新写降级
- `ReceptionAgentRuntime:57` 的 maxToolCalls 检查保留(RAG 路径仍有效)
- `maxCostCentPerRun` 本批不接线(无定价配置),tokens 落库即为成本数据基础
- 测试:模型超限 → executor 返回 null 且 metrics 有 agent_loop_error;工具超限 → 循环终止、step 审计完整;`ReceptionAgentExecutorTest` 适配新参数并验证超时中断仍生效

## 批次三:开闸与灰度(默认仍关,显式确认后才可开)

- `ReceptionProperties` 新增 `agentLoopBudgetConfirmed = false`
- `ReceptionModuleConfiguration:26-33`:断言改为 `if (agentLoopEnabled && !agentLoopBudgetConfirmed) throw`,错误信息同步更新
- `ReceptionIntentRouter:79` 条件加 `&& !tenantModeService.isRulesOnly(tenantId)`(RULES_ONLY 租户跳过无谓上下文加载;factory:71 二次拦截兜底)
- 测试:`ReceptionModuleConfigurationTest` 补"enabled+confirmed 允许 / enabled 未 confirmed 拒绝"两例

## 批次四:预约多轮体验修复(不依赖前三批,可并行)

**问题与修法**(全部无 DDL):

1. **先说时间后说服务会丢**:`AppointmentFlowOrchestrator:58-59` 服务缺失分支直接 return,未 save 快照 → 该分支先 `slotMemory.save`(保存 timePreference)再 askService
2. **技师/人数不持久化**:`AppointmentSlotSnapshot` 扩展为 {serviceType, timePreference, technician, partySize}(向后兼容);`mergeSlots:103-111` 补齐 technician/partySize 合并;凑齐后写入 `UpdateAppointmentDraftRequest` 的 remark("技师偏好 X、N 人",staff 确认时可见)
3. **多时段取最早不追问**:客户未给具体时刻(解析只到"天/半天"粒度)且窗口内可用时段 >1 时,不取 `slots.get(0)`,改为 askTime 回复列出最早 3 个具体时段让客户选
4. **时间解析覆盖窄**(`AppointmentSlotResolver.parseTimeWindow:98`,"周三"返回 null):扩展支持 周一~周日/这周末/绝对时刻("下午2点"、"14:30" → 收窄为 ±30 分钟窗口,使 resolveSlot 唯一命中)
5. **requestClarification 空 stub**(`ReceptionToolAdapter:93-95`):保留现返回文案但补充——agent 路径 `querySchedule` 已返回多时段列表,系统提示词(ReceptionToolAgent:33)加一句"多个时段可用时先问客户选哪个再回答",把追问责任交给模型,不新增工具往返

- 测试:扩展 `AppointmentFlowOrchestratorTest`(时间先行、技师跨轮、多时段追问)、`AppointmentSlotResolverTest`(周日/时刻解析)

## 批次五:平台 Supervisor 护栏(对齐 nail 侧防御水位)

- **超时**:`ChatServiceFacade:399` 的 runAsync 改为可控 Future + `orTimeout(配置 supervisor-timeout,默认 180s)`,超时走既有 catch → sendError + completeConnection,防止 SSE 无限挂起
- **步数/调用上限**:实现时先核查 agentic 1.17.2-beta27 `supervisorBuilder()/agentBuilder()` 是否暴露 maxSteps 类配置——有则直接配置(子 agent 逐个加,SqlAgent/EchartsAgent 带工具的优先);若无,复用批次一的 `BudgetedChatModel` 包住 plannerModel(:292)加调用上限,并把"升级 agentic 版本获得原生 maxSteps"记为待办
- **指标**:复用平台既有 trace 埋点(TraceRun/llmSpan 已存在),补充 supervisor 超时/超限计数的 Micrometer counter
- 美面子 agent(NailServiceAgent)经 `NailReceptionTool` 只读查询,不受 nail 侧 ReceptionRunContext 影响,装饰器无 context 时纯透传——无行为变化
- 测试:单测用 mock ChatModel 验证装饰器上限;超时路径单测验证 SSE error+complete 被调用

---

## 灰度上线步骤(前三批完成后,改配置即生效)

1. 重启后端(IDEA,RuoYiAIApplication,需 Docker Desktop 先起)
2. yml:`nail.reception.agent-loop-enabled: true` + `agent-loop-budget-confirmed: true`
3. 灰度租户:目标租户接待模式 RULES_ONLY → NORMAL(管理端已有开关),其余租户不受影响
4. e2e:POST `/nail/channels/MOCK/dev/callback` → 查 `nail_reception_run` token 列非 0、`nail_reception_run_step` 出现 TOOL_CALL 序列 → 管理端"运行审计"核对工具轨迹 → 逐步放量

## 验证

```bash
mvn -pl ruoyi-modules/ruoyi-nail test
mvn -pl ruoyi-common/ruoyi-common-chat test
mvn -pl ruoyi-modules/ruoyi-chat test
```

- 全量绿;重点:`ReceptionAgentExecutorTest`(超时中断)、`ReceptionIntentRouterTest`、`ReceptionModuleConfigurationTest`、`AppointmentFlowOrchestratorTest`
- e2e 关键词句("纯色多少钱"走老路径)与无关键词自然问句(走 agent 循环)对比 run/step 记录

## 不做什么(边界)

- 不动写操作约定:CREATE_APPOINTMENT 仍不暴露给模型,草稿确认仍需人工 token
- 不迁移数据库(全部复用现有表/Redis 结构)、不改 ruoyi-admin-web、不动 RAG 管线
- 不开启 Agent 输出证据一致性校验(防编造仍由 prompt+安全校验承担),列为批次五后评估项
