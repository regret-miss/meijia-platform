// 收货地址（ConsumerAddressController）
import { request } from '@/utils/request'
import type { AddressDetails, AddressView, MaskedAddress, MutationReceipt } from '@/types/consumer'

const BASE = '/open/nail/addresses'

export function listAddresses(): Promise<MaskedAddress[]> {
  return request<MaskedAddress[]>('GET', BASE)
}

export function getAddressDetail(id: string): Promise<AddressView> {
  return request<AddressView>('GET', `${BASE}/${id}`)
}

export function createAddress(details: AddressDetails, isDefault: boolean): Promise<MutationReceipt> {
  return request<MutationReceipt>('POST', BASE, { details, isDefault })
}

export function updateAddress(id: string, details: AddressDetails, isDefault: boolean, version: number): Promise<MutationReceipt> {
  return request<MutationReceipt>('PUT', `${BASE}/${id}`, { details, isDefault, version })
}

export function deleteAddress(id: string, version: number): Promise<MutationReceipt> {
  return request<MutationReceipt>('DELETE', `${BASE}/${id}`, { version })
}
