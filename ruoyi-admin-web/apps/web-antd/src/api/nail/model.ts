import type { PageQuery } from '#/api/common';

export type NailPageQuery = PageQuery;

/** Long identifiers are serialized as strings when outside JavaScript's safe integer range. */
export type NailId = number | string;

export interface NailServiceVariant {
  id: number;
  serviceId: number;
  name: string;
  priceCent: number;
  durationMinute: number;
  technicianIds: NailId[];
  status: string;
  sort: number;
  createTime: string;
  updateTime: string;
}

export interface NailService {
  id: number;
  serviceCode: string;
  name: string;
  description: string;
  status: string;
  sort: number;
  createTime: string;
  updateTime: string;
  variants: NailServiceVariant[];
}

export interface NailServiceInput {
  serviceCode: string;
  name: string;
  description: string;
  status: string;
  sort: number;
}

export interface NailServiceVariantInput {
  name: string;
  priceCent: number;
  durationMinute: number;
  technicianIds: NailId[];
  status: string;
  sort: number;
}

export interface NailProductSku {
  id: number;
  productId: number;
  skuCode: string;
  name: string;
  priceCent: number;
  stockQuantity: number;
  status: string;
  createTime: string;
  updateTime: string;
}

export interface NailProduct {
  id: number;
  productCode: string;
  name: string;
  productType: string;
  description: string;
  coverAssetId?: number;
  coverName: string;
  coverThumbnailUrl: string;
  status: string;
  sort: number;
  skuCount: number;
  activeSkuCount: number;
  minPriceCent?: number;
  maxPriceCent?: number;
  totalStockQuantity: number | string;
  createTime: string;
  updateTime: string;
  skus: NailProductSku[];
}

export interface NailProductInput {
  productCode: string;
  name: string;
  productType: string;
  description: string;
  coverAssetId?: number;
  status: string;
  sort: number;
}

export interface NailProductSkuInput {
  skuCode: string;
  name: string;
  priceCent: number;
  stockQuantity: number;
  status: string;
}

export interface NailStyleAssetInput {
  name: string;
  category: string;
  style: string;
  colorFamily: string;
  nailShape: string;
  craft: string;
  tags: string[];
  copyrightStatus: string;
  aiUsable: boolean;
  status: string;
}

export interface NailStyleAsset extends NailStyleAssetInput {
  id: number;
  sourceType: string;
  previewUrl: string;
  thumbnailUrl: string;
  sha256: string;
  mimeType: string;
  fileSize: number;
  width: number;
  height: number;
  createTime: string;
  updateTime: string;
}

export interface NailCustomer {
  id: number;
  name: string;
  phoneMasked: string;
  visitCount: number;
  consumeTotalCent: number;
  lastVisitTime?: string;
  nextRefillDate?: string;
  dormantFlag: boolean;
  status: string;
  createTime: string;
  updateTime: string;
}

export interface CustomerPreference {
  id: number;
  customerId: number;
  preferenceKey: string;
  preferenceValue: string;
  sourceType: 'CUSTOMER_EXPLICIT' | 'STAFF_ENTERED';
  sourceChannel?: string;
  sourceReference?: string;
  status: 'CONFIRMED' | 'REVOKED';
  confirmedBy: number;
  confirmedTime: string;
  revokedBy?: number;
  revokedTime?: string;
  revokeReason?: string;
  createTime: string;
  updateTime: string;
}

export interface CustomerPreferenceInput {
  preferenceKey: string;
  preferenceValue: string;
  sourceType: 'CUSTOMER_EXPLICIT' | 'STAFF_ENTERED';
  sourceChannel?: string;
  sourceReference?: string;
}

export interface NailContact {
  id: number;
  channelCode: string;
  externalUserId: string;
  unionId: string;
  nickname: string;
  avatarUrl: string;
  phoneMasked: string;
  status: string;
  customerId?: number;
  customerName: string;
  bindingStatus: string;
  createTime: string;
  updateTime: string;
}

export interface NailContactOperation {
  id: number;
  operation: string;
  channelUserId: number;
  fromStatus: string;
  toStatus: string;
  sourceCustomerId?: number;
  targetCustomerId?: number;
  reason: string;
  operatorId: number;
  rollbackOfId?: number;
  rolledBackById?: number;
  createTime: string;
}

export interface ScheduleSlot {
  id: number;
  technicianId: NailId;
  startTime: string;
  endTime: string;
  capacity: number;
  bookedCount: number;
  remainingCapacity: number;
  status: string;
}

export interface Appointment {
  id: number;
  customerId: number;
  technicianId: NailId;
  slotId: number;
  serviceVariantId: number;
  status: string;
  appointmentTime: string;
  remark: string;
  cancelReason: string;
  createTime: string;
  updateTime: string;
}

export interface WaitlistItem {
  id: number;
  customerId: number;
  serviceVariantId: number;
  preferredStartTime: string;
  preferredEndTime: string;
  status: string;
  expireTime?: string;
  createTime: string;
}

export interface CreationResult {
  id: NailId;
  previewUrl: string;
  mimeType: string;
  fileSize: number;
  width: number;
  height: number;
  score?: number;
  reviewStatus: string;
  reviewNote: string;
  reviewerId?: NailId;
  reviewTime?: string;
  adoptedStyleAssetId?: NailId;
  sort: number;
  createTime: string;
}

export interface CreationTask {
  id: NailId;
  requestId: string;
  title: string;
  taskType: string;
  status: string;
  prompt: string;
  aspectRatio: string;
  resolution: string;
  outputCount: number;
  seed?: number;
  creativeMode: string;
  nailShape: string;
  finish: string;
  designStyle: string;
  layoutStyle: string;
  trendPreset: string;
  referenceStrategy: string;
  colorPalette: string;
  operatorId: NailId;
  startedTime?: string;
  finishedTime?: string;
  errorCode: string;
  errorMessage: string;
  retryCount: number;
  createTime: string;
  updateTime: string;
  results: CreationResult[];
}

