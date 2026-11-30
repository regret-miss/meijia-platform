# 接待 Agent 全面升级统一实施方案

> 版本：v2.0（统一版）
> 日期：2026-09-12
> 适用范围：`ruoyi-modules/ruoyi-nail/src/main/java/org/ruoyi/nail/reception/**`
> 基线文档：`AI美甲经营助手-Agent架构与实施方案.md` v1.2、`AI美甲经营助手-Agent-P0执行文档.md` v1.4
> 本文件为**最终统一版**，覆盖：意图理解、30 轮上下文、工具调用、主动服务、反馈闭环、监控告警、管理控制台，一次性规划。

---

## 零、一句话结论

把 reception 从「关键词路由 + 厚治理壳」升级为「**会理解、会记忆、会调用工具、会主动服务、越用越聪明**」的完整客服 Agent，**治理层不动，只补智能层与经营层**。

---

## 一、现状诊断（逐文件核查结论）

### 1.1 三层能力不均衡

| 层 | 完成度 | 依据 |
|---|---|---|
| 治理 / 合规 | ~95% | 隐私脱敏、数据主体请求、保留策略、租户模式、限流熔断、SLA、反馈回归、知识治理 |
| 工程 / 基建 | ~80% | Run/Step 审计、幂等 requestId、`REQUIRES_NEW` 事务、启动恢复、Worker 队列、渠道适配 |
| **认知 / 智能** | **~20%** | ai 352 + tool 311 + runtime 197 + 意图 110 ≈ 970 行 |

### 1.2 六个核心病灶

| # | 病灶 | 证据 | 影响 |
|---|---|---|---|
| 1 | 意图靠 27 个关键词 | `ReceptionIntentRouter` 硬编码 `List.of(...)` | "贵不贵""周末方便吗"全漏判 → 转人工 |
| 2 | 无槽位抽取 | 预约需 service/slot/technician，关键词抽不出 | 预约无法自动化 |
| 3 | 无对话记忆 | `ContextAssembler.assemble(question, evidence)` 无 history | 指代消解失败 |
| 4 | 置信度假 | `evidence.isEmpty()?0.45:0.82` + `reply()` 写死 1D | 门禁 `confidence<0.65` 永远通过 |
| 5 | 计量是空的 | `setInputToken(0)` 等全硬编码 | `maxCostCentPerRun=5` 拦不住 |
| 6 | 工具被写死 | `ReceptionToolRegistry` 按 capability 一对一 if-else | 模型无选工具能力 |

### 1.3 关键好消息（决定方案可行性）

- **工具调用能力现成**：langchain4j **1.17.2-beta27** 已引入，`ruoyi-chat/CodingServiceImpl` 里有 `AiServices.builder(CodingAgent.class).chatModel(...).tools(...)` 完整示例，`@Tool` 注解可用。**不需要引任何新框架。**
- **查最近 N 条消息的能力已存在**：`ReceptionProcessingService.createHandoff()` 已查 `.last("limit 10")`，复用即可，无需新表。
- **`ReceptionAgentRuntime.execute` 已持有 `conversationId`**，只是没用来加载历史。
- **6 个工具 + 1 个写操作**，业务面干净，天然适合工具调用，风险可控。

---

## 二、总原则（红线，不可破）

1. **不引入新框架**，不接 `service/coding/harness` runtime，不做自主 Planner / Multi-Agent。
2. **治理层不动**。AI 仍不得成为支付/订单/退款/结算/隐私的事实来源。
3. **预算不放宽**：`maxSteps=3` 不变；`maxModelCalls` 仅从 1 放宽到"意图 1 + 生成 1 + 工具后 1"。
4. **每阶段独立可上线、可回滚**，均保留规则降级路径。
5. **A/B/E 必须同期**：上模型必同时接计量与监控，否则产生成本黑洞 + 质量盲区。

---

## 三、六个阶段全景

