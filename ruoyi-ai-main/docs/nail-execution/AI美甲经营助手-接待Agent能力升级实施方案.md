# 接待 Agent 能力升级实施方案

> 版本：v1.1
> 日期：2026-09-12
> 适用范围：`ruoyi-modules/ruoyi-nail/src/main/java/org/ruoyi/nail/reception/**`
> 前置基线：`AI美甲经营助手-Agent架构与实施方案.md` v1.2、`AI美甲经营助手-Agent-P0执行文档.md` v1.4
> v1.1 变更：上下文深度提升为 ≥30 轮分层；新增客服能力（D）、监控告警（E）、管理控制台（F）三档

---

## 一、结论：只补认知层，不动治理层

对 reception 全部 172 个文件 / 10,033 行做了逐文件核查，三层能力如下：

| 层 | 完成度 | 实测依据 |
|---|---|---|
| 治理 / 合规层 | ~95% | 隐私脱敏、数据主体请求、保留策略、租户模式（256 行）、限流熔断、SLA 升级、反馈回归（305 行）、知识治理（438 行） |
| 工程 / 基建层 | ~80% | Run/Step 审计、幂等 requestId、`REQUIRES_NEW` 事务、启动恢复、Worker 队列、渠道适配（Mock + 企微） |
| **认知 / 智能层** | **~20%** | ai 352 行 + tool 311 行 + runtime 197 行 + 意图 110 行 ≈ 970 行 |

**本方案只动认知层。治理层与工程层已经达标，任何改动都应避免波及。**

### 三个必须修掉的"假动作"

1. **成本墙是空的**：`ReceptionAgentRuntime.startRun()` 中 `setInputToken(0)` / `setOutputToken(0)` / `setEstimatedCostCent(0)` 全部硬编码。配置里 `maxCostCentPerRun=5` 因此拦不住任何东西。
2. **置信度是假的**：`RuoYiReceptionAnswerGenerator` 写死 `evidence.isEmpty() ? 0.45D : 0.82D`；`ReceptionDecision.reply()` 工厂更是直接写 `1D`。导致 `confidence < 0.65` 这道门禁**永远通过**。
3. **多轮是缺的**：`ReceptionContextAssembler.assemble(String question, List<KnowledgeEvidence> evidence)` 签名中没有对话历史，45 行只做 prompt 拼接与手机号/预约号正则脱敏。

### 一个好消息：多轮上下文的成本比预想低

`ReceptionProcessingService.createHandoff()` 第 345-348 行**已经在查最近 10 条消息**：

```java
List<NailChannelMessage> recent = messageMapper.selectList(Wrappers.<NailChannelMessage>lambdaQuery()
    .eq(NailChannelMessage::getTenantId, tenantId)
    .eq(NailChannelMessage::getConversationId, conversation.getId())
    .orderByDesc(NailChannelMessage::getCreateTime).last("limit 10"));
```

这段逻辑目前只用于给店员看转人工摘要。**把它复用一次喂给模型即可，不需要新建表、不需要新查询能力。**
且 `agentRuntime.execute(tenantId, conversationId, inboundMessageId, content)` 已经持有 `conversationId`，只是拿到后仅用于写 Run 表。

---

## 二、改造原则（红线）

1. **不引入新框架**。不接入 `ruoyi-chat` 的 `service/coding/harness`，不做自主 Planner，不做 Multi-Agent。
2. **不改变既有安全边界**。AI 仍不得成为支付、订单、退款、结算、隐私的事实来源。
3. **工具预算不放宽**。`maxSteps=3` / `maxToolCalls=3` / `maxModelCalls` 的上限原则不变，仅从 1 次放宽到"意图 1 次 + 生成 1 次"。
4. **每阶段可独立上线、可独立回滚**。每阶段都保留规则降级路径。
5. **复用既有表结构与审计链路**。不新建 Run 域，不绕过 Run/Step 审计。

---

## 三、阶段 A：意图层结构化（P0，性价比最高）

### 目标

把 27 个关键词硬匹配，换成**一次结构化 LLM 调用**，输出 `{intent, slots, confidence}`。
关键词表**不删除**，降级为"快速通道 + 模型不可用时的兜底"。

### 现状问题

`ReceptionIntentRouter` 的关键词表全量如下，且全为 `contains` 匹配：

