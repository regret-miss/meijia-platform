import { requestClient } from '#/api/request';

type Id = number | string;

export type ArtisanStatusAction = 'ACTIVATE' | 'SUSPEND';
export type SkillLevel = 'STANDARD' | 'SENIOR';

export interface NailArtisan {
  id: Id;
  tenantId: string;
  userId: Id;
  displayName: string;
  phoneCipher: string;
  status: string;
  createRequestId: string;
  createTime: string;
  updateTime?: string;
}

export interface NailArtisanCapacity {
  id: Id;
  artisanId: Id;
  workDate: string;
  capacity: number;
  used: number;
  version: number;
  createTime: string;
  updateTime?: string;
}

export interface NailArtisanSkill {
  id: Id;
  artisanId: Id;
  craftCode: string;
  level: string;
  createTime: string;
}

const config = (requestId: string) => ({ headers: { 'X-Request-Id': requestId } });

export const artisanAdminApi = {
  list: (status?: string, limit = 100) =>
    requestClient.get<NailArtisan[]>('/nail/artisans', {
      params: { status, limit },
    }),
  register: (
    data: { userId: Id; displayName: string; phoneCipher?: string },
    requestId: string,
  ) =>
    requestClient.postWithMsg<NailArtisan>(
      '/nail/artisans',
      data,
      config(requestId),
    ),
  status: (artisanId: Id, action: ArtisanStatusAction, requestId: string) =>
    requestClient.post<NailArtisan>(
      `/nail/artisans/${artisanId}/status`,
      { action },
      config(requestId),
    ),
  capacity: (
    artisanId: Id,
    data: { workDate: string; capacity: number },
    requestId: string,
  ) =>
    requestClient.post<NailArtisanCapacity>(
      `/nail/artisans/${artisanId}/capacity`,
      data,
      config(requestId),
    ),
  skill: (
    artisanId: Id,
    data: { craftCode: string; level: SkillLevel },
    requestId: string,
  ) =>
    requestClient.post<NailArtisanSkill>(
      `/nail/artisans/${artisanId}/skills`,
      data,
      config(requestId),
    ),
};