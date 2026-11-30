import type { PageResult } from '#/api/common';

import { requestClient } from '#/api/request';

export interface NailOutboxEvent {
  id: number;
  tenantId: string;
  eventType: string;
  bizKey: string;
  payload?: string;
  status: string;
  attemptCount?: number;
  maxAttempts?: number;
  nextAttemptTime?: string;
  dispatchedTime?: string;
  lastError?: string;
  createTime?: string;
  updateTime?: string;
}

export interface NailOutboxStatusCount {
  status: string;
  eventCount: number;
}

export interface NailOutboxEventQuery {
  pageNum?: number;
  pageSize?: number;
  status?: string;
}

export const outboxAdminApi = {
  list: (query: NailOutboxEventQuery = {}) =>
    requestClient.get<PageResult<NailOutboxEvent>>('/nail/outbox-events', {
      params: query,
    }),
  summary: () =>
    requestClient.get<NailOutboxStatusCount[]>('/nail/outbox-events/summary'),
  retry: (eventId: number | string) =>
    requestClient.post<void>(`/nail/outbox-events/${eventId}/retry`),
};
