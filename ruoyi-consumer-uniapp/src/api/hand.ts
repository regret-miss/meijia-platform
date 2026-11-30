// 手部建档（ConsumerHandProfileController）
import { fetchImageBase64, request, uploadFile } from '@/utils/request'
import type { MeasurementInput, ProfileView, Side, VersionView } from '@/types/handprofile'

const BASE = '/open/nail'

export function createProfile(): Promise<ProfileView> {
  return request<ProfileView>('POST', `${BASE}/hand-profiles`)
}

export function currentProfile(): Promise<ProfileView> {
  return request<ProfileView>('GET', `${BASE}/hand-profiles/current`)
}

/** 上传手部照片：side/version 走 query，文件字段名 file */
export function uploadHandPhoto(profileId: string, side: Side, version: number, filePath: string): Promise<ProfileView> {
  return uploadFile<ProfileView>(`${BASE}/hand-profiles/${profileId}/photos?side=${side}&version=${version}`, filePath, 'file')
}

export function deleteHandPhoto(profileId: string, side: Side, version: number): Promise<ProfileView> {
  return request<ProfileView>('DELETE', `${BASE}/hand-profiles/${profileId}/photos/${side}`, { version })
}

export function fetchHandPhotoBase64(photoId: string): Promise<string> {
  return fetchImageBase64(`${BASE}/hand-photos/${photoId}`)
}

export function submitMeasurement(profileId: string, input: MeasurementInput): Promise<ProfileView> {
  return request<ProfileView>('POST', `${BASE}/hand-profiles/${profileId}/measurements`, input)
}

export function submitProfile(profileId: string, version: number): Promise<ProfileView> {
  return request<ProfileView>('POST', `${BASE}/hand-profiles/${profileId}/submit`, { version })
}

export function getProfileVersion(versionId: string): Promise<VersionView> {
  return request<VersionView>('GET', `${BASE}/hand-profile-versions/${versionId}`)
}

export function confirmProfileVersion(versionId: string, version: number): Promise<VersionView> {
  return request<VersionView>('POST', `${BASE}/hand-profile-versions/${versionId}/confirm`, { version })
}
