import { requestClient } from '#/api/request';

type Id = number | string;

export type ReceptionModeValue = 'NORMAL' | 'RULES_ONLY';

export type FeedbackRootCause =
  | 'CHANNEL'
  | 'CONTEXT'
  | 'KNOWLEDGE'
  | 'MODEL'
  | 'RETRIEVAL'
  | 'RULE'
  | 'TOOL';

export type FeedbackResolutionAction =
  | 'ADD_TEST'
  | 'ADJUST_THRESHOLD'
  | 'HANDOFF'
  | 'NO_CHANGE'
  | 'UPDATE_KNOWLEDGE'
  | 'UPDATE_RULE';

export type DataSubjectRequestType = 'ERASE' | 'EXPORT';

export interface ReceptionTenantModeVo {
  mode: string;
  reason: string;
  automatic: boolean | null;
  consecutiveModelFailures: number | null;
  failureWindowStart: string | null;
  consecutiveQualityFailures: number | null;
  qualityWindowStart: string | null;
  escalationAssigneeId: number | null;
  triggeredTime: string | null;
  recoveredTime: string | null;
  version: number;
  updateTime: string | null;
}

export interface ReceptionModeChangeInput {
  reason: string;
  /** 省略 = 不变更；0 = 清除并回退全局配置；正数 = 指定员工 ID。 */
  escalationAssigneeId?: number;
}

export interface ReceptionQualitySummaryVo {
  windowStart: string;
  windowEnd: string;
  totalRuns: number;
  completedRuns: number;
  handoffRuns: number;
  /** 0–1 */
  handoffRate: number;
  avgLatencyMs: number;
  p95LatencyMs: number;
  inputTokens: number;
  outputTokens: number;
  evalTotal: number;
  evalPassed: number;
}

export interface CreateReceptionFeedbackRequest {
  correctedReply: string;
  reasonCategory: string;
  rootCause: string;
  resolutionAction: string;
  note?: string;
}

export interface ReceptionFeedbackVo {
  id: Id;
  runId: Id;
  inboundMessageId: Id | null;
  outboundMessageId: Id | null;
  questionMasked: string;
  originalReplyMasked: string;
  correctedReplyMasked: string;
  reasonCategory: string;
  rootCause: string;
  resolutionAction: string;
  route: string;
  policyResult: string;
  knowledgeEvidenceJson: string;
  status: string;
  resolutionNote: string | null;
  regressionCaseId: Id | null;
  operatorId: Id | null;
  reviewedBy: Id | null;
  reviewedTime: string | null;
  expiresTime: string | null;
  createTime: string;
  updateTime: string;
}

export interface ReceptionRegressionCaseVo {
  id: Id;
  sourceFeedbackId: Id;
  caseKey: string;
  questionMasked: string;
  expectedReplyMasked: string;
  expectedRoute: string;
  knowledgeEvidenceJson: string;
  rootCause: string;
  status: string;
  approvedBy: Id | null;
  approvedTime: string | null;
  createTime: string;
}

export interface ReceptionEvalResultVo {
  caseId: Id;
  questionMasked: string;
  expectedRoute: string;
  actualRoute: string;
  routeMatched: boolean;
  /** 0–1 */
  replySimilarity: number;
  passed: boolean;
  /** /run 会回填；/recent 固定为 null。 */
  trajectoryViolations?: null | string[];
  actualReplyMasked: string;
  latencyMs: number;
  error?: string;
}

export interface ReceptionRunStepVo {
  id: Id;
  stepNo: number;
  stepType: string;
  capability: string;
  toolName: string;
  inputSummary: string;
  outputSummary: string;
  evidenceJson: string;
  status: string;
  latencyMs: number;
  failureCode: string;
  createTime: string;
}

export interface ReceptionRunVo {
  id: Id;
  conversationId: Id;
  inboundMessageId: Id;
  requestId: string;
  status: string;
  route: string;
  modelCode: string;
  promptVersion: string;
  startedTime: string;
  finishedTime: string | null;
  latencyMs: number;
  inputToken: number;
  outputToken: number;
  estimatedCostCent: number;
  handoffTaskId: Id | null;
  failureCode: string | null;
  failureReason: string | null;
  traceId: string;
  steps: ReceptionRunStepVo[];
}

export interface DataSubjectExportVo {
  /** 数值主键；与 DataSubjectAuditVo.requestId 含义不同。 */
  requestId: number;
  subjectHash: string;
  generatedTime: string;
  expiresTime: string;
  evidenceHash: string;
  /** JSON 字符串，展示前需 JSON.parse。 */
  dataJson: string;
}

