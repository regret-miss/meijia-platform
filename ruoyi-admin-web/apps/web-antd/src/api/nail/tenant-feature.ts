import { requestClient } from '#/api/request';

type Id = number | string;

/**
 * 租户级功能开关（V067）。读口径：无行、停用、或当前时间不在生效窗口内都算未开通；
 * 管理端只能维护白名单里的功能键，租户取自会话（接口不接受 tenantId）。
 */
export interface NailTenantFeature {
  /** 白名单里尚未落库的键没有 id，是 id 为空的停用占位行。 */
  id?: Id;
  tenantId?: string;
  /** 功能键，取值与后端 NailConstants 的功能码一致，例如 nail.catalog。 */
  featureCode: string;
  /** 落库的开关状态；窗口之外为 true 也仍未开通。 */
  enabled: boolean;
  effectiveFrom?: string;
  effectiveTo?: string;
  remark?: string;
  createBy?: Id;
  updateBy?: Id;
  createTime?: string;
  updateTime?: string;
}

export interface TenantFeatureToggleInput {
  enabled: boolean;
  /** 不超过 200 字；留空则清空备注（后端会保留原备注）。 */
  remark?: string;
}

export const tenantFeatureApi = {
  /**
   * 当前租户的功能开关：后端返回白名单全量列表（未落库的键是停用占位行），
   * 因此不分页、也没有 { rows, total }。
   */
  list: () =>
    requestClient.get<NailTenantFeature[]>('/nail/organization/features'),
  /** 启用/停用一个功能键：只改 enabled 与备注，不越过生效窗口。 */
  toggle: (featureCode: string, data: TenantFeatureToggleInput) =>
    requestClient.putWithMsg<NailTenantFeature>(
      `/nail/organization/features/${featureCode}`,
      data,
    ),
};
