import dayjs from 'dayjs';

const statusLabels: Record<string, string> = {
  ABANDONED: '已放弃',
  ACTIVE: '启用',
  ACCEPTED: '已接单',
  AI_ACTIVE: 'AI 接待',
  APPLIED: '已申请',
  APPROVED: '已通过',
  ASSIGNED: '已分配',
  AUTHORIZED: '已授权',
  BOOKED: '已确认',
  BLOCKED: '已屏蔽',
  CANCELLED: '已取消',
  CHECKED_IN: '已到店',
  CLOSED: '已关闭',
  COMPLETED: '已完成',
  CONFIRMED: '已确认',
  CONTACT: '普通联系人',
  CUSTOMER: '客户',
  DELIVERED: '已送达',
  DISABLED: '停用',
  DRAFT: '草稿',
  EXPIRED: '已超时',
  FAILED: '失败',
  HANDOFF: '人工接管',
  INACTIVE: '停用',
  INDEXED: '已入库',
  INDEXING: '入库中',
  INTERNAL: '内部人员',
  LEAD: '潜在线索',
  NEW: '新建草稿',
  NO_SHOW: '爽约',
  NORMAL: '正常模式',
  OFFERED: '待响应',
  OPEN: '待处理',
  ORIGINAL: '原创',
  PARTIAL_SUCCEEDED: '部分完成',
  PENDING: '待处理',
  PENDING_CONFIRM: '待确认',
  PROCESSING: '处理中',
  PRODUCING: '生产中',
  PUBLISHED: '已发布',
  QUALITY_CHECK: '质检中',
  QUEUED: '排队中',
  READY: '可用',
  READY_TO_SHIP: '待发货',
  REJECTED: '已拒绝',
  RESTRICTED: '受限',
  RESOLVED: '已完成',
  RETIRED: '已下架',
  RETRY_WAIT: '等待重试',
  REVIEW: '待审核',
  REVOKED: '已撤销',
  REWORK: '待返工',
  RULES_ONLY: '仅规则模式',
  RUNNING: '生成中',
  SENT: '已发送',
  SERVICE_IDENTIFIED: '已选服务',
  SLOT_SELECTED: '已选时段',
  SUCCEEDED: '已完成',
  SUPPLIER: '供应商',
  UNBOUND: '已解绑',
  UNKNOWN: '待确认',
  WAITING: '候补中',
  WAIT_CONFIRM: '待确认预约',
  WAITING_CUSTOMER: '等待补证',
  ADOPTED: '已采纳',
  0: '启用',
  1: '停用',
};

const statusColors: Record<string, string> = {
  ACTIVE: 'green',
  ACCEPTED: 'cyan',
  ADOPTED: 'green',
  AI_ACTIVE: 'blue',
  APPLIED: 'gold',
  APPROVED: 'green',
  ASSIGNED: 'cyan',
  AUTHORIZED: 'green',
  ABANDONED: 'default',
  BOOKED: 'blue',
  BLOCKED: 'red',
  CANCELLED: 'default',
  CHECKED_IN: 'green',
  COMPLETED: 'green',
  CONTACT: 'default',
  CONFIRMED: 'green',
  CUSTOMER: 'green',
  DELIVERED: 'green',
  DISABLED: 'default',
  DRAFT: 'default',
  EXPIRED: 'default',
  FAILED: 'red',
  HANDOFF: 'orange',
  INACTIVE: 'default',
  INTERNAL: 'blue',
  LEAD: 'gold',
  NEW: 'default',
  NO_SHOW: 'red',
  NORMAL: 'green',
  OFFERED: 'gold',
  OPEN: 'orange',
  ORIGINAL: 'green',
  PARTIAL_SUCCEEDED: 'orange',
  PENDING: 'gold',
  PENDING_CONFIRM: 'gold',
  PROCESSING: 'processing',
  PRODUCING: 'processing',
  PUBLISHED: 'green',
  QUALITY_CHECK: 'cyan',
  QUEUED: 'blue',
  READY: 'green',
  READY_TO_SHIP: 'green',
  REJECTED: 'red',
  RESTRICTED: 'red',
  RESOLVED: 'green',
  RETIRED: 'default',
  RETRY_WAIT: 'orange',
  REVIEW: 'gold',
  REVOKED: 'default',
  REWORK: 'red',
  RULES_ONLY: 'orange',
  RUNNING: 'processing',
  SENT: 'green',
  SERVICE_IDENTIFIED: 'blue',
  SLOT_SELECTED: 'blue',
  SUCCEEDED: 'green',
  SUPPLIER: 'cyan',
  UNBOUND: 'default',
  UNKNOWN: 'default',
  WAITING: 'blue',
  WAIT_CONFIRM: 'gold',
  WAITING_CUSTOMER: 'orange',
  0: 'green',
  1: 'default',
};

export function formatCent(value?: null | number) {
  return `¥${((value ?? 0) / 100).toLocaleString('zh-CN', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

/** 后端时间统一是 epoch 毫秒或 ISO 串；这里统一按本地时间展示。 */
export function formatDateTime(value?: null | number | string) {
  if (value === undefined || value === null || value === '') return '-';
  const parsed = dayjs(value);
  return parsed.isValid() ? parsed.format('YYYY-MM-DD HH:mm') : '-';
}

export function formatRate(value?: null | number) {
  return `${((value ?? 0) * 100).toFixed(1)}%`;
}

export function statusLabel(status?: null | string) {
  if (!status) return '-';
  return statusLabels[status] ?? status;
}

export function statusColor(status?: null | string) {
  if (!status) return 'default';
  return statusColors[status] ?? 'default';
}

export function parseTags(value?: null | string): string[] {
  if (!value) return [];
  try {
    const parsed = JSON.parse(value);
    return Array.isArray(parsed) ? parsed.map(String) : [];
  } catch {
    return value
      .split(',')
      .map((item) => item.trim())
      .filter(Boolean);
  }
}

export function safeJson(value?: null | string) {
  if (!value) return undefined;
  try {
    return JSON.parse(value);
  } catch {
    return value;
  }
}
