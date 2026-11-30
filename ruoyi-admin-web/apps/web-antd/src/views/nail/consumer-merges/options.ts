import type { MergeRejection, MergeRequestState } from '#/api/nail/consumer-merge';

export const stateLabels: Record<MergeRequestState, string> = {
  PENDING_REVIEW: '待处理', CANCELLED: '用户已撤回', REJECTED: '已驳回', EXPIRED: '验证已过期', EXECUTED: '已执行', ROLLED_BACK: '已回滚',
};
export const rejectionLabels: Record<MergeRejection, string> = {
  IDENTITY_UNCLEAR: '身份归属无法核实', DUPLICATE_NOT_CONFIRMED: '无法确认属于同一消费者', USER_WITHDREW: '用户撤回申请',
};
export const stateOptions = Object.entries(stateLabels).map(([value, label]) => ({ value, label }));
export const rejectionOptions = Object.entries(rejectionLabels).map(([value, label]) => ({ value, label }));
export function reasonLabel(reason: null | string) {
  if (!reason) return '—';
  if (reason === 'VERIFICATION_EXPIRED') return '验证授权已过期';
  if (reason === 'DUAL_IDENTITY_CONFIRMED') return '双身份核验通过';
  if (reason === 'INCORRECT_MATCH') return '账号匹配有误';
  if (reason === 'USER_DISPUTE') return '用户对合并提出异议';
  return rejectionLabels[reason as MergeRejection] ?? reason;
}
export function formatMergeTime(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false });
}
