import type {
  AdoptCreationResultInput,
  Appointment,
  ChannelMessage,
  Conversation,
  CreationResult,
  CreationTask,
  CreationTaskInput,
  CustomerPreference,
  CustomerPreferenceInput,
  DashboardOverview,
  DashboardTradeMetrics,
  HandoffTask,
  KnowledgeDocument,
  KnowledgeEntry,
  KnowledgeEntryInput,
  KnowledgeStateInput,
  NailContact,
  NailContactOperation,
  NailCustomer,
  NailId,
  NailPageQuery,
  NailProduct,
  NailProductInput,
  NailProductSku,
  NailProductSkuInput,
  NailService,
  NailServiceInput,
  NailServiceVariant,
  NailServiceVariantInput,
  NailStyleAsset,
  NailStyleAssetInput,
  ScheduleSlot,
  TouchTask,
  WaitlistItem,
} from './model';

import type { PageResult } from '#/api/common';

import { requestClient } from '#/api/request';

const requestConfig = (requestId: string) => ({
  headers: { 'X-Request-Id': requestId },
});

export const nailApi = {
  serviceList: (params: NailPageQuery) =>
    requestClient.get<PageResult<NailService>>('/nail/services', { params }),
  serviceGet: (id: number) =>
    requestClient.get<NailService>(`/nail/services/${id}`),
  serviceCreate: (data: NailServiceInput) =>
    requestClient.postWithMsg<NailService>('/nail/services', data),
  serviceUpdate: (id: number, data: NailServiceInput) =>
    requestClient.putWithMsg<NailService>(`/nail/services/${id}`, data),
  serviceDelete: (ids: number[]) =>
    requestClient.deleteWithMsg<void>(`/nail/services/${ids.join(',')}`),
  variantCreate: (serviceId: number, data: NailServiceVariantInput) =>
    requestClient.postWithMsg<NailServiceVariant>(
      `/nail/services/${serviceId}/variants`,
      data,
    ),
  variantUpdate: (
    serviceId: number,
    variantId: number,
    data: NailServiceVariantInput,
  ) =>
    requestClient.putWithMsg<NailServiceVariant>(
      `/nail/services/${serviceId}/variants/${variantId}`,
      data,
    ),
  variantDelete: (serviceId: number, variantId: number) =>
    requestClient.deleteWithMsg<void>(
      `/nail/services/${serviceId}/variants/${variantId}`,
    ),

  productList: (params: NailPageQuery) =>
    requestClient.get<PageResult<NailProduct>>('/nail/products', { params }),
  productGet: (id: number) =>
    requestClient.get<NailProduct>(`/nail/products/${id}`),
  productCreate: (data: NailProductInput) =>
    requestClient.postWithMsg<NailProduct>('/nail/products', data),
  productUpdate: (id: number, data: NailProductInput) =>
    requestClient.putWithMsg<NailProduct>(`/nail/products/${id}`, data),
  productUpdateStatus: (id: number, status: string) =>
    requestClient.putWithMsg<NailProduct>(`/nail/products/${id}/status`, {
      status,
    }),
  productDelete: (ids: number[]) =>
    requestClient.deleteWithMsg<void>(`/nail/products/${ids.join(',')}`),
  skuCreate: (productId: number, data: NailProductSkuInput) =>
    requestClient.postWithMsg<NailProductSku>(
      `/nail/products/${productId}/skus`,
      data,
    ),
  skuUpdate: (productId: number, skuId: number, data: NailProductSkuInput) =>
    requestClient.putWithMsg<NailProductSku>(
      `/nail/products/${productId}/skus/${skuId}`,
      data,
    ),
  skuDelete: (productId: number, skuId: number) =>
    requestClient.deleteWithMsg<void>(
      `/nail/products/${productId}/skus/${skuId}`,
    ),

  styleList: (params: NailPageQuery) =>
    requestClient.get<PageResult<NailStyleAsset>>('/nail/style-assets', {
      params,
    }),
  styleGet: (id: number) =>
    requestClient.get<NailStyleAsset>(`/nail/style-assets/${id}`),
  styleUpload: (file: File, data: NailStyleAssetInput, requestId: string) => {
    const formData = new FormData();
    formData.append('file', file);
    Object.entries(data).forEach(([key, value]) => {
      if (key === 'tags') {
        (value as string[]).forEach((tag) => formData.append('tags', tag));
      } else {
        formData.append(key, String(value));
      }
    });
    return requestClient.postWithMsg<NailStyleAsset>(
      '/nail/style-assets',
      formData,
      requestConfig(requestId),
    );
  },
  styleUpdate: (id: number, data: NailStyleAssetInput, requestId: string) =>
    requestClient.putWithMsg<NailStyleAsset>(
      `/nail/style-assets/${id}`,
      data,
      requestConfig(requestId),
    ),
  styleDelete: (id: number, requestId: string) =>
    requestClient.deleteWithMsg<void>(
      `/nail/style-assets/${id}`,
      requestConfig(requestId),
    ),

  customerList: (params: NailPageQuery) =>
    requestClient.get<PageResult<NailCustomer>>('/nail/customers', { params }),
  customerGet: (id: number) =>
    requestClient.get<NailCustomer>(`/nail/customers/${id}`),
  customerCreate: (
    data: { name: string; phoneMasked: string },
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailCustomer>(
      '/nail/customers/manual',
      data,
      requestConfig(requestId),
    ),
  customerPreferences: (customerId: number) =>
    requestClient.get<CustomerPreference[]>(
      `/nail/customers/${customerId}/preferences`,
    ),
  customerPreferenceCreate: (
    customerId: number,
    data: CustomerPreferenceInput,
    requestId: string,
  ) =>
    requestClient.postWithMsg<CustomerPreference>(
      `/nail/customers/${customerId}/preferences`,
      data,
      requestConfig(requestId),
    ),
  customerPreferenceRevoke: (
    customerId: number,
    preferenceId: number,
    reason: string,
    requestId: string,
  ) =>
    requestClient.postWithMsg<CustomerPreference>(
      `/nail/customers/${customerId}/preferences/${preferenceId}/revoke`,
      { reason },
      requestConfig(requestId),
    ),
  contactList: (params: NailPageQuery) =>
    requestClient.get<PageResult<NailContact>>('/nail/contacts', { params }),
  contactGet: (id: number) =>
    requestClient.get<NailContact>(`/nail/contacts/${id}`),
  contactOperations: (id: number) =>
    requestClient.get<NailContactOperation[]>(
      `/nail/contacts/${id}/operations`,
    ),
  contactChangeStatus: (
    id: number,
    data: { reason: string; status: string },
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailContact>(
      `/nail/contacts/${id}/status`,
      data,
      requestConfig(requestId),
    ),
  contactMerge: (
    id: number,
    data: { customerId: number; reason: string },
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailContact>(
      `/nail/contacts/${id}/merge`,
      data,
      requestConfig(requestId),
    ),
  contactUnbind: (id: number, reason: string, requestId: string) =>
    requestClient.postWithMsg<NailContact>(
      `/nail/contacts/${id}/unbind`,
      { reason },
      requestConfig(requestId),
    ),
  contactRollback: (
    contactId: number,
    operationId: number,
    reason: string,
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailContact>(
      `/nail/contacts/${contactId}/operations/${operationId}/rollback`,
      { reason },
      requestConfig(requestId),
    ),

  slotList: (params: NailPageQuery) =>
    requestClient.get<ScheduleSlot[]>('/nail/schedule-slots/available', {
      params,
    }),
  slotCreate: (
    data: {
      capacity: number;
      endTime: string;
      startTime: string;
      technicianId: NailId;
    },
    requestId: string,
  ) =>
    requestClient.postWithMsg<ScheduleSlot>(
      '/nail/schedule-slots',
      data,
      requestConfig(requestId),
    ),
  appointmentList: (params: NailPageQuery) =>
    requestClient.get<PageResult<Appointment>>('/nail/appointments', {
      params,
    }),
  appointmentGet: (id: number) =>
    requestClient.get<Appointment>(`/nail/appointments/${id}`),
  appointmentCreate: (
    data: {
      customerId: number;
      remark: string;
      serviceVariantId: number;
      slotId: number;
      technicianId: NailId;
    },
    requestId: string,
  ) =>
    requestClient.postWithMsg<Appointment>(
      '/nail/appointments',
      data,
      requestConfig(requestId),
    ),
  appointmentConfirm: (id: number, requestId: string) =>
    requestClient.postWithMsg<Appointment>(
      `/nail/appointments/${id}/confirm`,
      undefined,
      requestConfig(requestId),
    ),
  appointmentCancel: (id: number, reason: string, requestId: string) =>
    requestClient.postWithMsg<Appointment>(
      `/nail/appointments/${id}/cancel`,
      { reason },
      requestConfig(requestId),
    ),
  appointmentCheckin: (
    id: number,
    data: { amountCent: number; refillCycleDays?: number; remark: string },
    requestId: string,
  ) =>
    requestClient.postWithMsg<Appointment>(
      `/nail/appointments/${id}/checkin`,
      data,
      requestConfig(requestId),
    ),
  appointmentNoShow: (id: number, requestId: string) =>
    requestClient.postWithMsg<Appointment>(
      `/nail/appointments/${id}/no-show`,
      undefined,
      requestConfig(requestId),
    ),
  waitlistList: (params: NailPageQuery) =>
    requestClient.get<PageResult<WaitlistItem>>('/nail/waitlist', { params }),
  waitlistCreate: (
    data: {
      customerId: number;
      expireTime?: string;
      preferredEndTime: string;
      preferredStartTime: string;
      serviceVariantId: number;
    },
    requestId: string,
  ) =>
    requestClient.postWithMsg<WaitlistItem>(
      '/nail/waitlist',
      data,
      requestConfig(requestId),
    ),

  creationList: (params: NailPageQuery) =>
    requestClient.get<PageResult<CreationTask>>('/nail/creation/tasks', {
      params,
    }),
  creationGet: (id: NailId) =>
    requestClient.get<CreationTask>(`/nail/creation/tasks/${id}`),
  creationCreate: (data: CreationTaskInput, requestId: string) =>
    requestClient.postWithMsg<CreationTask>(
      '/nail/creation/tasks',
      data,
      requestConfig(requestId),
    ),
  creationReject: (id: NailId, reason: string, requestId: string) =>
    requestClient.postWithMsg<CreationResult>(
      `/nail/creation/results/${id}/reject`,
      { reason },
      requestConfig(requestId),
    ),
  creationAdopt: (
    id: NailId,
    data: AdoptCreationResultInput,
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailStyleAsset>(
      `/nail/creation/results/${id}/adopt`,
      data,
      requestConfig(requestId),
    ),

  touchList: (params: NailPageQuery) =>
    requestClient.get<PageResult<TouchTask>>('/nail/touch-tasks', { params }),
  touchRetry: (id: number, requestId: string) =>
    requestClient.postWithMsg<TouchTask>(
      `/nail/touch-tasks/${id}/retry`,
      undefined,
      requestConfig(requestId),
    ),
  touchCancel: (id: number, reason: string, requestId: string) =>
    requestClient.postWithMsg<TouchTask>(
      `/nail/touch-tasks/${id}/cancel`,
      { reason },
      requestConfig(requestId),
    ),

  conversationList: (params: NailPageQuery) =>
    requestClient.get<PageResult<Conversation>>('/nail/conversations', {
      params,
    }),
  conversationGet: (id: number) =>
    requestClient.get<Conversation>(`/nail/conversations/${id}`),
  conversationMessages: (id: number) =>
    requestClient.get<ChannelMessage[]>(`/nail/conversations/${id}/messages`),
  conversationReply: (
    id: number,
    content: string,
    requestId: string,
    inboundMessageId: number,
  ) =>
    requestClient.postWithMsg<ChannelMessage>(
      `/nail/conversations/${id}/reply`,
      { content, inboundMessageId },
      requestConfig(requestId),
    ),
  conversationResume: (id: number, reason: string, requestId: string) =>
    requestClient.postWithMsg<Conversation>(
      `/nail/conversations/${id}/resume-ai`,
      { reason },
      requestConfig(requestId),
    ),
  conversationClose: (id: number, reason: string, requestId: string) =>
    requestClient.postWithMsg<Conversation>(
      `/nail/conversations/${id}/close`,
      { reason },
      requestConfig(requestId),
    ),
  handoffList: (params: NailPageQuery) =>
    requestClient.get<PageResult<HandoffTask>>('/nail/handoff-tasks', {
      params,
    }),
  handoffAssign: (id: number, assigneeId: NailId) =>
    requestClient.postWithMsg<HandoffTask>(`/nail/handoff-tasks/${id}/assign`, {
      assigneeId,
    }),
  handoffResolve: (id: number, note: string) =>
    requestClient.postWithMsg<HandoffTask>(
      `/nail/handoff-tasks/${id}/resolve`,
      { note },
    ),

  knowledgeList: (params: NailPageQuery) =>
    requestClient.get<PageResult<KnowledgeEntry>>('/nail/knowledge-entries', {
      params,
    }),
  knowledgeGet: (id: number) =>
    requestClient.get<KnowledgeEntry>(`/nail/knowledge-entries/${id}`),
  knowledgeCreate: (data: KnowledgeEntryInput, requestId: string) =>
    requestClient.postWithMsg<KnowledgeEntry>(
      '/nail/knowledge-entries',
      data,
      requestConfig(requestId),
    ),
  knowledgeUpdate: (id: number, data: KnowledgeEntryInput, requestId: string) =>
    requestClient.putWithMsg<KnowledgeEntry>(
      `/nail/knowledge-entries/${id}`,
      data,
      requestConfig(requestId),
    ),
  knowledgeDelete: (id: number, reason: string, requestId: string) =>
    requestClient.deleteWithMsg<void>(`/nail/knowledge-entries/${id}`, {
      ...requestConfig(requestId),
      data: { reason },
    }),
  knowledgeSubmitReview: (
    id: number,
    data: KnowledgeStateInput,
    requestId: string,
  ) =>
    requestClient.postWithMsg<KnowledgeEntry>(
      `/nail/knowledge-entries/${id}/submit-review`,
      data,
      requestConfig(requestId),
    ),
  knowledgeApprove: (
    id: number,
    data: KnowledgeStateInput,
    requestId: string,
  ) =>
    requestClient.postWithMsg<KnowledgeEntry>(
      `/nail/knowledge-entries/${id}/approve`,
      data,
      requestConfig(requestId),
    ),
  knowledgeRevoke: (id: number, data: KnowledgeStateInput, requestId: string) =>
    requestClient.postWithMsg<KnowledgeEntry>(
      `/nail/knowledge-entries/${id}/revoke`,
      data,
      requestConfig(requestId),
    ),
  knowledgeReindex: (
    id: number,
    data: KnowledgeStateInput,
    requestId: string,
  ) =>
    requestClient.postWithMsg<KnowledgeEntry>(
      `/nail/knowledge-entries/${id}/reindex`,
      data,
      requestConfig(requestId),
    ),
  knowledgeDocumentList: (params: NailPageQuery) =>
    requestClient.get<PageResult<KnowledgeDocument>>(
      '/nail/knowledge-documents',
      { params },
    ),
  knowledgeDocumentUpload: (
    file: File,
    data: { entryType: string; tagsJson: string },
    requestId: string,
  ) => {
    const formData = new FormData();
    formData.append('file', file);
    formData.append('entryType', data.entryType);
    formData.append('tagsJson', data.tagsJson);
    return requestClient.postWithMsg<KnowledgeDocument>(
      '/nail/knowledge-documents',
      formData,
      requestConfig(requestId),
    );
  },
  knowledgeDocumentDelete: (id: number, reason: string, requestId: string) =>
    requestClient.deleteWithMsg<void>(`/nail/knowledge-documents/${id}`, {
      ...requestConfig(requestId),
      data: { reason },
    }),
  knowledgeDocumentSubmitReview: (
    id: number,
    data: KnowledgeStateInput,
    requestId: string,
  ) =>
    requestClient.postWithMsg<KnowledgeDocument>(
      `/nail/knowledge-documents/${id}/submit-review`,
      data,
      requestConfig(requestId),
    ),
  knowledgeDocumentApprove: (
    id: number,
    data: KnowledgeStateInput,
    requestId: string,
  ) =>
    requestClient.postWithMsg<KnowledgeDocument>(
      `/nail/knowledge-documents/${id}/approve`,
      data,
      requestConfig(requestId),
    ),
  knowledgeDocumentRevoke: (
    id: number,
    data: KnowledgeStateInput,
    requestId: string,
  ) =>
    requestClient.postWithMsg<KnowledgeDocument>(
      `/nail/knowledge-documents/${id}/revoke`,
      data,
      requestConfig(requestId),
    ),
  knowledgeDocumentReindex: (
    id: number,
    data: KnowledgeStateInput,
    requestId: string,
  ) =>
    requestClient.postWithMsg<KnowledgeDocument>(
      `/nail/knowledge-documents/${id}/reindex`,
      data,
      requestConfig(requestId),
    ),

  dashboard: (params: { endDate?: string; startDate?: string }) =>
    requestClient.get<DashboardOverview>('/nail/dashboard/overview', {
      params,
    }),
  /** 交易域指标：设计生成、转化、派单/制作时长、质检、退款与售后。 */
  dashboardTradeMetrics: (params: { endDate?: string; startDate?: string }) =>
    requestClient.get<DashboardTradeMetrics>('/nail/dashboard/trade-metrics', {
      params,
    }),
};

export type * from './model';
