import type { PageResult } from '#/api/common';
import type { NailAfterSale } from '#/api/nail/aftersale';

import { flushPromises, mount } from '@vue/test-utils';

import { Table } from 'ant-design-vue';
import { describe, expect, it, vi } from 'vitest';

import Aftersales from './index.vue';

const { listMock, staleMock } = vi.hoisted(() => ({
  listMock: vi.fn(),
  staleMock: vi.fn(),
}));

vi.mock('#/api/nail/aftersale', () => ({
  aftersaleAdminApi: {
    list: listMock,
    stale: staleMock,
  },
}));

function afterSale(id: number): NailAfterSale {
  return {
    applyRequestId: `apply-${id}`,
    consumerId: 9_000_000 + id,
    createTime: '2026-09-01 10:00:00',
    expectedAmount: 12_800,
    id,
    orderId: 8_000_000 + id,
    reason: '尺寸不合适',
    rulesVersion: 'V1',
    status: 'APPLIED',
    tenantId: '1',
    type: 'PART_REFUND',
  };
}

function paged(
  rows: NailAfterSale[],
  total: number,
): PageResult<NailAfterSale> {
  return { rows, total };
}

function listParams(callIndex = 0) {
  return listMock.mock.calls[callIndex]?.[0] as Record<string, unknown>;
}

function staleParams(callIndex = 0) {
  return staleMock.mock.calls[callIndex]?.[0] as Record<string, unknown>;
}

describe('aftersales page', () => {
  it('pages both the case list and the stale queue', async () => {
    listMock.mockResolvedValue(paged([afterSale(1)], 25));
    staleMock.mockResolvedValue(paged([afterSale(2)], 4));

    const wrapper = mount(Aftersales);
    await flushPromises();

    expect(listParams()).toEqual({
      pageNum: 1,
      pageSize: 20,
    });
    expect(staleParams()).toEqual({ hours: 48, pageNum: 1, pageSize: 20 });
    expect(wrapper.text()).toContain('共 25 条');
    expect(wrapper.text()).toContain('共 4 条');

    listMock.mockClear();
    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 2, pageSize: 20 });
    await flushPromises();

    expect(listParams()).toEqual({
      pageNum: 2,
      pageSize: 20,
    });
  });

  it('resets the stale queue to the first page when the threshold is submitted', async () => {
    listMock.mockResolvedValue(paged([], 0));
    staleMock.mockResolvedValue(paged([afterSale(3)], 60));

    const wrapper = mount(Aftersales);
    await flushPromises();
    staleMock.mockClear();
    await wrapper
      .findAllComponents(Table)[1]
      ?.vm.$emit('change', { current: 3, pageSize: 20 });
    await flushPromises();
    expect(staleParams()).toEqual({ hours: 48, pageNum: 3, pageSize: 20 });

    staleMock.mockClear();
    // antd Button 会在两个中文字之间插空格，比较前先去掉。
    const searchButton = wrapper
      .findAll('button')
      .find((button) => button.text().replaceAll(' ', '') === '查询');
    await searchButton?.trigger('click');
    await flushPromises();

    expect(staleParams()).toEqual({ hours: 48, pageNum: 1, pageSize: 20 });
  });
});
