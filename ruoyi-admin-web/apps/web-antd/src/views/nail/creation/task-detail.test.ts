import type { CreationTask } from '#/api/nail';

import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils';

import { beforeEach, describe, expect, it, vi } from 'vitest';

import CreationPage from './index.vue';
import TaskDetail from './task-detail.vue';

const api = vi.hoisted(() => ({
  creationAdopt: vi.fn(),
  creationGet: vi.fn(),
  creationList: vi.fn(),
}));
vi.mock('#/api/nail', () => ({ nailApi: api }));
vi.mock('@vben/common-ui', () => ({
  Page: { template: '<div><slot /></div>' },
}));
vi.mock('./composer.vue', () => ({
  default: { template: '<div>创作台</div>' },
}));
vi.mock('ant-design-vue', () => {
  const container = { template: '<div><slot /></div>' };
  return {
    Button: { template: '<button><slot /></button>' },
    Checkbox: {
      props: ['checked'],
      emits: ['update:checked'],
      template:
        '<label><input type="checkbox" :checked="checked" @change="$emit(\'update:checked\', $event.target.checked)" /><slot /></label>',
    },
    Descriptions: container,
    DescriptionsItem: container,
    Empty: container,
    Image: { template: '<img />' },
    ImagePreviewGroup: container,
    Input: {
      props: ['value'],
      emits: ['update:value'],
      template:
        '<input :value="value" @input="$emit(\'update:value\', $event.target.value)" />',
    },
    Modal: {
      props: ['open'],
      emits: ['ok'],
      template:
        '<div v-if="open" role="dialog"><slot /><button @click="$emit(\'ok\')">确认采纳</button></div>',
    },
    Select: {
      props: ['value', 'options'],
      emits: ['update:value'],
      template:
        '<select :value="value" @change="$emit(\'update:value\', $event.target.value)"><option v-for="o in options" :key="o.value" :value="o.value">{{ o.label }}</option></select>',
    },
    Skeleton: container,
    Space: container,
    Textarea: {
      props: ['value'],
      emits: ['update:value'],
      template:
        '<textarea :value="value" @input="$emit(\'update:value\', $event.target.value)" />',
    },
    Tooltip: container,
    message: { success: vi.fn(), warning: vi.fn() },
  };
});

const taskId = '2108415576123686914';
const resultId = '2108415671409885185';

function task(reviewStatus = 'PENDING'): CreationTask {
  return {
    aspectRatio: '1:1',
    colorPalette: '深青绿',
    createTime: '2026-10-09 12:33:40',
    creativeMode: 'SINGLE_NAIL',
    designStyle: '',
    errorCode: '',
    errorMessage: '',
    finish: 'GLOSS',
    id: taskId,
    layoutStyle: '',
    nailShape: 'SQUARE_SHORT',
    operatorId: '1',
    outputCount: 1,
    prompt: '湘绣青绿单甲',
    referenceStrategy: '',
    requestId: 'fixture',
    resolution: '2K',
    results: [
      {
        adoptedStyleAssetId:
          reviewStatus === 'ADOPTED' ? '2108418238214881282' : undefined,
        createTime: '2026-10-09 12:33:40',
        fileSize: 134_248,
        height: 2048,
        id: resultId,
        mimeType: 'image/jpeg',
        previewUrl: '/source.jpg',
        reviewNote: '',
        reviewStatus,
        sort: 1,
        width: 2048,
      },
    ],
    retryCount: 0,
    status: 'SUCCEEDED',
    taskType: 'TEXT_TO_IMAGE',
    title: '湘绣青绿单甲',
    trendPreset: 'CUSTOM',
    updateTime: '2026-10-09 12:33:40',
  };
}

async function detail(reviewStatus?: string) {
  api.creationGet.mockResolvedValue(task(reviewStatus));
  const wrapper = mount(TaskDetail, {
    global: {
      directives: { access: () => {} },
      stubs: { RouterLink: RouterLinkStub },
    },
    props: { taskId },
  });
  await flushPromises();
  return wrapper;
}