| 类别 | 关键词 | 数量 |
|---|---|---|
| SENSITIVE | 投诉 / 退款 / 退钱 / 欺诈 / 过敏 / 受伤 / 流血 / 报警 | 8 |
| PRICE | 多少钱 / 价格 / 价位 / 收费 / 怎么卖 / ￥ / ¥ | 7 |
| SCHEDULE | 有空 / 空档 / 能约 / 预约 / 排班 / 哪天 / 什么时候可以 | 7 |
| ADDRESS | 地址 / 在哪里 / 怎么走 / 位置 | 4 |
| HOURS | 几点开门 / 几点关门 / 营业时间 / 几点营业 | 4 |

典型漏判（全部落进 `QUERY_KNOWLEDGE` 兜底或转人工）：
- "这个做下来贵不贵" —— 不含任何 PRICE 词
- "你们店远不远" —— 不含任何 ADDRESS 词
- "我周末过来方便吗" —— 不含任何 SCHEDULE 词
- "算了我不做了" —— 无匹配

且**没有任何槽位抽取能力**。预约需要 `serviceVariantId` / `slotId` / `technicianId`，关键词方式完全抽不出来，这是阶段 C 的硬前置。

### 改动清单

| 文件 | 动作 | 说明 |
|---|---|---|
| `ai/ReceptionIntentClassifier.java` | **新增** | 调一次模型，要求返回结构化 JSON：`{intent, confidence, slots:{service,time,technician,partySize}}` |
| `ai/ReceptionIntentResult.java` | **新增** | 结构化结果的 record |
| `service/ReceptionIntentRouter.java` | **改造** | `decide()` 流程改为：关键词快速通道 → 未命中则调 classifier → classifier 失败则回落原关键词逻辑 |
| `config/ReceptionProperties.java` | **新增开关** | `intentModelEnabled`（默认 false，灰度开启） |

### 关键设计

- **结构化输出必须校验**。沿用已有的 `ReceptionOutputValidator` 思路，intent 必须落在白名单枚举内，越界即视为失败并回落关键词。
- **失败必须回落**。模型超时/不可用 → 走原有关键词逻辑，不新增转人工。
- **SENSITIVE 优先于一切**。敏感词命中时**不调模型**，直接转人工，保证零延迟与零成本。
- **成本可控**。这是一次短 prompt 调用，`maxCostCentPerRun` 需同步放宽（见阶段 B 的计量接续）。

### 验收指标

| 指标 | 现状 | 目标 |
|---|---|---|
| 意图漏判率（人工标注 200 条样本） | 待测（关键词基线应显著偏高） | 下降 ≥ 50% |
| 无谓转人工率 | 待测 | 下降 ≥ 30% |
| 意图层 P95 延迟 | — | ≤ 1.5s（含模型） |
| 模型不可用时行为一致性 | — | 与现状完全一致 |

---

## 四、阶段 B：多轮上下文 + 真实计量（P0）

### 目标

1. 让系统记得上一句（指代消解）。
2. 把 token / 成本 / 置信度从"写死"变成"真实"。

### 改动清单

| 文件 | 动作 | 说明 |
|---|---|---|
| `runtime/ReceptionAgentRuntime.java` | **改造** | 用已有 `conversationId` 查最近 10 条消息，构造 history 传入 |
| `ai/ReceptionContextAssembler.java` | **改造** | `assemble(question, evidence, history, summary)` —— 新增 history + summary 参数 |
| `ai/ConversationContextLoader.java` | **新增** | 复用 `createHandoff` 的"查最近 N 条"逻辑，按 `contextMaxTurns` 加载 30 轮 + 组装 L2 摘要 |
| `ai/ConversationSummarizer.java` | **新增** | 确定性抽取（服务/价格/时段/偏好），非模型化 |
| `ai/RuoYiReceptionAnswerGenerator.java` | **改造** | ① 改用 message list（多轮）而非单 string prompt；② 返回真实 usage；③ 去掉硬编码置信度 |
| `ai/GeneratedReceptionAnswer.java` | **改造** | 增加 `inputTokens` / `outputTokens` 字段 |
| `runtime/ReceptionRun.java` + `startRun` | **改造** | 写入真实 token 与估算成本，替换现有 0 值 |
| `service/ReceptionDecision.java` | **改造** | `confidence` 语义修正：`reply()` 工厂不再写 `1D` |
| `config/ReceptionProperties.java` | **新增开关** | `contextMaxTurns`（默认 30）、`contextMaxTokens` |
| `ai/TokenEstimator`（可选） | **移植** | 直接复制 harness 的 `TokenEstimator`（59 行，仅依赖 2 个类型）做兜底估算 |

