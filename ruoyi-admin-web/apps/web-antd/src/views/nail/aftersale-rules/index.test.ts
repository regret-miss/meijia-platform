import type { VueWrapper } from '@vue/test-utils';

import type { PageResult } from '#/api/common';
import type { NailAfterSaleRule } from '#/api/nail/aftersale-rule';

import { flushPromises, mount } from '@vue/test-utils';

import { Modal, Popconfirm, Table } from 'ant-design-vue';
import { describe, expect, it, vi } from 'vitest';

import AftersaleRules from './index.vue';

const { createMock, effectiveMock, listMock, removeMock } = vi.hoisted(() => ({
  createMock: vi.fn(),
  effectiveMock: vi.fn(),
  listMock: vi.fn(),
  removeMock: vi.fn(),
}));

vi.mock('#/api/nail/aftersale-rule', () => ({
  afterSaleRuleApi: {
    create: createMock,
    effective: effectiveMock,
    list: listMock,
    remove: removeMock,
  },
}));

function rule(id: number, rulesVersion: string): NailAfterSaleRule {
  return {
    applyWindowDays: 15,
    autoApproveAmountCent: 0,
    effectiveFrom: '2026-01-01 00:00:00',
    enabled: 1,
    evidenceRequired: 0,
    id,
    maxRefundRatioBp: 10_000,
    rulesVersion,
  };
}

function paged(
  rows: NailAfterSaleRule[],
  total: number,
): PageResult<NailAfterSaleRule> {
  return { rows, total };
}

function listParams(callIndex = 0) {
  return listMock.mock.calls[callIndex]?.[0] as {
    pageNum: number;
    pageSize: number;
  };
}

/** 同步到指定的第 N 页，方便断言"新增/删除后会回到第 1 页"。 */
async function gotoPage(wrapper: VueWrapper, page: number) {
  listMock.mockClear();
  await wrapper
    .findComponent(Table)
    .vm.$emit('change', { current: page, pageSize: 20 });
  await flushPromises();
  expect(listParams()).toEqual({ pageNum: page, pageSize: 20 });
  listMock.mockClear();
}

async function openCreateDialog(wrapper: VueWrapper) {
  const button = wrapper
    .findAll('button')
    .find((item) => item.text().replaceAll(' ', '') === '新增规则');
  await button?.trigger('click');
  await flushPromises();
  // antd Modal 默认挂到 body 上，表单控件不在 wrapper 的子树里。
  const version = document.querySelector<HTMLInputElement>('#rule-version');
  if (!version) throw new Error('新增规则弹窗没有渲染版本号输入框');
  version.value = 'V2-30D';
  version.dispatchEvent(new Event('input'));
  await flushPromises();
}

describe('aftersale rules page', () => {
  it('loads the first page with pageNum/pageSize and shows the reported total', async () => {
    listMock.mockResolvedValue(paged([rule(1, 'V1-15D')], 42));
    effectiveMock.mockResolvedValue(null);

    const wrapper = mount(AftersaleRules);
    await flushPromises();

    expect(listMock).toHaveBeenCalledTimes(1);
    expect(listParams()).toEqual({ pageNum: 1, pageSize: 20 });
    expect(wrapper.text()).toContain('V1-15D');
    expect(wrapper.text()).toContain('共 42 条');
  });

  it('requests the clicked page and renders its rows', async () => {
    listMock.mockResolvedValue(paged([rule(1, 'V1-15D')], 42));
    effectiveMock.mockResolvedValue(null);

    const wrapper = mount(AftersaleRules);
    await flushPromises();
    listMock.mockResolvedValue(paged([rule(2, 'V2-30D')], 42));
    listMock.mockClear();

    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 2, pageSize: 20 });
    await flushPromises();

    expect(listParams()).toEqual({ pageNum: 2, pageSize: 20 });
    expect(wrapper.text()).toContain('V2-30D');
    expect(wrapper.text()).toContain('共 42 条');
  });

  it('falls back to the last page when the current page is emptied', async () => {
    listMock.mockResolvedValue(paged([rule(1, 'V1-15D')], 42));
    effectiveMock.mockResolvedValue(null);

    const wrapper = mount(AftersaleRules);
    await flushPromises();
    // 第 3 页只剩 1 条，翻到第 3 页后数据被删到 2 条，应当回退到第 2 页。
    listMock.mockResolvedValueOnce(paged([], 21));
    listMock.mockResolvedValue(paged([rule(3, 'V3')], 21));
    listMock.mockClear();

    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 3, pageSize: 20 });
    await flushPromises();

    expect(listMock).toHaveBeenLastCalledWith({ pageNum: 2, pageSize: 20 });
    expect(wrapper.text()).toContain('V3');
  });

  it('returns to the first page after creating a rule', async () => {
    // total 60 才有第 3 页：翻不到目标页就测不出"回到第 1 页"。
    listMock.mockResolvedValue(paged([rule(1, 'V1-15D')], 60));
    effectiveMock.mockResolvedValue(null);
    createMock.mockResolvedValue(rule(2, 'V2-30D'));

    const wrapper = mount(AftersaleRules);
    await flushPromises();

    await gotoPage(wrapper, 3);
    await openCreateDialog(wrapper);
    await wrapper.findComponent(Modal).vm.$emit('ok');
    await flushPromises();

    expect(createMock).toHaveBeenCalledTimes(1);
    expect(listParams()).toEqual({ pageNum: 1, pageSize: 20 });
  });

  it('returns to the first page after deleting a rule', async () => {
    listMock.mockResolvedValue(paged([rule(1, 'V1-15D')], 60));
    effectiveMock.mockResolvedValue(null);
    removeMock.mockResolvedValue(undefined);

    const wrapper = mount(AftersaleRules);
    await flushPromises();

    await gotoPage(wrapper, 3);
    await wrapper.findComponent(Popconfirm).vm.$emit('confirm');
    await flushPromises();

    expect(removeMock).toHaveBeenCalledWith(1);
    expect(listParams()).toEqual({ pageNum: 1, pageSize: 20 });
  });
});
