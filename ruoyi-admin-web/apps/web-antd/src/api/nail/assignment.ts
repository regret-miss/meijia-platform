import { requestClient } from '#/api/request';

type Id = number | string;

export interface NailOrderAssignment {
  id: Id;
  tenantId: string;
  orderId: Id;
  artisanId: Id;
  attempt: number;
  status: string;
  offerRequestId: string;
  offeredTime?: string;
  deadlineTime?: string;
  respondTime?: string;
  reason?: string;
  operatorId: Id;
  createTime: string;
  updateTime?: string;
}

const config = (requestId: string) => ({ headers: { 'X-Request-Id': requestId } });

export const assignmentAdminApi = {
  dispatch: (
    data: { orderId: Id; artisanId: Id },
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailOrderAssignment>(
      '/nail/assignments/dispatch',
      data,
      config(requestId),
    ),
  accept: (assignmentId: Id, requestId: string) =>
    requestClient.post<NailOrderAssignment>(
      `/nail/assignments/${assignmentId}/accept`,
      undefined,
      config(requestId),
    ),
  reject: (assignmentId: Id, reason: string, requestId: string) =>
    requestClient.post<NailOrderAssignment>(
      `/nail/assignments/${assignmentId}/reject`,
      { reason },
      config(requestId),
    ),
  pending: () =>
    requestClient.get<NailOrderAssignment[]>('/nail/assignments/pending'),
  byOrder: (orderId: Id) =>
    requestClient.get<NailOrderAssignment[]>(
      `/nail/assignments/order/${orderId}`,
    ),
};