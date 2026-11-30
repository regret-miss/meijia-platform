// 展示格式化：金额（分→元）、状态中文映射、时间

const STATUS_TEXT: Record<string, string> = {
  PENDING_PAYMENT: '待支付',
  CONFIRMED: '已确认',
  PAID: '已支付',
  UNPAID: '未支付',
  CANCELLED: '已取消',
  CLOSED: '已关闭',
  COMPLETED: '已完成',
  APPLIED: '售后申请中',
  REFUNDING: '退款中',
  REFUNDED: '已退款',
  // 手部档案状态（HandProfileService / HandProfileReviewService 的完整取值集）
  DRAFT: '建档中',
  SUBMITTED: '待校准',
  AWAITING_CONFIRMATION: '待确认版本',
  RETAKE_PHOTO: '需重新拍摄',
  REMEASURE: '需重新测量',
  PRODUCING: '生产中',
  REWORK: '返工中',
  QUALITY_CHECK: '质检中',
  READY_TO_SHIP: '待发货',
  SHIPPED: '已发货',
  DELIVERED: '已签收',
  RECEIVED: '已收货',
  ACCEPTED: '已接单',
  ASSIGNED: '已派单',
  RESOLVED: '已办结',
  REJECTED: '已驳回'
}

const SUCCESS_SET = ['CONFIRMED', 'PAID', 'COMPLETED', 'RECEIVED', 'ACCEPTED', 'ASSIGNED', 'RESOLVED', 'REFUNDED', 'PUBLISHED', 'REVIEW_PENDING', 'DELIVERED']
const WARN_SET = [
  'PENDING_PAYMENT', 'UNPAID', 'PRODUCING', 'REWORK', 'QUALITY_CHECK', 'READY_TO_SHIP', 'APPLIED', 'REFUNDING',
  'SUBMITTED', 'AWAITING_CONFIRMATION', 'RETAKE_PHOTO', 'REMEASURE',
  'QUICK_BUILDING', 'QUICK_READY', 'ENHANCEMENT_QUEUED', 'ENHANCEMENT_SUBMITTING', 'ENHANCEMENT_RUNNING',
  'DOWNLOADING', 'VALIDATING', 'FALLBACK_READY',
  // 隐私申请（ConsumerPrivacyService）
  'QUEUED'
]
const DANGER_SET = ['CANCELLED', 'CLOSED', 'REJECTED', 'FAILED_FINAL', 'FAILED', 'BLOCKED']

/** 分 → 元，如 12345 → ¥123.45 */
export function formatCent(cents: number | null | undefined): string {
  if (cents === null || cents === undefined || Number.isNaN(cents)) return '-'
  return `¥${(cents / 100).toFixed(2)}`
}

/** 元（用户输入）→ 分 */
export function yuanToCent(yuan: number): number {
  return Math.round(yuan * 100)
}

export function statusText(status: string | null | undefined): string {
  if (!status) return '-'
  return STATUS_TEXT[status] || status
}

export function statusTagClass(status: string | null | undefined): string {
  if (!status) return 'tag'
  if (SUCCESS_SET.indexOf(status) >= 0) return 'tag tag-success'
  if (WARN_SET.indexOf(status) >= 0) return 'tag tag-warn'
  if (DANGER_SET.indexOf(status) >= 0) return 'tag tag-danger'
  return 'tag tag-info'
}

/** ISO 时间 → 'YYYY-MM-DD HH:mm' */
export function formatTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 16)
}

/** 通知/消息里的手机号等脱敏兜底 */
export function maskPhone(phone: string): string {
  if (phone.length >= 7) return `${phone.slice(0, 3)}****${phone.slice(-4)}`
  return phone
}
