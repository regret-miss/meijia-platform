import type { PageResult } from '#/api/common';
import type { NotificationTemplate } from '#/api/nail/notification-template';

import { flushPromises, mount } from '@vue/test-utils';

import { Select, Table } from 'ant-design-vue';
import { describe, expect, it, vi } from 'vitest';

import NotificationTemplates from './index.vue';

const { listMock } = vi.hoisted(() => ({ listMock: vi.fn() }));

vi.mock('#/api/nail/notification-template', () => ({
  notificationTemplateApi: {
    list: listMock,
  },
}));

interface ListParams {
  enabled?: boolean;
  pageNum?: number;
  pageSize?: number;
  templateCode?: string;
}

function template(id: number, templateCode: string): NotificationTemplate {
  return {
    bizType: 'ORDER',
    body: `订单 \${orderNo} 已支付`,
    enabled: 1,
    id,
    templateCode,
    title: '订单已支付',
    version: 1,
  };
}

function paged(
  rows: NotificationTemplate[],
  total: number,
): PageResult<NotificationTemplate> {
  return { rows, total };
}

function listParams(callIndex = 0) {
  return listMock.mock.calls[callIndex]?.[0] as ListParams;
}

describe('notification templates page', () => {
  it('loads the first page with pageNum/pageSize and shows the reported total', async () => {
    listMock.mockResolvedValue(paged([template(1, 'ORDER_PAID')], 12));

    const wrapper = mount(NotificationTemplates);
    await flushPromises();

    expect(listMock).toHaveBeenCalledTimes(1);
    expect(listParams()).toEqual({
      enabled: undefined,
      pageNum: 1,
      pageSize: 20,
      templateCode: undefined,
    });
    expect(listParams()).not.toHaveProperty('limit');
    expect(wrapper.text()).toContain('ORDER_PAID');
    expect(wrapper.text()).toContain('共 12 条');
  });

  it('resets to the first page when the filters are submitted', async () => {
    listMock.mockResolvedValue(paged([template(1, 'ORDER_PAID')], 12));

    const wrapper = mount(NotificationTemplates);
    await flushPromises();
    listMock.mockClear();

    await wrapper.find('input').setValue('ORDER_PAID');
    await wrapper
      .findAllComponents(Select)[0]
      ?.vm.$emit('update:value', 'DISABLED');
    await wrapper.findAll('button')[0]?.trigger('click');
    await flushPromises();

    expect(listParams()).toEqual({
      enabled: false,
      pageNum: 1,
      pageSize: 20,
      templateCode: 'ORDER_PAID',
    });
  });

  it('applies the enabled filter immediately and resets to the first page', async () => {
    listMock.mockResolvedValue(paged([template(1, 'ORDER_PAID')], 60));

    const wrapper = mount(NotificationTemplates);
    await flushPromises();
    listMock.mockClear();
    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 3, pageSize: 20 });
    await flushPromises();
    expect(listParams()).toEqual({
      enabled: undefined,
      pageNum: 3,
      pageSize: 20,
      templateCode: undefined,
    });

    listMock.mockClear();
    const enabledSelect = wrapper.findAllComponents(Select)[0];
    // antd Select 先更新 v-model 再抛 change，两个事件都发才与真实交互一致。
    enabledSelect?.vm.$emit('update:value', 'ENABLED');
    enabledSelect?.vm.$emit('change', 'ENABLED');
    await flushPromises();

    expect(listParams()).toEqual({
      enabled: true,
      pageNum: 1,
      pageSize: 20,
      templateCode: undefined,
    });
  });

  it('requests the clicked page and renders its rows', async () => {
    listMock.mockResolvedValue(paged([template(1, 'ORDER_PAID')], 40));

    const wrapper = mount(NotificationTemplates);
    await flushPromises();
    listMock.mockResolvedValue(paged([template(2, 'AFTERSALE_RESOLVED')], 40));
    listMock.mockClear();

    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 2, pageSize: 20 });
    await flushPromises();

    expect(listParams()).toEqual({ pageNum: 2, pageSize: 20 });
    expect(wrapper.text()).toContain('AFTERSALE_RESOLVED');
  });
});