export interface CreationTaskInput {
  taskType: string;
  prompt: string;
  title: string;
  aspectRatio: string;
  resolution: string;
  outputCount: number;
  referenceAssetId?: NailId;
  styleReferenceId?: number;
  seed?: number;
  creativeMode: string;
  nailShape: string;
  finish: string;
  designStyle: string;
  layoutStyle: string;
  trendPreset: string;
  referenceStrategy: string;
  colorPalette: string;
}

export interface AdoptCreationResultInput extends NailStyleAssetInput {
  reviewNote: string;
}

export interface TouchTask {
  id: number;
  customerId: number;
  channelCode: string;
  taskType: string;
  scheduledTime: string;
  status: string;
  attemptCount: number;
  maxAttempts: number;
  nextAttemptTime?: string;
  deliveredTime?: string;
  failureReason: string;
  cancelReason: string;
  createTime: string;
  updateTime: string;
}

export interface Conversation {
  id: number;
  channelUserId: number;
  externalUserId: string;
  nickname: string;
  channelCode: string;
  status: string;
  lastMessageTime: string;
  lastResponseTime?: string;
  unresolvedCount: number;
  handoffTaskId?: number;
  createTime: string;
  updateTime: string;
}

export interface ChannelMessage {
  id: number;
  conversationId: number;
  replyToMessageId?: number;
  direction: string;
  messageType: string;
  content: string;
  processedStatus: string;
  receivedTime: string;
  sentTime?: string;
  failureReason: string;
  createTime: string;
}

export interface HandoffTask {
  id: number;
  conversationId: number;
  customerId: number;
  sourceMessageId: number;
  triggerType: string;
  reason: string;
  summaryJson: string;
  recentMessagesJson: string;
  toolsJson: string;
  status: string;
  assigneeId?: NailId;
  resolvedBy?: number;
  resolvedTime?: string;
  resolutionNote: string;
  createTime: string;
  updateTime: string;
}

export interface KnowledgeEntry {
  id: number;
  title: string;
  entryType: string;
  content: string;
  tagsJson: string;
  documentId?: number;
  chunkIndex?: number;
  chunkCount?: number;
  sourceName: string;
  vectorStatus: string;
  embeddingModel: string;
  embeddingDimension?: number;
  indexedVersion?: number;
  indexedTime?: string;
  version: number;
  status: string;
  createTime: string;
  updateTime: string;
}

export interface KnowledgeDocument {
  id: number;
  fileName: string;
  mimeType: string;
  fileSize: number;
  entryType: string;
  tagsJson: string;
  chunkCount: number;
  characterCount: number;
  status: string;
  failureReason: string;
  version: number;
  createTime: string;
  updateTime: string;
}

export interface KnowledgeStateInput {
  expiresTime?: string;
  reason: string;
}

export interface KnowledgeEntryInput {
  title: string;
  entryType: string;
  content: string;
  tagsJson: string;
  status: string;
}

export interface DashboardRate {
  numerator: number;
  denominator: number;
  rate: number;
}

export interface DashboardOverview {
  startDate: string;
  endDate: string;
  timeZone: string;
  generatedAt: string;
  consultationCount: number;
  respondedConversationCount: number;
  averageResponseSeconds: number;
  aiResponseWithin30Seconds: DashboardRate;
  consultationToAppointment: DashboardRate;
  appointments: {
    appointmentCount: number;
    cancelledCount: number;
    checkedInCount: number;
    noShowCount: number;
    pendingOrBookedCount: number;
  };
  customerRetention: DashboardRate;
  spending: {
    amountCent: number;
    averageCustomerSpendCent: number;
    customerCount: number;
    transactionCount: number;
  };
  creationAdoption: DashboardRate;
  todo: {
    failedCreationTaskCount: number;
    failedKnowledgeIndexCount: number;
    failedTouchTaskCount: number;
    openHandoffCount: number;
    /** 逾期未发货：已支付未发货且承诺发货日已过（与订单列表 overdueUnshipped 同口径）。 */
    overdueUnshippedCount: number;
    receptionBacklogCount: number;
  };
}

/** 交易域经营指标（F12）。比率同时带分子/分母，页面只展示不做二次计算。 */
export interface DashboardTradeMetrics {
  startDate: string;
  endDate: string;
  timeZone: string;
  generatedAt: string;
  designGeneration: {
    invocationCount: number;
    succeededCount: number;
    successRate: number;
    averageDurationMs: number;
    estimatedCostCent: number;
  };
  designConfirmation: DashboardRate;
  paymentConversion: DashboardRate;
  assignmentAcceptance: DashboardDuration;
  productionCycle: DashboardDuration;
  qualityFirstPass: DashboardRate;
  refunds: {
    paidAmountCent: number;
    /** 现金流口径：本期渠道确认的退款，可能属于往期订单。 */
    settledRefundAmountCent: number;
    /** 同口径分子：归属本期实收的已结算退款。 */
    attributedRefundAmountCent: number;
    refundRate: number;
  };
  afterSale: DashboardRate;
  /**
   * 准时发货率：分母只含 coveredOrderCount（有承诺发货时间的已发货订单），
   * uncoveredOrderCount 是同期已发货但没有承诺时间的订单数——它们不算准时也不算超时，
   * 两个计数相加等于区间内已发货订单数。
   */
  onTimeShipment: {
    coveredOrderCount: number;
    onTimeOrderCount: number;
    uncoveredOrderCount: number;
    onTimeRate: number;
  };
}

export interface DashboardDuration {
  sampleCount: number;
  averageSeconds: number;
}
