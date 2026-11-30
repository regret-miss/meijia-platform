import { requestClient } from '#/api/request';

type Id = number | string;

/**
 * 门店预约草稿状态：
 * NEW → SERVICE_IDENTIFIED → SLOT_SELECTED → WAIT_CONFIRM → BOOKED；任一可变更状态下可 ABANDONED。
 */
export type AppointmentDraftStatus =
  | 'ABANDONED'
  | 'BOOKED'
  | 'NEW'
  | 'SERVICE_IDENTIFIED'
  | 'SLOT_SELECTED'
  | 'WAIT_CONFIRM';

/** 后端由接待对话逐步收集的预约草稿；确认后落为正式预约。 */
export interface AppointmentDraftVo {
  id: Id;
  conversationId: Id;
  customerId: Id | null;
  serviceVariantId: Id | null;
  technicianId: Id | null;
  slotId: Id | null;
  /** 证据缺失时后端返回空串 */
  serviceName: string;
  variantName: string;
  priceCent: number | null;
  appointmentStartTime: string | null;
  appointmentEndTime: string | null;
  remark: string | null;
  status: AppointmentDraftStatus;
  /** 乐观锁版本；PUT/abandon 必须回传 */
  version: number;
  /** 仅当 status=WAIT_CONFIRM 且哈希校验通过时返回，其余状态为 null */
  confirmationToken: string | null;
  expiresTime: string | null;
  appointmentId: Id | null;
  abandonReason: string;
  createTime: string;
  updateTime: string;
}

export interface UpdateAppointmentDraftInput {
  /** 草稿不存在时必须传 0；已存在时传当前 version */
  expectedVersion: number;
  customerId?: Id;
  serviceVariantId?: Id;
  technicianId?: Id;
  slotId?: Id;
  /** 最长 500 字 */
  remark?: string;
}

const config = (requestId: string) => ({
  headers: { 'X-Request-Id': requestId },
});

export const appointmentDraftApi = {
  /** 读取会话的预约草稿；草稿不存在时后端返回错误，调用方需按"暂无草稿"处理。 */
  get: (conversationId: Id) =>
    requestClient.get<AppointmentDraftVo>(
      `/nail/conversations/${conversationId}/appointment-draft`,
    ),
  update: (
    conversationId: Id,
    data: UpdateAppointmentDraftInput,
    requestId: string,
  ) =>
    requestClient.put<AppointmentDraftVo>(
      `/nail/conversations/${conversationId}/appointment-draft`,
      data,
      config(requestId),
    ),
  /** confirmationToken 由后端下发，恰好 64 字符；仅 WAIT_CONFIRM 状态可用。 */
  confirm: (conversationId: Id, confirmationToken: string, requestId: string) =>
    requestClient.post<AppointmentDraftVo>(
      `/nail/conversations/${conversationId}/appointment-draft/confirm`,
      { confirmationToken },
      config(requestId),
    ),
  /** expectedVersion 必须 ≥ 1；已 BOOKED 或已 ABANDONED 的草稿不可放弃。 */
  abandon: (
    conversationId: Id,
    data: { expectedVersion: number; reason: string },
    requestId: string,
  ) =>
    requestClient.post<AppointmentDraftVo>(
      `/nail/conversations/${conversationId}/appointment-draft/abandon`,
      data,
      config(requestId),
    ),
};