### 关键设计

- **上下文深度：≥ 30 轮，但必须分层，不是傻存 30 条**。这是本方案对"内部上下文至少 30 次对话"的落地方式，分三层：

  | 层 | 内容 | 保留策略 |
  |---|---|---|
  | L1 近场 | 最近 30 轮原始消息（INBOUND + OUTBOUND） | 完整保留，超长单条截断 |
  | L2 中程摘要 | 30 轮之前的关键事实（客户偏好、已询价服务、已选时段） | 由 L1 滚出时增量摘要累积 |
  | L3 长期画像 | 客户档案（`NailCustomerProfile`：偏好、消费、到店次数） | 常驻，不滚出 |

  **为什么不能只靠"最近 30 条"**：客户从"询价 → 比款式 → 定时间 → 确认预约"往往跨越 30+ 轮，单纯滑窗会丢掉最开始的偏好。而 harness 的 `ContextEngine`（455 行 + 状态机）是为 200 步编码循环设计的，过度工程。**折中方案 = 30 轮滑窗 + 单层增量摘要**，比"10 轮"深、比"全家桶"轻。

- **30 轮是默认值，必须可配**。`ReceptionProperties` 新增 `contextMaxTurns`（默认 30，范围 10~100）与 `contextMaxTokens`（默认约 6000，防爆窗口）。不同租户可覆盖。
- **摘要不是"再调一次模型"**。P0 阶段用**确定性抽取**（从滚出的消息里取结构化字段：服务名、价格、时段、偏好），不额外耗 token；模型化摘要留到 P2 再上。这直接对齐官方 Codex harness 的经验——摘要用「抽取式」而非「生成式」最省 token。
- **脱敏必须覆盖 history 与摘要**。`ReceptionContextAssembler.mask()` 目前只作用于 question 与 evidence，history 与 L2 摘要同样必须过一遍，否则会把历史消息里的手机号原文送进模型。
- **置信度改为模型自评 + 校验双轨**。不能单纯信任模型给的数字，需与 `ReceptionOutputValidator` 的校验结果联合判定。
- **成本墙要真的生效**。token 计量接通后，`maxCostCentPerRun=5` 才有意义，超限应触发降级而非静默。

### 验收指标

| 指标 | 目标 |
|---|---|
| 多轮指代准确率（"那这个呢"/"再便宜点的"） | ≥ 80% |
| token 计量偏差（与厂商账单对比） | ≤ 10% |
| Run 表中 input/output token 非零率 | 100% |
| 单轮成本 P95 | 可观测、可设阈值告警 |

---

## 五、阶段 C：预约写入 + 二次确认（P1）

### 目标

把 `createAppointment` 从"代码写好但锁着"变成"可安全启用"，对齐《长期开发总纲》中**咨询到预约转化率 ≥ 30%** 的指标。

### 现状：代码是完整的，只差确认环节

`AppointmentCreationTool`（48 行）已完整实现：

```java
AppointmentVo created = appointmentService.create(request.requestId() + "-create", booking);
AppointmentVo confirmed = appointmentService.confirm(created.getId(), request.requestId() + "-confirm");
```

带 `@Transactional(propagation = REQUIRES_NEW)` 与幂等 requestId，仅被 `ReceptionProperties.autoAppointmentEnabled=false` 挡住。
草稿状态机 `AppointmentDraftStatus` 也已建好：`NEW → SERVICE_IDENTIFIED → SLOT_SELECTED → WAIT_CONFIRM → BOOKED / ABANDONED`，配套 `AppointmentDraftService`（646 行，业务侧最厚文件）。

**缺的是"结构化回显二次确认"**——直接 `create + confirm` 一旦抽错槽位，就是一次错误预约。

### 改动清单