export interface DataSubjectAuditVo {
  /** 数值主键，隐私查询接口用它检索。 */
  id: number;
  /** 字符串幂等请求 ID。 */
  requestId: string;
  channelUserId: number;
  requestType: DataSubjectRequestType;
  status: string;
  subjectHash: string;
  /** 加盐哈希，非明文。 */
  reason: string;
  /** JSON 字符串，逐表计数。 */
  resourceCountsJson: string;
  evidenceHash: string;
  requestedBy: number;
  completedTime: string;
  expiresTime: string | null;
  createTime: string;
}

export interface ReceptionRetentionPolicyVo {
  rawPayloadRetention: string;
  messageContentRetention: string;
  handoffContentRetention: string;
  runAuditRetention: string;
  feedbackContentRetention: string;
  exportSnapshotRetention: string;
  complianceSummaryRetention: string;
}

const config = (requestId: string) => ({
  headers: { 'X-Request-Id': requestId },
});

export const receptionGovernanceApi = {
  // ---------- 接待模式 ----------
  mode: () =>
    requestClient.get<ReceptionTenantModeVo>('/nail/reception-mode'),
  rulesOnly: (data: ReceptionModeChangeInput, requestId: string) =>
    requestClient.post<ReceptionTenantModeVo>(
      '/nail/reception-mode/rules-only',
      data,
      config(requestId),
    ),
  resumeModel: (data: ReceptionModeChangeInput, requestId: string) =>
    requestClient.post<ReceptionTenantModeVo>(
      '/nail/reception-mode/resume-model',
      data,
      config(requestId),
    ),

  // ---------- 质量看板 ----------
  qualitySummary: (params: { from?: string; to?: string }) =>
    requestClient.get<ReceptionQualitySummaryVo>(
      '/nail/reception-quality/summary',
      { params },
    ),

  // ---------- 人工修正反馈 ----------
  feedback: (feedbackId: Id) =>
    requestClient.get<ReceptionFeedbackVo>(
      `/nail/reception-feedback/${feedbackId}`,
    ),
  recordFeedback: (
    runId: Id,
    data: CreateReceptionFeedbackRequest,
    requestId: string,
  ) =>
    requestClient.post<ReceptionFeedbackVo>(
      `/nail/reception-feedback/runs/${runId}`,
      data,
      config(requestId),
    ),
  resolveFeedback: (
    feedbackId: Id,
    data: { resolutionAction: string; resolutionNote: string },
    requestId: string,
  ) =>
    requestClient.post<ReceptionFeedbackVo>(
      `/nail/reception-feedback/${feedbackId}/resolve`,
      data,
      config(requestId),
    ),
  promoteRegression: (
    feedbackId: Id,
    data: { expectedRoute: string },
    requestId: string,
  ) =>
    requestClient.post<ReceptionRegressionCaseVo>(
      `/nail/reception-feedback/${feedbackId}/regression`,
      data,
      config(requestId),
    ),

  // ---------- 回归评测 ----------
  /** /run 不接受任何参数，也不接受 X-Request-Id，因此不做幂等包装。 */
  runEval: () =>
    requestClient.post<ReceptionEvalResultVo[]>('/nail/reception-eval/run'),
  recentEval: (limit = 50) =>
    requestClient.get<ReceptionEvalResultVo[]>('/nail/reception-eval/recent', {
      params: { limit },
    }),

  // ---------- 运行审计 ----------
  run: (runId: Id) =>
    requestClient.get<ReceptionRunVo>(`/nail/reception-runs/${runId}`),

  // ---------- 接待隐私 ----------
  exportChannelUser: (
    channelUserId: Id,
    data: { reason: string },
    requestId: string,
  ) =>
    requestClient.post<DataSubjectExportVo>(
      `/nail/privacy/channel-users/${channelUserId}/export`,
      data,
      config(requestId),
    ),
  eraseChannelUser: (
    channelUserId: Id,
    data: { reason: string },
    requestId: string,
  ) =>
    requestClient.post<DataSubjectAuditVo>(
      `/nail/privacy/channel-users/${channelUserId}/erase`,
      data,
      config(requestId),
    ),
  /** 路径变量名为 requestId，但后端按 DataSubjectAuditVo.id 数值主键检索。 */
  privacyRequest: (auditId: number) =>
    requestClient.get<DataSubjectAuditVo>(
      `/nail/privacy/requests/${auditId}`,
    ),
  privacyRequestExport: (auditId: number) =>
    requestClient.get<DataSubjectExportVo>(
      `/nail/privacy/requests/${auditId}/export`,
    ),
  retentionPolicy: () =>
    requestClient.get<ReceptionRetentionPolicyVo>(
      '/nail/privacy/retention-policy',
    ),
};