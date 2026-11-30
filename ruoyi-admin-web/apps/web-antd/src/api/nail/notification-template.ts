import type { PageResult } from '#/api/common';

import { requestClient } from '#/api/request';

type Id = number | string;

/** 写入站内通知的业务类型，与后端 ck_notif_template_biz 一致。 */
export type NotificationBizType = 'AFTERSALE' | 'DESIGN' | 'ORDER' | 'SYSTEM';

/**
 * 租户级通知文案（V065）。templateCode 与 outbox 事件类型同名（如 ORDER_PAID）；
 * 没有启用模板时派发回退到后端代码常量，所以这里"停用/删除"不会停止通知本身。
 */
export interface NotificationTemplate {
  id: Id;
  templateCode: string;
  bizType: NotificationBizType;
  /** 支持 ${key} 占位；未知占位符会原样保留。 */
  title: string;
  body: string;
  /** 内容修订号，每次修改 +1。 */
  version: number;
  enabled: number;
  remark?: string;
  createBy?: Id;
  updateBy?: Id;
  createTime?: string;
  updateTime?: string;
}

export interface CreateNotificationTemplateInput {
  /** 需匹配 [A-Z0-9_]{3,40}，创建后不可修改 */
  templateCode: string;
  bizType: NotificationBizType;
  title: string;
  body: string;
  enabled: boolean;
  remark?: string;
}

/** 事件类型是既有通知的追溯键，因此修改时不提交它。 */
export interface UpdateNotificationTemplateInput {
  bizType: NotificationBizType;
  title: string;
  body: string;
  enabled: boolean;
  remark?: string;
}

export interface NotificationTemplatePageQuery {
  enabled?: boolean;
  pageNum?: number;
  pageSize?: number;
  templateCode?: string;
}

const config = (requestId: string) => ({
  headers: { 'X-Request-Id': requestId },
});

export const notificationTemplateApi = {
  /** 模板分页列表：templateCode 按前缀/关键词过滤，enabled 省略表示不限状态。 */
  list: (params: NotificationTemplatePageQuery = {}) =>
    requestClient.get<PageResult<NotificationTemplate>>(
      '/nail/notification-templates',
      { params },
    ),
  create: (data: CreateNotificationTemplateInput, requestId: string) =>
    requestClient.postWithMsg<NotificationTemplate>(
      '/nail/notification-templates',
      data,
      config(requestId),
    ),
  update: (id: Id, data: UpdateNotificationTemplateInput, requestId: string) =>
    requestClient.putWithMsg<NotificationTemplate>(
      `/nail/notification-templates/${id}`,
      data,
      config(requestId),
    ),
  remove: (id: Id) =>
    requestClient.deleteWithMsg<void>(`/nail/notification-templates/${id}`),
};
