import type { PageResult } from '#/api/common';

import { requestClient } from '#/api/request';

type Id = number | string;

/**
 * 租户级售后规则（V065）。rulesVersion 会冻结到每个售后单上，因此创建后不可修改；
 * applyWindowDays（申请窗口）与 maxRefundRatioBp（期望金额比例上限）在消费者申请时校验，
 * evidenceRequired（是否要求举证）与 autoApproveAmountCent（自动通过阈值，单位分）机制已生效、
 * 默认关闭：前者决定申请时是否必须举证，后者只决定申请落库后审核状态是否直接推进为"通过"，
 * 退款仍走既有退款 Saga，不等于自动出款。
 */
export interface NailAfterSaleRule {
  id: Id;
  tenantId?: string;
  rulesVersion: string;
  /** 支付成功后 N 天内可申请；0 = 不限制。 */
  applyWindowDays: number;
  evidenceRequired: number;
  /** 万分比，10000 = 100%。 */
  maxRefundRatioBp: number;
  autoApproveAmountCent: number;
  enabled: number;
  effectiveFrom: string;
  remark?: string;
  createBy?: Id;
  updateBy?: Id;
  createTime?: string;
  updateTime?: string;
}

export interface AfterSaleRuleInput {
  /** 创建时必填，需匹配 [A-Za-z0-9_.-]{1,16} */
  rulesVersion?: string;
  applyWindowDays?: number;
  evidenceRequired?: boolean;
  maxRefundRatioBp?: number;
  autoApproveAmountCent?: number;
  enabled?: boolean;
  effectiveFrom?: string;
  remark?: string;
}

export interface AfterSaleRulePageQuery {
  pageNum?: number;
  pageSize?: number;
}

const config = (requestId: string) => ({
  headers: { 'X-Request-Id': requestId },
});

export const afterSaleRuleApi = {
  /** 规则列表分页：后端返回 { rows, total }，默认按创建时间倒序。 */
  list: (params: AfterSaleRulePageQuery = {}) =>
    requestClient.get<PageResult<NailAfterSaleRule>>('/nail/aftersale-rules', {
      params,
    }),
  /** 当前生效规则；返回 null 表示回退 V1（窗口与比例都不限制）。 */
  effective: async () => {
    const rule = await requestClient.get<NailAfterSaleRule>(
      '/nail/aftersale-rules/effective',
    );
    // 后端 data 为空时，响应拦截器返回的是"去掉 code/data 后的剩余字段"（如 { msg }），
    // 所以判空必须看业务字段，不能只判断 null/undefined。
    return rule?.id ? rule : null;
  },
  create: (data: AfterSaleRuleInput, requestId: string) =>
    requestClient.postWithMsg<NailAfterSaleRule>(
      '/nail/aftersale-rules',
      data,
      config(requestId),
    ),
  update: (id: Id, data: AfterSaleRuleInput, requestId: string) =>
    requestClient.putWithMsg<NailAfterSaleRule>(
      `/nail/aftersale-rules/${id}`,
      data,
      config(requestId),
    ),
  remove: (id: Id) =>
    requestClient.deleteWithMsg<void>(`/nail/aftersale-rules/${id}`),
};
