import { requestClient } from '#/api/request';

type Id = number | string;

/** 协议类型：服务条款、隐私政策、手部照片处理、营销同意。 */
export type AgreementType = 'HAND_PHOTO' | 'MARKETING' | 'PRIVACY' | 'TERMS';

/** 已发布的协议版本（不可变：同一 type + version 不允许覆盖原文）。 */
export interface ConsumerAgreement {
  id: Id;
  agreementType: AgreementType;
  version: string;
  title: string;
  content: string;
  /** 服务端对正文计算的 SHA-256，客户端不可提交。 */
  contentHash: string;
  /** 服务端写入的生效时间，客户端不可提交。 */
  effectiveFrom: string;
  publishedBy: Id;
}

export interface PublishAgreementInput {
  type: AgreementType;
  /** 需匹配 [a-zA-Z0-9._-]{1,40} */
  version: string;
  /** 最长 160 字 */
  title: string;
  /** 最长 20000 字 */
  content: string;
}

const config = (requestId: string) => ({
  headers: { 'X-Request-Id': requestId },
});

export const agreementAdminApi = {
  versions: (type: AgreementType) =>
    requestClient.get<ConsumerAgreement[]>(
      `/nail/agreements/${type}/versions`,
    ),
  /**
   * 发布协议版本。后端对同一 type + version 拒绝覆盖（409），
   * 因此幂等键只需包含 type + version，无需把正文放进键里。
   * 使用 postWithMsg 直接透出后端业务提示，页面不再重复弹成功提示。
   */
  publish: (data: PublishAgreementInput, requestId: string) =>
    requestClient.postWithMsg<ConsumerAgreement>(
      '/nail/agreements',
      data,
      config(requestId),
    ),
};