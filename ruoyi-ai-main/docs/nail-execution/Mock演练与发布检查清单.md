# P0 Mock 演练对照清单（§6.2 十二项 → 自动化测试 + 人工步骤）

- 版本：v1.0
- 日期：2026-09-06
- 用途：接入真实企业微信前的发布门禁。每一项要么已有自动化回归测试，要么给出可执行的人工演练步骤。
- 结论栏含义：✅ 已自动化覆盖；🛠 需按步骤人工在 Mock 渠道执行一次并记录报告。

| # | 演练项 | 覆盖方式 | 结论 |
| --- | --- | --- | --- |
| 1 | 重复回调、乱序回调、发送已成功但本地状态未知 | `tenRepeatedDeliveriesInsertOnlyOneInboundMessage`（入站 ×10）、`replayedOutboundUsesStableIdempotencyKeyAndProducesOneDelivery`、`earlierInboundMessagesBlockLaterOnesByTimeThenPersistentId`、Worker `successfulSendCompletesWithChannelExternalMessageId`（alreadySent 分支） | ✅ |
| 2 | 模型 429 / 5xx / 超时 | `hardTimeoutOpensCircuitAfterConfiguredFailures`、`recoveryProbeRunsAloneAndSuccessClosesCircuit`、`failedRecoveryProbeReopensCircuitImmediately`、`modelFailureCreatesOneHandoffAndOneReplyAcrossSendRetryReplay`、`VolcengineImageProviderTest`（429/400 透传与降级） | ✅ |
| 3 | Embedding / RAG / Redis 不可用 | `modelFailureProducesAuditableHandoffDecision` + TenantMode fail-closed（`tenantModeLookupFailureFailsClosedForModelOnly`） | ✅ |
| 4 | 消息与知识线程池分别满载 | Worker `earlierInboundDefersProcessingWithoutClaimingLease`（延迟不丢失）、`oneTenantQueueLimitDoesNotConsumeAnotherTenantsAllowance`；人工步骤见 §满载演练 | 🛠 人工补一次 |
| 5 | 数据库短暂失败、恢复任务重放 | `exhaustedExpiredLeasesHaveAnExplicitDeadLetterExit`、`completionAndFailureRequireTheCurrentLeaseOwner`、Worker 失败/死信用例；人工步骤：压停 DB 30s 后观察 `ReceptionRecoveryJob` 日志重放 | 🛠 人工补一次 |
| 6 | 人工接管期间客户继续发消息 | `handoffConversationPersistsInboundWithoutInvokingAgentOrCreatingReply` + Worker `suppressedDeliveryNeverReachesChannelDuringHandoff` | ✅ |
| 7 | 两租户同外部用户/同请求 ID/同知识标题 | `foreignTenantEntryIsRejectedEvenIfMapperOrVectorStoreReturnsIt`、`appliesTenantFilterInsideKnnAndRejectsForeignMetadataAfterSearch`、租户限流用例 | ✅ |
| 8 | 同会话乱序到达、Worker 宕机、租约恢复 | `earlierInboundDefersProcessingWithoutClaimingLease`（延迟）、`lostClaimSkipsProcessingSoAnotherWorkerKeepsTheLease`（抢占）、`exhaustedExpiredLeasesHaveAnExplicitDeadLetterExit`（死信） | ✅ |
| 9 | 单租户突发流量、恶意重复消息、成本额度耗尽 | `oneTenantQueueLimitDoesNotConsumeAnotherTenantsAllowance`、`tenantConcurrencyLimited`；成本额度人工步骤：把 `max-cost-cent-per-run` 临时调 0 触发预算转人工 | 🛠 人工补一次 |
| 10 | 客户上传带提示注入的图片/文件/链接 | `masksPersonalDataAndTreatsInjectedInstructionsAsQuotedData`、`rejectsUnverifiedPricesAndInternalFields` | ✅ |
| 11 | 接管无人认领、首响超时、跨班转交、恢复 AI | `firstResponseTimeoutEscalatesOnceWithAuditTrail`、`concurrentOrRepeatedEscalationDoesNotDuplicateAudit`、`escalationScanIsSkippedWhenModuleDisabled`；转交/恢复 AI 走管理端 API，人工步骤一次 | 🛠 人工补一次 |
| 12 | 联系人线索转客户、供应商标记、身份合并/解绑 | `ContactGovernanceServiceTest` 全组（`customer/service/ContactGovernanceServiceTest`） | ✅ |

## 企微渠道新增回归（本轮补齐）

| 演练项 | 覆盖测试 |
| --- | --- |
| 回调验签失败 / 外部租户回包 / 渠道未启用 | `WecomChannelAdapterTest.tamperedSignatureOrForeignCorpIsRejected` |
| 事件通知 → sync_msg 拉取、游标推进、客服消息过滤 | `WecomChannelAdapterTest.kfEventNotificationPullsCustomerMessagesThroughSyncMsg` |
| send_msg 幂等键传递、token 缓存、errcode 失败转换 | `WecomChannelAdapterTest.sendUsesKfSendMsgWithIdempotencyKeyAndMapsErrcode`、`sendFailureIsConvertedToFailedResultWithSanitizedReason` |
| 回调加解密算法（官方兼容） | `WecomCryptoTest`（往返、receiveId 校验、签名、篡改拒绝） |
| 触达任务经企微网关投递、失败进入重试 | `WecomTouchDeliveryGatewayTest` |

## 三项人工演练执行要点

1. **满载演练**：`nail.reception.queue-capacity=2`、`worker-threads=1` 起动，灌 20 条 Mock 消息；验证 webhook 全部 200、消息全部落库、恢复任务逐步重放、无重复回复。
2. **数据库中断演练**：演练窗口内 `docker pause nail-mysql` 30 秒；恢复后确认 `ReceptionRecoveryJob` 日志出现重放、消息最终 `PROCESSED`、无死信积压。
3. **预算转人工演练**：`max-cost-cent-per-run=0` 后发开放问题；确认回复兜底文案、恰好创建一次接管任务、`nail_reception_run` 记录预算超限原因。