| 文件 | 动作 | 说明 |
|---|---|---|
| `service/AppointmentConfirmationService.java` | **新增** | 生成结构化回显（服务项 / 时间 / 门店 / 技师），等待客户确认 |
| `tool/AppointmentCreationTool.java` | **改造** | 执行前置校验：必须存在已确认的草稿，否则拒绝 |
| `service/AppointmentDraftService.java` | **对接** | 草稿进入 `WAIT_CONFIRM` 时触发回显 |
| `dto/ConfirmAppointmentDraftRequest.java` | **已存在** | 确认接口已有 DTO，确认链路是否已通需先验证 |
| 数据库 | **可能新增** | 确认回执字段/表（字段变更后旧确认必须失效） |

### 关键设计

- **字段一变，旧确认立即失效**。这是防"确认 A 却写入 B"的唯一手段。
- **确认是显式动作**，不能靠"客户没反对"默认通过。
- **二次确认的审批模型可参考 harness 的 `ApprovalState` 设计**（14 行枚举，0 依赖），但**实现必须自己写**——`ToolCallApprovalAggregate`（356 行）强耦合 harness 的 event/runtime/store 三套体系，直接搬会拖入十几个类。
- **幂等沿用现有 `requestId` 机制**，不新增一套。

### 验收指标

| 指标 | 目标 |
|---|---|
| 咨询 → 预约转化率 | ≥ 30% |
| 误预约率（客户投诉预约信息错误） | ≤ 0.5% |
| 重复预约率 | 0（幂等生效） |

---

## 六、作为"客服 Agent"还该补的能力（D/E/F 档）

reception 不只是"问答机器人"，它的定位是**门店客服 Agent**。对照客服系统的标准能力矩阵，下面这些是当前完全缺失、但客服场景刚需的。

### 阶段 D：客服能力补齐（P1）

| 能力 | 现状 | 缺口 | 落地方式 |
|---|---|---|---|
| **多轮上下文 ≥30 轮** | 单轮，无历史 | 指代消解、跨轮意图 | 见阶段 B 的分层上下文 |
| **主动回访/跟进** | 无 | 预约前提醒、到店后回访、沉默唤醒 | 新增 `ReceptionOutreachJob`，复用企微渠道推送 |
| **工单全生命周期** | 只有 `createHandoffTask` | 客服转人工后缺"接单/处理/关闭"闭环 | `NailHandoffTask` 已建，补处理动作与 SLA 看板 |
| **知识库自服务** | 有 `KnowledgeEntryService`(254行) | 缺"AI 从对话中挖 FAQ 入库" | 把高频转人工问题聚合为待审 FAQ |
| **满意度闭环** | 有 `ReceptionFeedbackService`(305行) | 缺"负面反馈自动触发转人工+回访" | 反馈与工单联动 |
| **多语言/方言** | 无 | 湖湘非遗场景可能有方言客户 | P2 可选，非首期 |

### 阶段 E：监控与告警（P0，与 A/B 同期）

**现状：监控层很薄。** `ReceptionMetrics`（52 行）只有 counter / timer / gauge 三类技术指标（队列深度、活跃数、耗时），**没有一条业务指标**。这意味着"AI 到底答得对不对、转人工率高不高、成本涨没涨"，现在全是盲区。

必须补齐的指标，分四类：

| 类别 | 指标 | 告警阈值示例 |
|---|---|---|
| **效果** | 意图命中率、转人工率、首响时间、满意度 | 转人工率 > 40% 告警 |
| **质量** | 输出被 `OutputValidator` 拒绝率、低置信度占比 | 拒绝率 > 15% 告警 |
| **成本** | 单轮 token、单轮成本、每日总成本 | 单轮成本 > 预算 120% 告警 |
| **安全** | 敏感词命中、越权尝试、熔断次数、降级次数 | 熔断后仍继续请求告警 |

落点：`ReceptionMetrics` 已接 Micrometer，扩 `event()` / `duration()` 的标签集即可；**关键是把业务语义埋进 `ReceptionAgentRuntime` 与 `ReceptionIntentRouter` 的每个决策分支**（目前只有 Run 表落库，没有实时指标）。

### 阶段 F：管理控制台（P2，依赖前端 build 修复）

现在没有给运营/店长看的"接待中心"面板。需要：