| 阶段 | 主题 | 优先级 | 解决病灶 |
|---|---|---|---|
| A | 意图理解（结构化分类 + 槽位抽取） | **P0** | #1 #2 |
| B | 30 轮分层上下文 + 真实计量 | **P0** | #3 #4 #5 |
| C | 工具调用（模型自主选工具） | **P0** | #6 |
| D | 预约写入 + 二次确认 | P1 | 转化率 |
| E | 监控 + 告警 | **P0** | 盲区 |
| F | 主动服务 + 反馈闭环 + 控制台 | P1/P2 | 经营闭环 |

> P0 = 第一期必须完成；P1 = 第二期；P2 = 第三期。

---

## 四、阶段 A：意图理解（P0）

### 目标
把 27 关键词换成一次结构化 LLM 调用，输出 `{intent, confidence, slots}`。关键词表**保留为降级快速通道**。

### 改动清单

| 文件 | 动作 |
|---|---|
| `ai/ReceptionIntentClassifier.java` | 新增：调模型返回结构化 JSON |
| `ai/ReceptionIntentResult.java` | 新增：record（intent / confidence / slots） |
| `service/ReceptionIntentRouter.java` | 改造：敏感词→关键词快速通道→模型分类→失败回落 |
| `config/ReceptionProperties.java` | 新增 `intentModelEnabled`（默认 false） |

### 关键设计
- **SENSITIVE 优先**：敏感词命中不调模型，直接转人工（零延迟零成本）。
- **白名单校验**：intent 必须落在枚举内，越界即回落关键词。
- **失败回落**：模型超时/不可用 → 走原关键词逻辑，不新增转人工。
- **槽位 schema**：`{serviceType, timePreference, technician, partySize}`，为 C/D 阶段预约铺路。

### 验收
意图漏判率 ↓50%、无谓转人工率 ↓30%、意图层 P95 延迟 ≤1.5s。

---

## 五、阶段 B：30 轮分层上下文 + 真实计量（P0）

### 目标
记住 ≥30 轮对话，token/成本/置信度真实化。

### 分层上下文（核心设计）

| 层 | 内容 | 策略 |
|---|---|---|
| L1 近场 | 最近 30 轮原始消息 | 完整保留，超长截断 |
| L2 中程摘要 | 30 轮之前滚出的关键事实 | **确定性抽取**（服务/价格/时段/偏好），不调模型 |
| L3 长期画像 | `NailCustomerProfile`（偏好/消费/到店） | 常驻 |

**为什么分层而非傻存 30 条**：询价→比款→定时→确认往往跨 30+ 轮，纯滑窗丢偏好；但也不搬 harness `ContextEngine`（过度工程）。**30 轮滑窗 + 单层增量摘要** 是甜点。

**摘要用"抽取式"而非"生成式"**：对齐 Codex harness 官方验证的省 token 经验，P0 不额外耗 token。

### 改动清单

| 文件 | 动作 |
|---|---|
| `ai/ConversationContextLoader.java` | 新增：复用 createHandoff 查询，按 `contextMaxTurns` 加载 |
| `ai/ConversationSummarizer.java` | 新增：确定性抽取摘要 |
| `ai/ReceptionContextAssembler.java` | 改造：`assemble(question, evidence, history, summary)` |
| `ai/RuoYiReceptionAnswerGenerator.java` | 改造：message list 多轮 + 真实 usage + 去假置信度 |
| `ai/GeneratedReceptionAnswer.java` | 改造：加 inputTokens/outputTokens |
| `runtime/ReceptionAgentRuntime.java` | 改造：写真实 token/成本 |
| `service/ReceptionDecision.java` | 改造：confidence 语义修正 |
| `config/ReceptionProperties.java` | 新增 `contextMaxTurns`(30) / `contextMaxTokens` |
| `ai/TokenEstimator.java` | 可选移植：复制 harness 的（59 行） |

