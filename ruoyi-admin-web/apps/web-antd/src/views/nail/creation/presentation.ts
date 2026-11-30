import type { NailId } from '#/api/nail';

const taskLabels: Record<string, string> = {
  FAILED: '生成失败',
  PARTIAL_SUCCEEDED: '部分生成完成',
  PENDING: '等待生成',
  RUNNING: '正在生成',
  SUCCEEDED: '生成完成',
};
const reviewLabels: Record<string, string> = {
  ADOPTED: '已采纳',
  PENDING: '待采纳',
  REJECTED: '已拒绝',
};

export function creationTaskLabel(status: string): string {
  // 列表不返回结果明细，不能用空 results 推算实际生成数量。
  return taskLabels[status] ?? '状态待确认';
}

export function creationReviewLabel(status: string): string {
  return reviewLabels[status] ?? '审阅状态待确认';
}

export function experienceDesignId(id: NailId): string {
  // 拒绝已经丢失精度的数值，保持后端 Long 字符串原样传递。
  if (typeof id === 'number' && !Number.isSafeInteger(id)) return '';
  const value = String(id);
  return /^\d+$/.test(value) ? value : '';
}
