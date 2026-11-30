// 认证 / 协议 / 地址 / 隐私 / 合并（对应 consumer 域）

export interface SessionToken {
  consumerId: string
  tokenName: string
  token: string
  expiresIn: number
}

export interface ConsumerProfile {
  consumerId: string
  displayName: string
}

export type AgreementType = 'TERMS' | 'PRIVACY' | 'HAND_PHOTO' | 'MARKETING'

export interface PublicAgreement {
  id: string
  type: AgreementType
  version: string
  title: string
  content: string
  contentHash: string
}

export interface ConsentState {
  type: AgreementType
  currentAgreementId: string | null
  accepted: boolean
}

export interface ConsentReceipt {
  id: string
  type: AgreementType
  decision: string
}

export interface AddressDetails {
  recipient: string
  phone: string
  province: string
  city: string
  district: string
  street: string
  postalCode: string
}

export interface MaskedAddress {
  id: string
  recipient: string
  phone: string
  region: string
  isDefault: boolean
  version: number
}

export interface AddressView {
  id: string
  details: AddressDetails
  isDefault: boolean
  version: number
}

export interface MutationReceipt {
  resourceId: string
  version: number
}

export interface PrivacyRequestView {
  id: string
  type: 'EXPORT' | 'DELETE'
  status: string
  outcome: string | null
  downloadReady: boolean
  requestedAt: string
  completedAt: string | null
  expiresAt: string | null
}

export interface PrivacySubmission {
  request: PrivacyRequestView
  receiptToken: string
}

export interface MergeTicket {
  proofToken: string
  currentAccount: boolean
  expiresAt: string
}

export interface MergeRequestView {
  id: string
  status: string
  version: number
  keepsCurrentAccount: boolean
  reason: string | null
  expiresAt: string
  createdAt: string
}