### 关键设计
- **脱敏覆盖 history + summary**：`mask()` 现在只作用于 question/evidence，历史里的手机号原文会漏。
- **置信度双轨**：模型自评 + `OutputValidator` 校验联合判定。
- **成本墙真实生效**：token 接通后 `maxCostCentPerRun=5` 才有意义。

### 验收
多轮指代准确率 ≥80%、token 计量偏差 ≤10%、Run 表 token 非零率 100%、单轮成本可观测告警。

---

## 六、阶段 C：工具调用（P0，决定性一步）

### 目标
从"代码 if-else 写死路由"升级为"模型自主判断该用哪个工具"。

### 技术路径（已验证可行）
现有 6 个 `ReceptionTool`（实现 `ReceptionTool` 接口）→ 改为暴露 `@Tool` 注解方法，通过 `AiServices.builder(ReceptionAgent.class).chatModel(...).tools(...)` 注册。

参考实现已在仓库内：`ruoyi-modules/ruoyi-chat/src/main/java/org/ruoyi/service/coding/impl/CodingServiceImpl.java:106`。

### 改动清单

| 文件 | 动作 |
|---|---|
| `agent/ReceptionAgent.java` | 新增：AiServices 接口定义（方法 + 工具签名） |
| `tool/*.java`（6 个工具） | 改造：暴露 `@Tool` 注解方法 |
| `tool/ReceptionToolRegistry.java` | 改造：由 EnumMap 改为装配给 AiServices |
| `runtime/ReceptionAgentRuntime.java` | 改造：循环内支持 tool-call 结果回填 |
| `service/ReceptionIntentRouter.java` | 简化：模型分类后交由工具调用层 |

### 关键设计（安全红线）
- **写操作（CREATE_APPOINTMENT）仍走独立审批**，不放进 AiServices 的自动工具集——**只读工具让模型自由调，写工具必须人工确认**。这与 harness 的 `ToolCapability`（READ/WRITE/EXECUTE 分级）思想一致，但实现自己写。
- **工具结果校验**：`ReceptionOutputValidator` 扩展到对工具参数（尤其价格/时段）做白名单校验。
- **循环上限**：单轮内工具调用 ≤3 次（`maxToolCalls=3` 不变），超限转人工。

### 验收
模型自主选工具准确率 ≥90%、无越权写操作、工具调用后 P95 延迟 ≤5s。

---

## 七、阶段 D：预约写入 + 二次确认（P1）

### 现状
`AppointmentCreationTool` 代码完整（`create()+confirm()+REQUIRES_NEW`+幂等），仅被 `autoAppointmentEnabled=false` 锁住。缺结构化回显二次确认。

### 改动清单

| 文件 | 动作 |
|---|---|
| `service/AppointmentConfirmationService.java` | 新增：结构化回显 + 等确认 |
| `tool/AppointmentCreationTool.java` | 改造：前置校验必须存在已确认草稿 |
| `service/AppointmentDraftService.java` | 对接：WAIT_CONFIRM 触发回显 |
| 数据库 | 可能新增：确认回执（字段一变旧确认失效） |

### 关键设计
- **确认是显式动作**，不能"没反对就默认通过"。
- **字段一变，旧确认立即失效**（防"确认 A 却写 B"）。
- **审批模型参考 harness `ApprovalState`**（14 行枚举），实现自己写。

### 验收
转化率 ≥30%、误预约率 ≤0.5%、重复预约率 0。

---

## 八、阶段 E：监控 + 告警（P0，与 A/B/C 同期）

### 现状
`ReceptionMetrics`（52 行）只有 counter/timer/gauge 技术指标，**零业务指标**——效果、质量、成本、安全全是盲区。

### 四类指标

| 类别 | 指标 | 告警示例 |
|---|---|---|
| 效果 | 意图命中率、转人工率、首响时间、满意度 | 转人工率 >40% |
| 质量 | 输出拒绝率、低置信度占比 | 拒绝率 >15% |
| 成本 | 单轮 token、单轮成本、日总成本 | 单轮 >预算120% |
| 安全 | 敏感词命中、越权尝试、熔断/降级次数 | 熔断后仍请求 |

