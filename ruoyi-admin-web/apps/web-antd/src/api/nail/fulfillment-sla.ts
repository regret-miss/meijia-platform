import type { PageResult } from '#/api/common';

import { requestClient } from '#/api/request';

type Id = number | string;

/**
 * 租户级履约承诺（V065）：承诺发货天数从支付成功起算，支付成功时快照写入订单，
 * 之后不重算。没有生效承诺时订单的 promisedShipTime 保持为空，看板把它算作"无承诺"，
 * 不计入准时发货率分母。
 */
export interface NailFulfillmentSla {
  id: Id;
  tenantId?: string;
  /** 1..90 天 */
  promiseDays: number;
  enabled: number;
  effectiveFrom: string;
  remark?: string;
  createBy?: Id;
  updateBy?: Id;
  createTime?: string;
  updateTime?: string;
}

export interface FulfillmentSlaInput {
  promiseDays: number;
  enabled?: boolean;
  effectiveFrom?: string;
  remark?: string;
}

export interface FulfillmentSlaPageQuery {
  pageNum?: number;
  pageSize?: number;
}

const config = (requestId: string) => ({
  headers: { 'X-Request-Id': requestId },
});

export const fulfillmentSlaApi = {
  /** 承诺配置分页：后端返回 { rows, total }，默认按生效时间倒序。 */
  list: (params: FulfillmentSlaPageQuery = {}) =>
    requestClient.get<PageResult<NailFulfillmentSla>>('/nail/fulfillment-sla', {
      params,
    }),
  /** 当前生效承诺；返回 null 表示该租户不承诺发货时间。 */
  effective: async () => {
    const sla = await requestClient.get<NailFulfillmentSla>(
      '/nail/fulfillment-sla/effective',
    );
    // 后端 data 为空时，响应拦截器返回的是"去掉 code/data 后的剩余字段"（如 { msg }），
    // 所以判空必须看业务字段，不能只判断 null/undefined。
    return sla?.id ? sla : null;
  },
  create: (data: FulfillmentSlaInput, requestId: string) =>
    requestClient.postWithMsg<NailFulfillmentSla>(
      '/nail/fulfillment-sla',
      data,
      config(requestId),
    ),
  update: (id: Id, data: FulfillmentSlaInput, requestId: string) =>
    requestClient.putWithMsg<NailFulfillmentSla>(
      `/nail/fulfillment-sla/${id}`,
      data,
      config(requestId),
    ),
  remove: (id: Id) =>
    requestClient.deleteWithMsg<void>(`/nail/fulfillment-sla/${id}`),
};
