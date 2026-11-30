import { requestClient } from '#/api/request';

export type CalibrationResult = 'PASS' | 'RETAKE_PHOTO' | 'REMEASURE';
export type MeasurementSource = 'KIT' | 'STORE';
export type HandSide = 'LEFT' | 'RIGHT';

export interface HandProfileQueueItem {
  id: string;
  consumerId: string;
  version: number;
}

export interface HandSize {
  finger: string;
  widthMm: string;
  lengthMm: string;
}

export interface HandPhoto {
  id: string;
  side: HandSide;
  sha256: string;
  bytes: number;
  width: number;
  height: number;
  qualityHint?: string;
}

export interface HandProfileView {
  id: string;
  status: string;
  version: number;
  measurementId: string;
  sizes: HandSize[];
  candidateVersionId?: string;
  confirmedVersionId?: string;
  photos: HandPhoto[];
}

const config = (requestId: string) => ({ headers: { 'X-Request-Id': requestId } });

export const handProfileAdminApi = {
  queue: (afterId = '0') =>
    requestClient.get<HandProfileQueueItem[]>('/nail/hand-profiles/review-queue', {
      params: { afterId },
    }),
  get: (id: string, requestId: string) =>
    requestClient.get<HandProfileView>(`/nail/hand-profiles/${id}`, config(requestId)),
  /** 手型照片必须带 X-Request-Id 走鉴权读链路，因此只能取 blob 再交给页面生成 objectURL。 */
  photo: (id: string, requestId: string) =>
    requestClient.get<Blob>(`/nail/hand-profiles/photos/${id}`, {
      ...config(requestId),
      responseType: 'blob',
      isTransformResponse: false,
      timeout: 60 * 1000,
    }),
  calibrate: (
    id: string,
    data: {
      version: number;
      measurementId: string;
      result: CalibrationResult;
      notes: string;
    },
    requestId: string,
  ) =>
    requestClient.post<HandProfileView>(
      `/nail/hand-profiles/${id}/calibrations`,
      data,
      config(requestId),
    ),
  measure: (
    id: string,
    data: {
      version: number;
      source: MeasurementSource;
      sizes: HandSize[];
    },
    requestId: string,
  ) =>
    requestClient.post<HandProfileView>(
      `/nail/hand-profiles/${id}/measurements`,
      data,
      config(requestId),
    ),
};