import type { VueWrapper } from '@vue/test-utils';

import type { DashboardOverview, DashboardRate } from '#/api/nail';

import { flushPromises, mount } from '@vue/test-utils';

import { describe, expect, it, vi } from 'vitest';

import Dashboard from './index.vue';

const { dashboardMock, tradeMock } = vi.hoisted(() => ({
  dashboardMock: vi.fn(),
  tradeMock: vi.fn(),
}));

vi.mock('#/api/nail', () => ({
  nailApi: {
    dashboard: dashboardMock,
    dashboardTradeMetrics: tradeMock,
  },
}));

function rate(numerator: number): DashboardRate {
  return { denominator: 10, numerator, rate: numerator / 10 };
}

function overview(overdueUnshippedCount: number): DashboardOverview {
  return {
    aiResponseWithin30Seconds: rate(0),
    appointments: {
      appointmentCount: 0,
      cancelledCount: 0,
      checkedInCount: 0,
      noShowCount: 0,
      pendingOrBookedCount: 0,
    },
    averageResponseSeconds: 0,
    consultationCount: 0,
    consultationToAppointment: rate(0),
    creationAdoption: rate(0),
    customerRetention: rate(0),
    endDate: '2026-09-17',
    generatedAt: '2026-09-17T10:00:00',
    respondedConversationCount: 0,
    spending: {
      amountCent: 0,
      averageCustomerSpendCent: 0,
      customerCount: 0,
      transactionCount: 0,
    },
    startDate: '2026-09-01',
    timeZone: 'Asia/Shanghai',
    todo: {
      failedCreationTaskCount: 0,
      failedKnowledgeIndexCount: 0,
      failedTouchTaskCount: 0,
      openHandoffCount: 0,
      overdueUnshippedCount,
      receptionBacklogCount: 0,
    },
  };
}

function todoRow(wrapper: VueWrapper, label: string) {
  return wrapper
    .findAll('.todo-list > div')
    .find((row) => row.text().includes(label));
}

describe('nail dashboard page', () => {
  it('renders the overdue unshipped count in the todo block', async () => {
    dashboardMock.mockResolvedValue(overview(7));
    // 交易指标单独请求：它失败不应该把待办块一起清空。
    tradeMock.mockRejectedValue(new Error('offline'));

    const wrapper = mount(Dashboard);
    await flushPromises();

    expect(dashboardMock).toHaveBeenCalledTimes(1);
    expect(wrapper.text()).toContain('逾期未发货');
    expect(todoRow(wrapper, '逾期未发货')?.text()).toMatch(/逾期未发货\s*7$/);
    expect(wrapper.text()).toContain('交易指标暂时无法加载，请稍后重试。');
  });

  it('renders zero when the backend reports no overdue order', async () => {
    dashboardMock.mockResolvedValue(overview(0));
    tradeMock.mockResolvedValue(undefined);

    const wrapper = mount(Dashboard);
    await flushPromises();

    expect(todoRow(wrapper, '逾期未发货')?.text()).toMatch(/逾期未发货\s*0$/);
  });
});
