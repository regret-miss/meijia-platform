import type { CultureChannel, CulturePurpose, CultureSubject, RevocationReason } from '#/api/nail/culture';

export const channelLabels: Record<CultureChannel, string> = { H5: 'H5', WECHAT_MINI: '微信小程序', STORE: '门店' };
export const subjectLabels: Record<CultureSubject, string> = {
  ELEMENT: '文化元素', DESIGN: '设计版本', ORDER: '订单', TRAINING_TASK: '训练任务',
};
export const purposeLabels: Record<CulturePurpose, string> = { DISPLAY: '展示', SELL: '销售', AI_ADAPT: 'AI 改编', TRAIN: '训练' };
export const reasonLabels: Record<RevocationReason, string> = {
  RIGHTS_HOLDER_REQUEST: '权利人要求撤销', CONTRACT_TERMINATED: '合同终止', EVIDENCE_INVALID: '授权凭据无效',
};
export const channelOptions = Object.entries(channelLabels).map(([value, label]) => ({ value, label }));
export const subjectOptions = Object.entries(subjectLabels).map(([value, label]) => ({ value, label }));
export const reasonOptions = Object.entries(reasonLabels).map(([value, label]) => ({ value, label }));

export function formatCultureTime(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false });
}
