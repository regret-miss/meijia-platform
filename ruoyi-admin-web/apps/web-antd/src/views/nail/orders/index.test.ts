import type { PageResult } from '#/api/common';
import type { NailOrder, NailOrderQuery } from '#/api/nail/order';

import { flushPromises, mount } from '@vue/test-utils';

import { Select, Table } from 'ant-design-vue';
import { describe, expect, it, vi } from 'vitest';

import Orders from './index.vue';

const { listMock } = vi.hoisted(() => ({ listMock: vi.fn() }));

vi.mock('#/api/nail/order', () => ({
  orderAdminApi: {
    list: listMock,
  },
}));

function order(id: number): NailOrder {
  return {
    addressSnapshot: '{}',
    afterSaleStatus: 'NONE',
    cancelReason: '',
    consumerId: 9_000_000,
    createRequestId: `req-${id}`,
    createTime: '2026-09-01 10:00:00',
    currency: 'CNY',
    designSnapshot: '{}',
    designVersionId: 1,
    feeAmount: 0,
    fulfillmentStatus: 'UNASSIGNED',
    handProfileVersionId: 1,
    id,
    itemAmount: 10_000,
    orderNo: `NO${id}`,
    orderStatus: 'PENDING_PAYMENT',
    paymentStatus: 'UNPAID',
    priceSnapshot: '{}',
    quoteId: 1,
    shortNo: String(id),
    shippingAmount: 0,
    sizeSnapshot: '{}',
    tenantId: '1',
    totalAmount: 10_000,
    version: 0,
  };
}

function paged(rows: NailOrder[], total: number): PageResult<NailOrder> {
  return { rows, total };
}

function lastParams() {
  return listMock.mock.calls.at(-1)?.[0] as NailOrderQuery;
}

describe('order page', () => {
  it('loads the first page with all statuses by default', async () => {
    listMock.mockResolvedValue(paged([order(1)], 25));

    const wrapper = mount(Orders);
    await flushPromises();

    expect(lastParams()).toEqual({
      overdueUnshipped: false,
      pageNum: 1,
      pageSize: 20,
    });
    expect(lastParams()).not.toHaveProperty('limit');
    expect(wrapper.text()).toContain('共 25 条');
  });

  it('pages to the requested page without losing the filters', async () => {
    listMock.mockResolvedValue(paged([order(1)], 25));

    const wrapper = mount(Orders);
    await flushPromises();
    listMock.mockClear();

    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 2, pageSize: 20 });
    await flushPromises();

    expect(lastParams()).toEqual({
      overdueUnshipped: false,
      pageNum: 2,
      pageSize: 20,
    });
  });

  it('sends overdueUnshipped when the overdue filter is selected', async () => {
    listMock.mockResolvedValue(paged([], 0));

    const wrapper = mount(Orders);
    await flushPromises();
    listMock.mockClear();

    const timelinessSelect = wrapper.findAllComponents(Select)[1];
    expect(timelinessSelect).toBeDefined();
    await timelinessSelect?.vm.$emit('update:value', 'OVERDUE');
    await timelinessSelect?.vm.$emit('change', 'OVERDUE');
    await flushPromises();

    expect(lastParams()).toEqual({
      overdueUnshipped: true,
      pageNum: 1,
      pageSize: 20,
    });
  });

  it('combines the overdue filter with an explicit status and resets to page one', async () => {
    listMock.mockResolvedValue(paged([], 0));

    const wrapper = mount(Orders);
    await flushPromises();
    // 先翻到第 2 页，确认筛选变化会把页码重置回第 1 页。
    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 2, pageSize: 20 });
    await flushPromises();
    listMock.mockClear();

    const [statusSelect, timelinessSelect] = wrapper.findAllComponents(Select);
    await statusSelect?.vm.$emit('update:value', 'CONFIRMED');
    await timelinessSelect?.vm.$emit('update:value', 'OVERDUE');
    await timelinessSelect?.vm.$emit('change', 'OVERDUE');
    await flushPromises();

    expect(lastParams()).toEqual({
      overdueUnshipped: true,
      pageNum: 1,
      pageSize: 20,
      status: 'CONFIRMED',
    });
  });
});