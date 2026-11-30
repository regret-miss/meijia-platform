import type { PageResult } from '#/api/common';
import type {
  NailNotification,
  NailNotificationDelivery,
} from '#/api/nail/notification';
import type { NailOutboxEvent } from '#/api/nail/outbox';

import { flushPromises, mount } from '@vue/test-utils';

import { InputNumber, Select, Table } from 'ant-design-vue';
import { describe, expect, it, vi } from 'vitest';

import OutboxEvents from './index.vue';

const { deliveriesMock, notificationsMock, outboxListMock } = vi.hoisted(() => ({
  deliveriesMock: vi.fn(),
  notificationsMock: vi.fn(),
  outboxListMock: vi.fn(),
}));

vi.mock('#/api/nail/notification', () => ({
  notificationAdminApi: {
    listDeliveries: deliveriesMock,
    listNotifications: notificationsMock,
  },
}));

vi.mock('#/api/nail/outbox', () => ({
  outboxAdminApi: {
    list: outboxListMock,
    summary: vi.fn(async () => []),
  },
}));

function notification(id: number): NailNotification {
  return {
    bizId: 1,
    bizType: 'ORDER',
    body: '订单已支付',
    consumerId: 9_000_000,
    id,
    readFlag: 0,
    templateCode: 'ORDER_PAID',
    tenantId: '1',
    title: '订单已支付',
  };
}

function delivery(
  id: number,
  notificationId: number,
): NailNotificationDelivery {
  return {
    channel: 'INAPP',
    id,
    notificationId,
    status: 'SENT',
    tenantId: '1',
  };
}

function outboxEvent(id: number): NailOutboxEvent {
  return {
    bizKey: '1',
    eventType: 'ORDER_PAID',
    id,
    status: 'DEAD',
    tenantId: '1',
  };
}

function notificationParams(callIndex = 0) {
  return notificationsMock.mock.calls[callIndex]?.[0] as Record<
    string,
    unknown
  >;
}

function deliveryParams(callIndex = 0) {
  return deliveriesMock.mock.calls[callIndex]?.[0] as Record<string, unknown>;
}

/** 事件列表的调用会跨用例累积，取最后一次才能反映当前断言的状态。 */
function outboxParams() {
  return outboxListMock.mock.calls.at(-1)?.[0] as Record<string, unknown>;
}

describe('outbox events page', () => {
  it('pages the notification and delivery audits', async () => {
    const notifications: PageResult<NailNotification> = {
      rows: [notification(123)],
      total: 31,
    };
    const deliveries: PageResult<NailNotificationDelivery> = {
      rows: [delivery(1, 123)],
      total: 9,
    };
    notificationsMock.mockResolvedValue(notifications);
    deliveriesMock.mockResolvedValue(deliveries);
    outboxListMock.mockResolvedValue({ rows: [], total: 0 });

    const wrapper = mount(OutboxEvents);
    await flushPromises();

    expect(notificationParams()).toEqual({ pageNum: 1, pageSize: 20 });
    expect(deliveryParams()).toEqual({ pageNum: 1, pageSize: 20 });
    expect(wrapper.text()).toContain('共 31 条');
    expect(wrapper.text()).toContain('共 9 条');

    deliveriesMock.mockClear();
    // 点通知 ID 直接跳查该通知的投递记录。
    const notificationLink = wrapper
      .findAll('button')
      .find((button) => button.text() === '123');
    await notificationLink?.trigger('click');
    await flushPromises();

    expect(deliveryParams()).toEqual({
      notificationId: '123',
      pageNum: 1,
      pageSize: 20,
    });
  });

  it('pages the outbox queue keeping the count cap as page size', async () => {
    outboxListMock.mockResolvedValue({ rows: [outboxEvent(7)], total: 240 });
    notificationsMock.mockResolvedValue({ rows: [], total: 0 });
    deliveriesMock.mockResolvedValue({ rows: [], total: 0 });

    const wrapper = mount(OutboxEvents);
    await flushPromises();

    // "条数上限"改造前的默认 100 现在就是 pageSize 的默认值。
    expect(outboxParams()).toEqual({ pageNum: 1, pageSize: 100, status: 'DEAD' });
    expect(wrapper.text()).toContain('共 240 条');

    outboxListMock.mockClear();
    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 2, pageSize: 100 });
    await flushPromises();

    expect(outboxParams()).toEqual({ pageNum: 2, pageSize: 100, status: 'DEAD' });
  });

  it('resets the outbox queue to the first page when the status filter changes', async () => {
    outboxListMock.mockResolvedValue({ rows: [], total: 450 });
    notificationsMock.mockResolvedValue({ rows: [], total: 0 });
    deliveriesMock.mockResolvedValue({ rows: [], total: 0 });

    const wrapper = mount(OutboxEvents);
    await flushPromises();
    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 3, pageSize: 100 });
    await flushPromises();
    expect(outboxParams()).toEqual({ pageNum: 3, pageSize: 100, status: 'DEAD' });

    outboxListMock.mockClear();
    const statusSelect = wrapper.findAllComponents(Select)[0];
    await statusSelect?.vm.$emit('update:value', 'FAILED');
    await statusSelect?.vm.$emit('change', 'FAILED');
    await flushPromises();

    expect(outboxParams()).toEqual({
      pageNum: 1,
      pageSize: 100,
      status: 'FAILED',
    });
  });

  it('maps the count cap input to page size and returns to the first page', async () => {
    outboxListMock.mockResolvedValue({ rows: [], total: 450 });
    notificationsMock.mockResolvedValue({ rows: [], total: 0 });
    deliveriesMock.mockResolvedValue({ rows: [], total: 0 });

    const wrapper = mount(OutboxEvents);
    await flushPromises();
    await wrapper
      .findComponent(Table)
      .vm.$emit('change', { current: 2, pageSize: 100 });
    await flushPromises();
    outboxListMock.mockClear();

    const limitInput = wrapper.findComponent(InputNumber);
    await limitInput.vm.$emit('update:value', 50);
    await limitInput.vm.$emit('change', 50);
    await flushPromises();

    expect(outboxParams()).toEqual({ pageNum: 1, pageSize: 50, status: 'DEAD' });
  });
});