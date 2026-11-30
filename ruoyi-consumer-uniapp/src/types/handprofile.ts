// 手部建档（对应 handprofile 域 HandProfileTypes）

export type Side = 'LEFT' | 'RIGHT'

export type Finger =
  | 'LEFT_THUMB'
  | 'LEFT_INDEX'
  | 'LEFT_MIDDLE'
  | 'LEFT_RING'
  | 'LEFT_LITTLE'
  | 'RIGHT_THUMB'
  | 'RIGHT_INDEX'
  | 'RIGHT_MIDDLE'
  | 'RIGHT_RING'
  | 'RIGHT_LITTLE'

export type MeasurementSource = 'KIT' | 'STORE'

export interface HandSize {
  finger: Finger
  widthMm: number
  lengthMm: number
}

export interface MeasurementInput {
  version: number
  source: MeasurementSource
  sizes: HandSize[]
}

export interface PhotoView {
  id: string
  side: Side
  sha256: string
  bytes: number
  width: number
  height: number
  qualityHint: string
}

export interface ProfileView {
  id: string
  status: string
  version: number
  measurementId: string | null
  sizes: HandSize[] | null
  candidateVersionId: string | null
  confirmedVersionId: string | null
  photos: PhotoView[]
}

export interface Snapshot {
  profileId: string
  measurementId: string | null
  calibrationId: string | null
  source: string | null
  sizes: HandSize[] | null
  photoIds: string[] | null
}

export interface VersionView {
  id: string
  revision: number
  confirmed: boolean
  snapshotHash: string
  snapshot: Snapshot
}