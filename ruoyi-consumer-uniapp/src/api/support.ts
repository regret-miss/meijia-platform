// 24 小时 AI 智能客服 & 微信客服 / 公众号多渠道协同接口（对应 ConsumerReceptionController）
import { request, genRequestId } from '@/utils/request'

export interface SupportConversation {
  id: number
  channelUserId: number
  externalUserId: string
  nickname: string
  channelCode: string
  /** AI_ACTIVE: 24h AI 自动接待中；HANDOFF / MANUAL_ACTIVE: 已转接人工店员；CLOSED: 已关闭 */
  status: 'AI_ACTIVE' | 'HANDOFF' | 'MANUAL_ACTIVE' | 'CLOSED' | string
  lastMessageTime: string | null
  lastResponseTime: string | null
  unresolvedCount: number
  handoffTaskId: number | null
  createTime: string
  updateTime: string
}

export interface SupportMessage {
  id: number
  conversationId: number
  replyToMessageId: number | null
  /** INBOUND: 消费者发送；OUTBOUND: AI 助手或门店店员回复 */
  direction: 'INBOUND' | 'OUTBOUND'
  messageType: string
  content: string
  processedStatus: string
  receivedTime: string | null
  sentTime: string | null
  failureReason: string | null
  createTime: string
  evidenceSummary: string | null
}

export interface ExternalChannelsConfig {
  wecomEnabled: boolean
  wecomCorpId: string
  wecomKfUrl: string
  wechatMpEnabled: boolean
  wechatMpAccountName: string
  wechatMpFollowUrl: string
}

export interface SupportSessionView {
  conversation: SupportConversation
  messages: SupportMessage[]
  quickQuestions: string[]
  externalChannels: ExternalChannelsConfig
}

export interface SupportSendResult {
  conversation: SupportConversation
  inbound: SupportMessage | null
  reply: SupportMessage | null
}

const BASE = '/open/nail/support'

export function getSupportSession(): Promise<SupportSessionView> {
  return request<SupportSessionView>('GET', `${BASE}/session`)
}

export function pollSupportMessages(afterMessageId = 0, limit = 50): Promise<SupportMessage[]> {
  return request<SupportMessage[]>('GET', `${BASE}/messages`, { afterMessageId, limit })
}

export function sendSupportMessage(content: string, orderId?: number | string): Promise<SupportSendResult> {
  const numericOrderId = orderId && /^\d+$/.test(String(orderId)) ? Number(orderId) : undefined
  return request<SupportSendResult>('POST', `${BASE}/messages`, {
    clientMessageId: genRequestId(),
    content,
    orderId: numericOrderId
  })
}

export function requestSupportHandoff(reason?: string): Promise<SupportSessionView> {
  return request<SupportSessionView>('POST', `${BASE}/handoff`, { reason: reason || '消费者主动转人工客服' })
}

export function resumeSupportAi(): Promise<SupportSessionView> {
  return request<SupportSessionView>('POST', `${BASE}/resume-ai`)
}

export function submitSupportFeedback(
  messageId: number,
  helpful: boolean,
  note = ''
): Promise<{ messageId: number; helpful: boolean; recorded: boolean }> {
  return request('POST', `${BASE}/messages/${messageId}/feedback`, { helpful, note })
}