### 改动清单
- `ReceptionMetrics.java` 扩标签集。
- 在 `ReceptionAgentRuntime` / `ReceptionIntentRouter` 每个决策分支埋业务语义埋点。
- 新增告警规则配置（可对接现有告警通道）。

---

## 九、阶段 F：主动服务 + 反馈闭环 + 控制台（P1/P2）

### F1 主动服务（P1）
从"被动等问"变"主动触达"。原料已齐：企微渠道 `WecomChannelAdapter`(220 行)、客户画像 `NailCustomerProfile`、`AppointmentDraftService`。

| 能力 | 落地 |
|---|---|
| 咨询未下单跟进 | `ReceptionOutreachJob` 定时扫"询价但未预约"客户 |
| 预约前提醒 | 预约前 N 小时推提醒 |
| 到店回访/求评价 | 到店后触发 |
| 沉默唤醒 | 7 天沉默老客触达 |

### F2 反馈闭环（P1，让 agent 越用越聪明）
现状：`ReceptionFeedbackService`(305 行) 记录的满意度是**死数据**，没回灌。

闭环：
```
差评 → 回看该轮对话 → 定位错在哪步 → 聚成 FAQ/修知识库 → 下次不再错
```

### F3 管理控制台（P2，依赖前端 build 修复）
1. 实时看板：在线会话、排队、待处理转人工、今日转化。
2. 对话回放：按会话看 AI 决策轨迹（`ReceptionRunStep` 已记录）。
3. 租户开关可视化：`rulesOnly`/`modelEnabled`/`autoAppointmentEnabled`/`contextMaxTurns`（现在只能改 yml）。
4. 成本账单：按租户维度 token 消耗与金额。

---

## 十、执行顺序与里程碑

```
M0  前置：修复测试基线（328项1error/314项2errors/Skipped 90）+ 修复前端 build
  ↓
M1  A + B + C + E 同期上线（理解 + 记忆 + 工具 + 监控，四件套缺一不可）
  ↓
M2  观测 1~2 周：延迟、成本、效果三项达标
  ↓
M3  D 预约写入 + 二次确认（转化率）
  ↓
M4  F1 主动服务 + F2 反馈闭环
  ↓
M5  F3 管理控制台
```

**核心铁律：A/B/C/E 四件套必须同期。** 只上模型不接计量监控 = 成本黑洞 + 质量盲区。

---

## 十一、风险与应对

| 风险 | 应对 |
|---|---|
| 模型延迟破坏 30s 响应率 | 意图层独立超时 ≤1.5s，超时回落关键词 |
| token 成本失控 | 与 A 同期接计量，设告警 |
| 工具调用越权写操作 | 只读工具自由调，写工具独立审批 |
| 二次确认降低转化 | 回显单条消息内完成，不多轮追问 |
| 复制 harness 代码引入技术债 | 只复制 0 依赖纯逻辑类，其余自研 |

---

## 十二、可复用 harness 组件清单（MIT，Copyright (c) 2026 ruoyi-ai）

| 类 | 行数 | 依赖 | 用途 |
|---|---|---|---|
| `context/TokenEstimator.java` | 59 | 2 | token 估算兜底 |
| `context/ContextTokenBudget.java` | 42 | 0 | token 预算 |
| `context/ContextWindow.java` | 13 | 0 | 窗口配置 |
| `context/ContextEnginePolicy.java` | 18 | 0 | 上下文策略 |
| `approval/ApprovalState.java` | 14 | 0 | 审批状态机（参考） |
| `approval/ApprovalDecision.java` | 7 | 0 | 审批决策（参考） |

注意：harness 整体 23,663 行**零测试**，移植后须自行补测试。
