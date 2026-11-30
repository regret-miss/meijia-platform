import type { VueWrapper } from '@vue/test-utils';

import type { PageResult } from '#/api/common';
import type { NailFulfillmentSla } from '#/api/nail/fulfillment-sla';

import { flushPromises, mount } from '@vue/test-utils';

import { Modal, Popconfirm, Table } from 'ant-design-vue';
import { describe, expect, it, vi } from 'vitest';

import FulfillmentSla from './index.vue';

const { createMock, effectiveMock, listMock, overrideMock, removeMock } =
  vi.hoisted(() => ({
    createMock: vi.fn(),
    effectiveMock: vi.fn(),
    listMock: vi.fn(),
    overrideMock: vi.fn(),
    removeMock: vi.fn(),
  }));

vi.mock('#/api/nail/fulfillment-sla', () => ({
  fulfillmentSlaApi: {
    create: createMock,
    effective: effectiveMock,
    list: listMock,
    remove: removeMock,
  },
}));

vi.mock('#/api/nail/order', () => ({
  orderAdminApi: {
    overridePromisedShipTime: overrideMock,
  },
}));

function sla(id: number, promiseDays: number): NailFulfillmentSla {
  return {
    effectiveFrom: '2026-01-01 00:00:00',
    enabled: 1,
    id,
    promiseDays,
  };
}

function paged(
  rows: NailFulfillmentSla[],
  total: number,
): PageResult<NailFulfillmentSla> {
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
    .find((item) => item.text().replaceAll(' ', '') === '新增承诺');
  await button?.trigger('click');
  await flushPromises();
}

describe('fulfillment sla page', () => {
  it('loads the first page with pageNum/pageSize and shows the reported total', async () => {
    listMock.mockResolvedValue(paged([sla(1, 7)], 3));
    effectiveMock.mockResolvedValue(sla(1, 7));

    const wrapper = mount(FulfillmentSla);
    await flushPromises();

    expect(listMock).toHaveBeenCalledTimes(1);
    expect(listParams()).toEqual({ pageNum: 1, pageSize: 20 });
    expect(wrapper.text()).toContain('7 天');
    expect(wrapper.text()).toContain('共 3 条');
    expect(wrapper.text()).toContain('当前生效：付款后 7 天内发货');
  });

  it('requests the clicked page and renders its rows', async () => {
    listMock.mockResolvedValue(paged([sla(1, 7)], 40));
    effectiveMock.mockResolvedValue(null);

    const wrapper = mount(FulfillmentSla);
    await flushPromises();
    listMock.mockResolvedValue(paged([sla(2, 30)], 40));
    listMock.mockClear();

    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 2, pageSize: 20 });
    await flushPromises();

    expect(listParams()).toEqual({ pageNum: 2, pageSize: 20 });
    expect(wrapper.text()).toContain('30 天');
  });

  it('returns to the first page after creating a promise', async () => {
    // total 60 才有第 3 页：翻不到目标页就测不出"回到第 1 页"。
    listMock.mockResolvedValue(paged([sla(1, 7)], 60));
    effectiveMock.mockResolvedValue(null);
    createMock.mockResolvedValue(sla(2, 30));

    const wrapper = mount(FulfillmentSla);
    await flushPromises();

    await gotoPage(wrapper, 3);
    await openCreateDialog(wrapper);
    await wrapper.findAllComponents(Modal)[0]?.vm.$emit('ok');
    await flushPromises();

    expect(createMock).toHaveBeenCalledTimes(1);
    expect(listParams()).toEqual({ pageNum: 1, pageSize: 20 });
  });

  it('returns to the first page after deleting a promise', async () => {
    listMock.mockResolvedValue(paged([sla(1, 7)], 60));
    effectiveMock.mockResolvedValue(null);
    removeMock.mockResolvedValue(undefined);

    const wrapper = mount(FulfillmentSla);
    await flushPromises();

    await gotoPage(wrapper, 3);
    await wrapper.findComponent(Popconfirm).vm.$emit('confirm');
    await flushPromises();

    expect(removeMock).toHaveBeenCalledWith(1);
    expect(listParams()).toEqual({ pageNum: 1, pageSize: 20 });
  });
});
