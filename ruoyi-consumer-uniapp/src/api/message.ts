// 订单沟通（ConsumerOrderMessageController）：拉取 / 发送 / 未读数 / 已读 + 图片附件
import { request, genRequestId, uploadFile, fetchImageBase64 } from '@/utils/request'
import type { OrderMessage, MessageAttachment } from '@/types/communication'

const BASE = '/open/nail/orders'

export function listMessages(orderId: number | string, afterMessageId = 0, limit = 50): Promise<OrderMessage[]> {
  return request<OrderMessage[]>('GET', `${BASE}/${orderId}/messages`, { afterMessageId, limit })
}

/**
 * 发送消息。attachmentKeys 是上一步上传得到的对象键（单条最多 3 个）；
 * 纯图片消息允许没有正文，但不能既无正文又无附件（后端校验）。
 */
export function sendMessage(
  orderId: number | string,
  body: string,
  eventType?: string,
  attachmentKeys?: string[]
): Promise<OrderMessage> {
  return request<OrderMessage>('POST', `${BASE}/${orderId}/messages`, {
    clientMessageId: genRequestId(),
    body,
    eventType: eventType || null,
    attachmentKeys: attachmentKeys && attachmentKeys.length > 0 ? attachmentKeys : null
  })
}

/**
 * 上传图片附件（≤5MB JPEG/PNG）。对象键由服务端生成、内含 orderId 且只写私有 OSS，
 * 客户端拿到的键只能用于本订单，因此这里不需要（也无法）传对象键。
 */
export function uploadMessageAttachment(orderId: number | string, filePath: string): Promise<MessageAttachment> {
  return uploadFile<MessageAttachment>(`${BASE}/${orderId}/messages/attachments`, filePath, 'file')
}

/** 附件字节（需鉴权）：按消息 + 序号读取，返回可直接用于 image 的 data URL */
export function fetchMessageAttachment(
  orderId: number | string,
  messageId: number | string,
  index: number,
  mime = 'image/jpeg'
): Promise<string> {
  return fetchImageBase64(`${BASE}/${orderId}/messages/${messageId}/attachments/${index}`, mime)
}

export function messageUnreadCount(orderId: number | string): Promise<number> {
  return request<number>('GET', `${BASE}/${orderId}/messages/unread-count`)
}

export function markMessagesRead(orderId: number | string, lastMessageId: number): Promise<void> {
  return request<void>('POST', `${BASE}/${orderId}/messages/read`, { lastMessageId })
}