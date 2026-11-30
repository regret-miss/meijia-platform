import { requestClient } from '#/api/request';

export type ReviewDecision = 'APPROVE' | 'REJECT';
export type ReviewKind = 'CULTURE' | 'CRAFT';

export interface DesignCandidate {
  id: string;
  version: number;
  cultureReview?: string;
  craftReview?: string;
  confirmable: boolean;
  confirmed: boolean;
  previewUrl?: string;
  availability?: string;
}

export interface DesignReviewQueueItem {
  sessionId: string;
  candidates: DesignCandidate[];
}

export interface DesignReviewInput {
  version: number;
  decision: ReviewDecision;
  reason: string;
}

export interface DesignHandoffItem {
  taskId: string;
  sessionId: string;
  reason?: string;
  state: string;
  operatorId?: string;
  version: number;
}

const config = (requestId: string) => ({ headers: { 'X-Request-Id': requestId } });

export const designReviewAdminApi = {
  queue: (afterId = '0') =>
    requestClient.get<DesignReviewQueueItem[]>(`/nail/design-reviews/queue`, {
      params: { afterId },
    }),
  cultureReview: (id: string, data: DesignReviewInput, requestId: string) =>
    requestClient.post<DesignCandidate>(
      `/nail/design-versions/${id}/culture-review`,
      data,
      config(requestId),
    ),
  craftReview: (id: string, data: DesignReviewInput, requestId: string) =>
    requestClient.post<DesignCandidate>(
      `/nail/design-versions/${id}/craft-review`,
      data,
      config(requestId),
    ),
  handoffQueue: (afterId = '0') =>
    requestClient.get<DesignHandoffItem[]>(`/nail/design-handoffs`, {
      params: { afterId },
    }),
  claim: (taskId: string, version: number, requestId: string) =>
    requestClient.post<DesignHandoffItem>(
      `/nail/design-handoffs/${taskId}/claim`,
      { version },
      config(requestId),
    ),
};