describe('创作详情的人工采纳与编号传递', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('读取真实 Long 字符串并展示待采纳，打开表单不写入业务', async () => {
    const wrapper = await detail();
    try {
      expect(api.creationGet).toHaveBeenCalledWith(taskId);
      expect(wrapper.text()).toContain('待采纳');
      expect(wrapper.text()).not.toContain('等待生成');
      await wrapper.get('.result-actions button').trigger('click');
      expect(wrapper.get('[role="dialog"]').text()).toContain('资产状态');
      expect(api.creationAdopt).not.toHaveBeenCalled();
    } finally {
      wrapper.unmount();
    }
  });

  it('仅确认后将停用、版权待确认与 AI 参考开关传给正式采纳方法', async () => {
    const wrapper = await detail();
    try {
      await wrapper.get('.result-actions button').trigger('click');
      const selects = wrapper.findAll<HTMLSelectElement>(
        '[role="dialog"] select',
      );
      const copyright = selects[0];
      const status = selects[1];
      if (!copyright || !status) throw new Error('缺少采纳选项');
      expect(status.element.value).toBe('ACTIVE');
      expect(copyright.element.value).toBe('ORIGINAL');
      await copyright.setValue('UNKNOWN');
      await status.setValue('INACTIVE');
      await wrapper
        .get('[role="dialog"] input[type="checkbox"]')
        .setValue(false);
      expect(api.creationAdopt).not.toHaveBeenCalled();
      api.creationGet.mockResolvedValue(task('ADOPTED'));
      const confirm = wrapper
        .findAll('[role="dialog"] button')
        .find((button) => button.text() === '确认采纳');
      if (!confirm) throw new Error('缺少人工确认按钮');
      await confirm.trigger('click');
      await flushPromises();
      expect(api.creationAdopt).toHaveBeenCalledTimes(1);
      expect(api.creationAdopt).toHaveBeenCalledWith(
        resultId,
        expect.objectContaining({
          aiUsable: false,
          copyrightStatus: 'UNKNOWN',
          status: 'INACTIVE',
        }),
        expect.any(String),
      );
      expect(wrapper.text()).toContain('已采纳');
    } finally {
      wrapper.unmount();
    }
  });

  it('已采纳结果的 3D 入口使用完整结果 ID', async () => {
    const wrapper = await detail('ADOPTED');
    try {
      expect(wrapper.getComponent(RouterLinkStub).props('to')).toEqual({
        path: '/nail/experience-3d',
        query: { designId: resultId },
      });
      expect(api.creationAdopt).not.toHaveBeenCalled();
    } finally {
      wrapper.unmount();
    }
  });

  it('连续切换档案时详情能显示，不因多根节点卡住过渡', async () => {
    vi.useFakeTimers();
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
    const first = task('ADOPTED');
    const second = { ...task(), id: '810000000000000281', title: '第二个档案' };
    api.creationList.mockResolvedValue({ rows: [first, second], total: 2 });
    api.creationGet.mockImplementation((id) =>
      Promise.resolve(id === first.id ? first : second),
    );
    const wrapper = mount(CreationPage, {
      global: {
        directives: { access: () => {} },
        stubs: { RouterLink: RouterLinkStub, transition: false },
      },
    });
    try {
      await flushPromises();
      const cards = wrapper.findAll('.rail-task');
      const firstCard = cards[0];
      const secondCard = cards[1];
      if (!firstCard || !secondCard) throw new Error('缺少档案列表');
      await firstCard.trigger('click');
      await vi.advanceTimersByTimeAsync(100);
      await flushPromises();
      expect(wrapper.get('.detail-stage').text()).toContain(first.title);
      await secondCard.trigger('click');
      await vi.advanceTimersByTimeAsync(100);
      await flushPromises();
      expect(wrapper.get('.detail-stage').text()).toContain(second.title);
      expect(warn.mock.calls.flat().join(' ')).not.toContain(
        'non-element root node',
      );
    } finally {
      wrapper.unmount();
      warn.mockRestore();
      vi.useRealTimers();
    }
  });
});
