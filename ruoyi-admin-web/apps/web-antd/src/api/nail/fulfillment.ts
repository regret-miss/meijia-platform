import type { PageResult } from '#/api/common';

import { requestClient } from '#/api/request';

type Id = number | string;

export type InspectionResult = 'PASS' | 'FAIL' | 'NA';

export interface NailProductionTask {
  id: Id;
  tenantId: string;
  orderId: Id;
  assignmentId: Id;
  artisanId: Id;
  round: number;
  status: string;
  startedTime?: string;
  readyTime?: string;
  createTime: string;
  updateTime?: string;
}

export interface NailProductionProgress {
  id: Id;
  taskId: Id;
  node: string;
  images?: string;
  note?: string;
  operatorId: Id;
  createTime: string;
}

export interface NailQualityInspection {
  id: Id;
  orderId: Id;
  taskId: Id;
  round: number;
  templateVersion: string;
  result: string;
  inspectorId: Id;
  requestId: string;
  failReasons?: string;
  createTime: string;
}

export interface NailQualityItem {
  id: Id;
  inspectionId: Id;
  itemCode: string;
  result: string;
  note?: string;
}

export interface InspectionItem {
  itemCode: string;
  result: InspectionResult;
  note?: string;
}

export interface InspectionView {
  inspection: NailQualityInspection;
  items: NailQualityItem[];
}

export interface TaskView {
  task: NailProductionTask;
  progress: NailProductionProgress[];
  inspections: InspectionView[];
}

export interface NailShipment {
  id: Id;
  orderId: Id;
  carrierCode: string;
  trackingNo: string;
  status: string;
  shipRequestId: string;
  shippedTime?: string;
  deliveredTime?: string;
  autoConfirmDeadline?: string;
  operatorId: Id;
  createTime: string;
  updateTime?: string;
}

export interface NailLogisticsEvent {
  id: Id;
  shipmentId: Id;
  eventTime: string;
  status: string;
  description?: string;
  eventHash: string;
  createTime: string;
}

export interface ProductionTaskPageQuery {
  pageNum?: number;
  pageSize?: number;
  status?: string;
}

const config = (requestId: string) => ({ headers: { 'X-Request-Id': requestId } });

export const fulfillmentAdminApi = {
  start: (assignmentId: Id, requestId: string) =>
    requestClient.postWithMsg<NailProductionTask>(
      `/nail/fulfillment/assignments/${assignmentId}/start`,
      undefined,
      config(requestId),
    ),
  submitInspection: (taskId: Id, requestId: string) =>
    requestClient.post<NailProductionTask>(
      `/nail/fulfillment/tasks/${taskId}/submit-inspection`,
      undefined,
      config(requestId),
    ),
  inspect: (taskId: Id, items: InspectionItem[], requestId: string) =>
    requestClient.post<InspectionView>(
      `/nail/fulfillment/tasks/${taskId}/inspections`,
      { items },
      config(requestId),
    ),
  ship: (
    orderId: Id,
    data: { carrierCode: string; trackingNo: string },
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailShipment>(
      `/nail/fulfillment/orders/${orderId}/ship`,
      data,
      config(requestId),
    ),
  logisticsEvent: (
    data: {
      carrierCode: string;
      trackingNo: string;
      eventTime: string;
      status: string;
      description?: string;
      eventHash: string;
    },
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailShipment>(
      '/nail/fulfillment/logistics/events',
      data,
      config(requestId),
    ),
  confirmReceive: (orderId: Id, requestId: string) =>
    requestClient.post<NailShipment>(
      `/nail/fulfillment/orders/${orderId}/confirm-receive`,
      undefined,
      config(requestId),
    ),
  shipmentEvents: (shipmentId: Id) =>
    requestClient.get<NailLogisticsEvent[]>(
      `/nail/fulfillment/shipments/${shipmentId}/events`,
    ),
  task: (taskId: Id) =>
    requestClient.get<TaskView>(`/nail/fulfillment/tasks/${taskId}`),
  /** 生产任务队列：履约工作台按状态筛选任务，避免只能按 ID 盲操作。 */
  taskList: (params: ProductionTaskPageQuery = {}) =>
    requestClient.get<PageResult<NailProductionTask>>(
      '/nail/fulfillment/tasks',
      { params },
    ),
};