1. **实时看板**：当前在线会话、排队、转人工待处理、今日转化。
2. **对话回放**：Run 表已记录每一步（`ReceptionRunStep`），补一个"按会话查看 AI 决策轨迹"的页面。
3. **租户开关**：`rulesOnly` / `modelEnabled` / `autoAppointmentEnabled` / `contextMaxTurns` 的可视化配置（现在只能改 yml 重启）。
4. **成本账单**：按租户维度看 token 消耗与预估金额。

> 前置：`ruoyi-admin-web` 的 build 必须先修好（见"前置条件"）。

---

## 七、明确不做的事

| 不做的 | 原因 |
|---|---|
| 接入 `service/coding/harness` 的 runtime / loop | 定位相反：它是给开发者改代码/跑构建的 200 步代理，reception 是 3 步消费者接待 |
| 自主 Planner / Multi-Agent 协作 | 与三份权威文档一致决策相悖；高频低客单场景边际收益低、越权风险高 |
| 移植 harness `ContextEngine` 全家桶 | 为巨型上下文设计，对 reception 是过度工程 |
| 与接待共用 Run 审计表 | harness 会执行进程与写文件，共用审计会击穿"AI 不碰业务状态"红线 |
| 直接复制 harness 的 approval 代码 | 强耦合，且该模块**零测试**，复制越多背债越多 |

---

## 八、前置条件与风险

### 必须先处理的前置项

1. **测试基线不是全绿**。最近日志显示 328 项测试有 1 error（MySQL 依赖）、314 项有 2 errors（`WecomChannelAdapterTest`）、Skipped 90。改造前需先确认基线、修复既有失败，否则无法判断新改动是否引入回归。
2. **前端 typecheck / build 未修复**。`ruoyi-admin-web` 的 pnpm 依赖目录不一致问题被《开发执行总方案》§3.3 列为首个工程整改任务。阶段 A/B/C 若要配可视化配置页，需先解决。
3. **默认开关是关的**。`rulesOnly=true` + `modelEnabled=false`，意味着目前线上除 4 类关键词外全部转人工。任何"上线"动作都要同步确认开关灰度策略。

### 风险

| 风险 | 应对 |
|---|---|
| 引入模型后延迟上升，破坏 30 秒响应率 | 意图层设独立超时（≤1.5s），超时即回落关键词 |
| token 成本失控 | 阶段 B 必须与阶段 A 同期接通计量，不可只上模型不设计量 |
| 二次确认增加交互轮次，降低转化 | 回显必须一条消息内完成（结构化卡片式），不追问多轮 |
| 复制 harness 代码引入无测试保护的技术债 | 只复制 0 依赖的纯逻辑类；其余照设计自研 |

---

## 九、建议执行顺序

```
前置：确认测试基线 → 修复既有失败用例 → 修复前端 build（为 F 铺路）
  ↓
阶段 A：意图层结构化（关键词保留为降级）
  ↓
阶段 B：30 轮分层上下文 + token/成本/置信度真实化
  ↓
阶段 E：业务监控指标 + 告警（与 A/B 同期埋点）
  ↓
（A + B + E 上线观测 1-2 周，确认延迟、成本、效果三项达标）
  ↓
阶段 C：预约写入接通 + 结构化二次确认
  ↓
阶段 D：客服能力补齐（主动回访、工单闭环、FAQ 挖掘、满意度联动）
  ↓
阶段 F：管理控制台（实时看板、对话回放、租户开关、成本账单）
```

**A、B、E 三者必须同期完成。** 只上模型不接通计量与监控，会立刻产生不可观测、不可告警的成本黑洞与质量盲区。

---

## 附录：可直接复制的 harness 组件（MIT 协议，Copyright (c) 2026 ruoyi-ai）

经 import 实测，以下类**零内部依赖或轻依赖**，可安全移植：

| 类 | 行数 | 依赖 |
|---|---|---|
| `context/TokenEstimator.java` | 59 | 2 个 model 类型 |
| `context/ContextTokenBudget.java` | 42 | 0 |
| `context/ContextWindow.java` | 13 | 0 |
| `context/ContextEnginePolicy.java` | 18 | 0 |
| `context/ContextCompactionStatus.java` | 11 | 0 |
| `approval/ApprovalState.java` | 14 | 0 |
| `approval/ApprovalDecision.java` | 7 | 0 |

注意：该模块整体 **23,663 行 / 0 个测试**，移植后需自行补测试。
