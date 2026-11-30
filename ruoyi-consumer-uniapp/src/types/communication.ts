// 沟通 / 通知 / 售后（对应 ordermessage、notification、aftersale 域）

export interface OrderMessage {
  id: number
  tenantId: string
  conversationId: number
  senderType: string
  senderId: number
  clientMessageId: string
  eventType: string | null
  body: string | null
  /** 服务端组装的 JSON（附件描述符等），客户端只读，发送时不可自定义该字段。 */
  payload: string | null
  createTime: string
}

/** 会话附件描述符（服务端组装进 payload.attachments），对象键内含 orderId，客户端不可自造。 */
export interface MessageAttachment {
  fileKey: string
  mediaType: string
  sizeBytes: number
  sha256: string
}

export interface Notification {
  id: number
  tenantId: string
  consumerId: number
  templateCode: string
  title: string
  body: string
  bizType: string | null
  bizId: number | null
  readFlag: number
  readTime: string | null
  createTime: string
}

export type AfterSaleType = 'REDO' | 'PART_REFUND' | 'FULL_REFUND'

export interface AfterSaleItem {
  id: number
  tenantId: string
  afterSaleId: number
  orderItemId: number
  quantity: number
  amount: number
}

export interface AfterSaleEvidence {
  id: number
  tenantId: string
  afterSaleId: number
  fileKey: string
  mediaType: string
  uploadedBy: number
  uploadedByType: string
  createTime: string
}

export interface AfterSale {
  id: number
  tenantId: string
  orderId: number
  consumerId: number
  type: string
  status: string
  reason: string
  expectedAmount: number
  rulesVersion: string
  applyRequestId: string
  resolvedTime: string | null
  createTime: string
  updateTime: string
}

export interface AfterSaleDetail {
  afterSale: AfterSale
  items: AfterSaleItem[]
  evidence: AfterSaleEvidence[]
}

export interface AfterSaleApplyItem {
  orderItemId: number
  quantity: number
  amount: number
}