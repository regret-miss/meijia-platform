import type { PageResult } from '#/api/common';

import { requestClient } from '#/api/request';

type Id = number | string;

/** 站内通知（用户可见的送达事实）。 */
export interface NailNotification {
  id: Id;
  tenantId: string;
  consumerId: Id;
  templateCode: string;
  title: string;
  body: string;
  bizType: string;
  bizId: Id;
  readFlag: number;
  readTime?: string;
  createTime?: string;
}

/** 逐通道投递记录：失败原因与尝试次数用于定位"用户没收到"。 */
export interface NailNotificationDelivery {
  id: Id;
  tenantId: string;
  notificationId: Id;
  channel: string;
  status: string;
  attemptCount?: number;
  lastError?: string;
  sentTime?: string;
  createTime?: string;
  updateTime?: string;
}

export interface NotificationPageQuery {
  bizType?: string;
  consumerId?: Id;
  pageNum?: number;
  pageSize?: number;
}

export interface NotificationDeliveryPageQuery {
  channel?: string;
  notificationId?: Id;
  pageNum?: number;
  pageSize?: number;
  status?: string;
}

export const notificationAdminApi = {
  /** 站内通知审计：可按消费者、业务类型过滤。 */
  listNotifications: (params: NotificationPageQuery = {}) =>
    requestClient.get<PageResult<NailNotification>>('/nail/notifications', {
      params,
    }),
  /** 投递审计：可按渠道、状态、通知 ID 过滤。 */
  listDeliveries: (params: NotificationDeliveryPageQuery = {}) =>
    requestClient.get<PageResult<NailNotificationDelivery>>(
      '/nail/notifications/deliveries',
      { params },
    ),
};