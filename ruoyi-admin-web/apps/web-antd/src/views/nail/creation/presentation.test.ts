import { describe, expect, it } from 'vitest';

import {
  creationReviewLabel,
  creationTaskLabel,
  experienceDesignId,
} from './presentation';

describe('创作任务与人工审阅呈现', () => {
  it('相同 PENDING 标识按各自业务阶段显示', () => {
    expect(creationTaskLabel('PENDING')).toBe('等待生成');
    expect(creationReviewLabel('PENDING')).toBe('待采纳');
    expect(creationReviewLabel('ADOPTED')).toBe('已采纳');
    expect(creationReviewLabel('REJECTED')).toBe('已拒绝');
  });

  it('列表缺少结果明细时不虚构已生成数量', () => {
    expect(creationTaskLabel('SUCCEEDED')).toBe('生成完成');
    expect(creationTaskLabel('PARTIAL_SUCCEEDED')).toBe('部分生成完成');
    expect(creationTaskLabel('FAILED')).toBe('生成失败');
    expect(creationTaskLabel('RUNNING')).toBe('正在生成');
  });

  it('未知状态不误报生成完成或已采纳', () => {
    expect(creationTaskLabel('UNKNOWN')).toBe('状态待确认');
    expect(creationReviewLabel('UNKNOWN')).toBe('审阅状态待确认');
  });
});

describe('创作结果的 3D 设计编号', () => {
  it('保持真实 Long 字符串和兼容安全整数', () => {
    expect(experienceDesignId('2108415671409885185')).toBe(
      '2108415671409885185',
    );
    expect(experienceDesignId(42)).toBe('42');
  });

  it('拒绝被取整的 Long 数值及异常编号', () => {
    for (const id of [
      Number('2108415671409885185'),
      Number.NaN,
      1.5,
      -1,
      '',
      'x',
    ])
      expect(experienceDesignId(id)).toBe('');
  });
});
